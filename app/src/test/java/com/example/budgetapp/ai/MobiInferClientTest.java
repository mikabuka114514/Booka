package com.example.budgetapp.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * MobiInfer 本地模型桥接的单元测试：URL 规范化 / 回环识别 / 模型列表解析 / HTTP 探测。
 */
public class MobiInferClientTest {

    /** 仿 MobiInfer v0.5.10 GET /v1/models 的响应：多模态能力声明在顶层 models[].capabilities 里。 */
    private static final String MODELS_JSON = "{"
            + "\"models\":[{\"name\":\"Qwen4-35B-A3B-Q2_K\",\"capabilities\":[\"completion\",\"multimodal\"]}],"
            + "\"object\":\"list\","
            + "\"data\":[{\"id\":\"Qwen4-35B-A3B-Q2_K\",\"object\":\"model\",\"owned_by\":\"llamacpp\","
            + "\"meta\":{\"n_ctx\":16384,\"n_vocab\":151936}}]}";

    private static final String TEXT_ONLY_JSON = "{\"object\":\"list\",\"data\":[{\"id\":\"qwen3-4b\",\"object\":\"model\"}]}";

    // ---------- URL 规范化 ----------

    @Test
    public void normalizeBaseUrl_fillsDefaultWhenBlank() {
        assertEquals(MobiInferClient.DEFAULT_BASE_URL, MobiInferClient.normalizeBaseUrl(null));
        assertEquals(MobiInferClient.DEFAULT_BASE_URL, MobiInferClient.normalizeBaseUrl("   "));
    }

    @Test
    public void normalizeBaseUrl_trimsTrailingSlashAndSuffixes() {
        assertEquals("http://127.0.0.1:8080/v1", MobiInferClient.normalizeBaseUrl("  http://127.0.0.1:8080/v1/  "));
        assertEquals("http://127.0.0.1:8080/v1", MobiInferClient.normalizeBaseUrl("http://127.0.0.1:8080"));
        assertEquals("http://127.0.0.1:8080/v1", MobiInferClient.normalizeBaseUrl("http://127.0.0.1:8080/v1/chat/completions"));
        assertEquals("http://127.0.0.1:8080/v1", MobiInferClient.normalizeBaseUrl("http://127.0.0.1:8080/v1/models"));
        assertEquals("http://127.0.0.1:9090/v1", MobiInferClient.normalizeBaseUrl("http://127.0.0.1:9090/"));
    }

    @Test
    public void normalizeBaseUrl_addsSchemeMatchingHost() {
        assertEquals("http://127.0.0.1:8080/v1", MobiInferClient.normalizeBaseUrl("127.0.0.1:8080/v1"));
        assertEquals("http://localhost:8081/v1", MobiInferClient.normalizeBaseUrl("localhost:8081"));
        assertEquals("https://api.openai.com/v1", MobiInferClient.normalizeBaseUrl("api.openai.com"));
    }

    @Test
    public void normalizeBaseUrl_keepsRemotePaths() {
        assertEquals("https://api.openai.com/v1", MobiInferClient.normalizeBaseUrl("https://api.openai.com/v1"));
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1",
                MobiInferClient.normalizeBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/"));
    }

    @Test
    public void buildModelsUrl_appendsModelsPath() {
        assertEquals("http://127.0.0.1:8080/v1/models", MobiInferClient.buildModelsUrl("http://127.0.0.1:8080/v1/"));
        assertEquals("http://127.0.0.1:8080/v1/models", MobiInferClient.buildModelsUrl("http://127.0.0.1:8080"));
    }

    // ---------- 回环识别与探测地址选择 ----------

    @Test
    public void isLoopbackUrl_matchesOnlyLocalHosts() {
        assertTrue(MobiInferClient.isLoopbackUrl("http://127.0.0.1:8080/v1"));
        assertTrue(MobiInferClient.isLoopbackUrl("http://localhost:11434/v1"));
        assertTrue(MobiInferClient.isLoopbackUrl("http://[::1]:8080/v1"));
        assertFalse(MobiInferClient.isLoopbackUrl("https://dashscope.aliyuncs.com/compatible-mode/v1"));
        assertFalse(MobiInferClient.isLoopbackUrl("http://192.168.1.5:8080/v1"));
        assertFalse(MobiInferClient.isLoopbackUrl(""));
        assertFalse(MobiInferClient.isLoopbackUrl(null));
    }

    @Test
    public void pickProbeBaseUrl_prefersExistingLoopbackAddress() {
        assertEquals(MobiInferClient.DEFAULT_BASE_URL,
                MobiInferClient.pickProbeBaseUrl("", "https://dashscope.aliyuncs.com/compatible-mode/v1"));
        assertEquals("http://127.0.0.1:9090/v1",
                MobiInferClient.pickProbeBaseUrl("http://127.0.0.1:9090/v1/", "https://api.openai.com/v1"));
        assertEquals("http://127.0.0.1:8080/v1",
                MobiInferClient.pickProbeBaseUrl("https://api.openai.com/v1", "http://127.0.0.1:8080/v1"));
    }

    // ---------- 模型列表解析 ----------

    @Test
    public void parseModels_readsMultimodalFromTopLevelCapabilities() throws Exception {
        List<MobiInferClient.ModelInfo> models = MobiInferClient.parseModels(MODELS_JSON);
        assertEquals(1, models.size());
        assertEquals("Qwen4-35B-A3B-Q2_K", models.get(0).id);
        assertTrue(models.get(0).multimodal);
        assertEquals(16384, models.get(0).contextSize);
    }

    @Test
    public void parseModels_textOnlyModelIsNotMultimodal() throws Exception {
        List<MobiInferClient.ModelInfo> models = MobiInferClient.parseModels(TEXT_ONLY_JSON);
        assertEquals(1, models.size());
        assertEquals("qwen3-4b", models.get(0).id);
        assertFalse(models.get(0).multimodal);
        assertEquals(0, models.get(0).contextSize);
    }

    @Test
    public void parseModels_rejectsEmptyAndInvalidPayload() {
        try {
            MobiInferClient.parseModels("");
            fail("空响应应抛出 IOException");
        } catch (IOException expected) {
        }
        try {
            MobiInferClient.parseModels("not-json");
            fail("非法 JSON 应抛出 IOException");
        } catch (IOException expected) {
        }
    }

    // ---------- HTTP 探测 ----------

    @Test
    public void listModels_requestsV1ModelsWithBearerAndParses() throws Exception {
        try (FakeMobiInfer server = new FakeMobiInfer(200, MODELS_JSON)) {
            List<MobiInferClient.ModelInfo> models =
                    MobiInferClient.listModels("http://127.0.0.1:" + server.port(), "mobiinfer-local");
            assertEquals("/v1/models", server.lastPath);
            assertEquals("Bearer mobiinfer-local", server.lastAuth);
            assertEquals(1, models.size());
            assertEquals("Qwen4-35B-A3B-Q2_K", models.get(0).id);
            assertTrue(models.get(0).multimodal);
        }
    }

    @Test
    public void listModels_reportsUnauthorizedWithActionableMessage() throws Exception {
        try (FakeMobiInfer server = new FakeMobiInfer(401, "{\"error\":{\"message\":\"Invalid API Key\"}}")) {
            MobiInferClient.listModels("http://127.0.0.1:" + server.port(), "wrong-key");
            fail("401 应抛出 IOException");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("401"));
            assertTrue(expected.getMessage().contains("API 密钥"));
        }
    }

    /** 极简本机 HTTP 假服务：记录请求路径与 Authorization 头，并返回固定状态码与 JSON 体。 */
    private static final class FakeMobiInfer implements AutoCloseable {
        private final ServerSocket serverSocket;
        private final Thread thread;
        volatile String lastPath;
        volatile String lastAuth;
        private final int status;
        private final String body;

        FakeMobiInfer(int status, String body) throws IOException {
            this.status = status;
            this.body = body;
            this.serverSocket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
            this.thread = new Thread(() -> {
                while (!serverSocket.isClosed()) {
                    try (Socket socket = serverSocket.accept()) {
                        handle(socket);
                    } catch (IOException e) {
                        break;
                    }
                }
            });
            this.thread.setDaemon(true);
            this.thread.start();
        }

        int port() {
            return serverSocket.getLocalPort();
        }

        private void handle(Socket socket) throws IOException {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            String requestLine = reader.readLine();
            if (requestLine != null) {
                String[] parts = requestLine.split(" ");
                if (parts.length >= 2) lastPath = parts[1];
            }
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                int idx = line.indexOf(':');
                if (idx > 0 && "authorization".equalsIgnoreCase(line.substring(0, idx).trim())) {
                    lastAuth = line.substring(idx + 1).trim();
                }
            }
            byte[] resp = body.getBytes(StandardCharsets.UTF_8);
            String head = "HTTP/1.1 " + status + " " + (status == 200 ? "OK" : "Error") + "\r\n"
                    + "Content-Type: application/json; charset=utf-8\r\n"
                    + "Content-Length: " + resp.length + "\r\n"
                    + "Connection: close\r\n\r\n";
            OutputStream out = socket.getOutputStream();
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.write(resp);
            out.flush();
        }

        @Override
        public void close() throws IOException {
            serverSocket.close();
        }
    }
}