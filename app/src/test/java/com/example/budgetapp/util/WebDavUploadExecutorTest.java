package com.example.budgetapp.util;

import com.google.gson.Gson;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * WebDAV 流式打包与协议上传执行器测试（纯 JVM + 轻量 java.net.ServerSocket 模拟 WebDAV 服务，零外部依赖）。
 */
public class WebDavUploadExecutorTest {

    private ServerSocket serverSocket;
    private ExecutorService pool;
    private volatile boolean running = true;
    private String baseUrl;
    private File tempDir;

    private final List<String> requestLog = new CopyOnWriteArrayList<>();
    private final Map<String, byte[]> remoteFiles = new ConcurrentHashMap<>();

    private volatile boolean supportsMove = true;
    private volatile boolean existsDir = true;
    private final AtomicInteger failNextTmpPutWith = new AtomicInteger(0);
    private volatile boolean forceDirMissingOnFirstPut = false;

    private final WebDavUploadExecutor.StateStore stateStore = new WebDavUploadExecutor.StateStore() {
        private final Map<String, Boolean> verified = new ConcurrentHashMap<>();
        private final Map<String, Boolean> moveUnsupported = new ConcurrentHashMap<>();

        @Override
        public boolean isMoveUnsupported(String dirUrl) {
            return Boolean.TRUE.equals(moveUnsupported.get(dirUrl));
        }

        @Override
        public void markMoveUnsupported(String dirUrl) {
            moveUnsupported.put(dirUrl, true);
        }

        @Override
        public boolean isDirVerified(String dirUrl) {
            return Boolean.TRUE.equals(verified.get(dirUrl));
        }

        @Override
        public void markDirVerified(String dirUrl) {
            verified.put(dirUrl, true);
        }

        @Override
        public void clearDirVerified(String dirUrl) {
            verified.remove(dirUrl);
        }
    };

    @Before
    public void startServer() throws Exception {
        tempDir = new File(System.getProperty("java.io.tmpdir"), "booka-webdav-test-" + System.nanoTime());
        assertTrue(tempDir.mkdirs());

        serverSocket = new ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"));
        pool = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "test-webdav-mock");
            t.setDaemon(true);
            return t;
        });
        Thread acceptThread = new Thread(() -> {
            while (running) {
                try {
                    Socket client = serverSocket.accept();
                    pool.submit(() -> handleConnection(client));
                } catch (IOException e) {
                    if (!running) break;
                }
            }
        }, "test-webdav-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();

        baseUrl = "http://127.0.0.1:" + serverSocket.getLocalPort() + "/webdav/";
    }

    @After
    public void stopServer() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {
        }
        if (pool != null) pool.shutdownNow();
        deleteRecursively(tempDir);
    }

    private void handleConnection(Socket socket) {
        try (Socket s = socket;
             InputStream in = s.getInputStream();
             OutputStream out = s.getOutputStream()) {
            s.setSoTimeout(5000);
            String requestLine = readLineRaw(in);
            if (requestLine == null || requestLine.trim().isEmpty()) return;
            String[] parts = requestLine.split(" ");
            String method = parts[0];
            String path = parts.length > 1 ? parts[1] : "/";

            String destHeader = null;
            int contentLength = 0;
            String line;
            while ((line = readLineRaw(in)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String name = line.substring(0, colon).trim().toLowerCase(java.util.Locale.US);
                String value = line.substring(colon + 1).trim();
                if ("content-length".equals(name)) {
                    try {
                        contentLength = Integer.parseInt(value);
                    } catch (NumberFormatException ignored) {
                    }
                } else if ("destination".equals(name)) {
                    destHeader = value;
                }
            }
            byte[] body = new byte[contentLength];
            int read = 0;
            while (read < contentLength) {
                int n = in.read(body, read, contentLength - read);
                if (n < 0) break;
                read += n;
            }

            requestLog.add(method + " " + path);
            int code = computeStatusCode(method, path, body);
            byte[] respBody = new byte[0];
            String reason = reasonPhrase(code);
            String headers = "HTTP/1.1 " + code + " " + reason + "\r\n"
                    + "Content-Length: " + respBody.length + "\r\n"
                    + "Connection: close\r\n\r\n";
            out.write(headers.getBytes(StandardCharsets.ISO_8859_1));
            out.write(respBody);
            out.flush();
        } catch (Throwable ignored) {
            // 客户端断开视为连接结束
        }
    }

    private synchronized int computeStatusCode(String method, String path, byte[] body) {
        if ("MKCOL".equals(method)) {
            if (existsDir) return 405;
            existsDir = true;
            return 201;
        }
        if ("PUT".equals(method)) {
            if (!existsDir) return 409;
            if (path.endsWith(".tmp") && failNextTmpPutWith.getAndSet(0) != 0) {
                return 500;
            }
            if (forceDirMissingOnFirstPut) {
                forceDirMissingOnFirstPut = false;
                existsDir = false;
                return 409;
            }
            remoteFiles.put(path, body);
            return 201;
        }
        if ("MOVE".equals(method)) {
            if (!supportsMove) return 405;
            byte[] data = remoteFiles.remove(path);
            if (data != null) remoteFiles.put("/webdav/budget_backup.zip", data);
            return 201;
        }
        if ("DELETE".equals(method)) {
            remoteFiles.remove(path);
            return 204;
        }
        return 400;
    }

    private static String reasonPhrase(int code) {
        switch (code) {
            case 201: return "Created";
            case 204: return "No Content";
            case 405: return "Method Not Allowed";
            case 409: return "Conflict";
            case 500: return "Internal Server Error";
            default: return "OK";
        }
    }

    /** 直接从原始 InputStream 按字节读取一行（不预读后续 body 字节）。 */
    private static String readLineRaw(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(128);
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                return bos.toString(StandardCharsets.US_ASCII.name()).replace("\r", "");
            }
            bos.write(c);
        }
        return bos.size() == 0 ? null : bos.toString(StandardCharsets.US_ASCII.name()).replace("\r", "");
    }

    private static void deleteRecursively(File f) {
        if (f == null) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRecursively(k);
        }
        f.delete();
    }

    private static okhttp3.OkHttpClient newClient() {
        return new okhttp3.OkHttpClient.Builder()
                .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build();
    }

    private long countRequests(String prefix) {
        long c = 0;
        for (String line : requestLog) if (line.startsWith(prefix)) c++;
        return c;
    }

    @Test
    public void streamingZipJson_isByteIdenticalAndDeepEqualsToGsonToJson() throws Exception {
        Gson gson = new Gson();
        Map<String, Object> sample = new LinkedHashMap<>();
        sample.put("title", "包含特殊字符 <b>&'\"</b> 与中文 emoji 😀");
        sample.put("amount", 12.34);
        sample.put("count", 3);
        sample.put("nullable", null);
        sample.put("list", Arrays.asList("甲", "乙", 123, true, false));
        Map<String, Object> inner = new HashMap<>();
        inner.put("k", "v\n换行\t制表");
        sample.put("nested", inner);

        String expectedJson = gson.toJson(sample);
        File zip = new File(tempDir, "stream-test.zip");
        WebDavUploadExecutor.writeZipStreaming(zip, "backup_data.json",
                writer -> gson.toJson(sample, (Appendable) writer));

        assertTrue(zip.isFile() && zip.length() > 0);
        String actualJson;
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(
                new java.io.FileInputStream(zip))) {
            java.util.zip.ZipEntry e = zis.getNextEntry();
            assertNotNull(e);
            assertEquals("backup_data.json", e.getName());
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = zis.read(buf)) != -1) bos.write(buf, 0, n);
            actualJson = bos.toString(StandardCharsets.UTF_8.name());
        }
        assertEquals("流式序列化必须与原 gson.toJson 字符串逐字节一致（含 HTML 转义）", expectedJson, actualJson);
        assertEquals(JsonParser.parseString(expectedJson), JsonParser.parseString(actualJson));
    }

    @Test
    public void standardWebDav_mkcolVerifiedOnce_moveSucceeds() throws Exception {
        File zip = createZipWithContent("标准上传测试");
        String token = WebDavUploadExecutor.buildBasicAuthToken("u", "p");

        WebDavUploadExecutor.uploadZip(newClient(), baseUrl, token, zip,
                "budget_backup.zip", "budget_backup.zip.tmp", stateStore);

        assertEquals(1, countRequests("MKCOL "));
        assertEquals(1, countRequests("PUT /webdav/budget_backup.zip.tmp"));
        assertEquals(1, countRequests("MOVE "));
        assertTrue(Arrays.equals(Files.readAllBytes(zip.toPath()),
                remoteFiles.get("/webdav/budget_backup.zip")));

        // 第二次上传同一目录：MKCOL 记忆生效，不再重复发 MKCOL
        WebDavUploadExecutor.uploadZip(newClient(), baseUrl, token, zip,
                "budget_backup.zip", "budget_backup.zip.tmp", stateStore);
        assertEquals(1, countRequests("MKCOL "));
        assertEquals(2, countRequests("MOVE "));
    }

    @Test
    public void moveUnsupported_serverFallsBackOnceAndRemembersForNextUpload() throws Exception {
        supportsMove = false;
        File zip = createZipWithContent("MOVE 不支持场景");
        String token = WebDavUploadExecutor.buildBasicAuthToken("u", "p");

        WebDavUploadExecutor.uploadZip(newClient(), baseUrl, token, zip,
                "budget_backup.zip", "budget_backup.zip.tmp", stateStore);
        assertTrue(stateStore.isMoveUnsupported(baseUrl));

        // 第一次：.tmp PUT 1 次、MOVE 405 1 次、回退正式 PUT 1 次（共 2 次 PUT）
        assertEquals(1, countRequests("PUT /webdav/budget_backup.zip.tmp"));
        assertEquals(1, countRequests("MOVE "));
        assertEquals(2, countRequests("PUT /webdav/budget_backup.zip"));

        // 第二次：已记住不支持 MOVE，直接 PUT 正式文件（总 PUT 次数从 2 变 3，新增的那次是正式文件而非 .tmp）
        WebDavUploadExecutor.uploadZip(newClient(), baseUrl, token, zip,
                "budget_backup.zip", "budget_backup.zip.tmp", stateStore);
        assertEquals(1, countRequests("PUT /webdav/budget_backup.zip.tmp"));
        assertEquals(1, countRequests("MOVE "));
        assertEquals(3, countRequests("PUT /webdav/budget_backup.zip"));
    }

    @Test
    public void put409_triggersMkcolAndRetriesPutOnce() throws Exception {
        File zip = createZipWithContent("409 补 MKCOL 测试");
        String token = WebDavUploadExecutor.buildBasicAuthToken("u", "p");
        stateStore.markDirVerified(baseUrl);
        forceDirMissingOnFirstPut = true;

        WebDavUploadExecutor.uploadZip(newClient(), baseUrl, token, zip,
                "budget_backup.zip", "budget_backup.zip.tmp", stateStore);

        assertEquals(1, countRequests("MKCOL "));
        // 首次 PUT .tmp 409 -> 补 MKCOL -> 重试 PUT .tmp 成功 -> MOVE 201
        assertEquals(2, countRequests("PUT /webdav/budget_backup.zip.tmp"));
        assertEquals(1, countRequests("MOVE "));
    }

    @Test
    public void networkFailure_retryWithUnchangedZipReusesPackedFile() throws Exception {
        final AtomicInteger packagerCalls = new AtomicInteger(0);
        File zip = new File(tempDir, "cached-retry.zip");
        WebDavUploadExecutor.writeZipStreaming(zip, "backup_data.json", writer -> {
            packagerCalls.incrementAndGet();
            writer.write("{\"version\":1,\"payload\":\"retry-cache-test\"}");
        });
        assertEquals(1, packagerCalls.get());

        String token = WebDavUploadExecutor.buildBasicAuthToken("u", "p");
        failNextTmpPutWith.set(500);

        try {
            WebDavUploadExecutor.uploadZip(newClient(), baseUrl, token, zip,
                    "budget_backup.zip", "budget_backup.zip.tmp", stateStore);
            fail("首次 500 应当抛出上传异常");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("500"));
        }

        // 数据未变更时直接复用原临时 zip 重试成功，packager 未被再次调用
        WebDavUploadExecutor.uploadZip(newClient(), baseUrl, token, zip,
                "budget_backup.zip", "budget_backup.zip.tmp", stateStore);
        assertEquals(1, packagerCalls.get());
        assertTrue(remoteFiles.containsKey("/webdav/budget_backup.zip"));
    }

    @Test
    public void cleanupOldTempZips_removesOnlyOldZipFiles() throws Exception {
        File workDir = new File(tempDir, "webdav_tmp");
        assertTrue(workDir.mkdirs());
        long now = System.currentTimeMillis();

        File oldZip = new File(workDir, "upload_old.zip");
        File freshZip = new File(workDir, "upload_fresh.zip");
        File oldTxt = new File(workDir, "note.txt");
        assertTrue(oldZip.createNewFile());
        assertTrue(freshZip.createNewFile());
        assertTrue(oldTxt.createNewFile());
        assertTrue(oldZip.setLastModified(now - 25L * 3600L * 1000L));
        assertTrue(freshZip.setLastModified(now - 3600L * 1000L));
        assertTrue(oldTxt.setLastModified(now - 48L * 3600L * 1000L));

        int deleted = WebDavUploadExecutor.cleanupOldTempZips(
                workDir, 24L * 3600L * 1000L, now);
        assertEquals(1, deleted);
        assertFalse(oldZip.exists());
        assertTrue(freshZip.exists());
        assertTrue(oldTxt.exists());
    }

    private File createZipWithContent(String content) throws Exception {
        File zip = new File(tempDir, "src-" + Math.abs(content.hashCode()) + "-" + System.nanoTime() + ".zip");
        WebDavUploadExecutor.writeZipStreaming(zip, "backup_data.json", writer -> writer.write(content));
        return zip;
    }
}
