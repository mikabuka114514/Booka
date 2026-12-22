package com.example.budgetapp.ai;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Booka 与 MobiInfer（端侧 NPU 大模型 App）的桥接工具。
 *
 * <p>MobiInfer 安装后会在「模型管理 → 本地 API 服务（实验性质）」里提供 OpenAI 兼容的
 * 本地 HTTP 服务（默认 http://127.0.0.1:8080/v1，默认仅本机回环可访问）。本类只负责：
 * 探测 {@code GET /v1/models}、解析当前已加载的模型（名称 / 是否多模态 / 上下文长度），
 * 以及帮助用户跳转到 MobiInfer 下载模型、启动本地 API。</p>
 *
 * <p>注意：模型下载与加载只能在 MobiInfer App 内完成——它的本地 API 没有下载模型的接口，
 * 且只有先加载好 NPU 聊天模型，本地 API 才能启动。</p>
 */
public final class MobiInferClient {
    public static final String PACKAGE_NAME = "com.mobiinfer.demo";
    public static final String DEFAULT_BASE_URL = "http://127.0.0.1:8080/v1";
    /** MobiInfer 未启用 API 密钥时任意占位 Key 都能通过；启用鉴权后需填 App 内设置的真实 Key。 */
    public static final String DEFAULT_PLACEHOLDER_API_KEY = "mobiinfer-local";
    public static final String RELEASES_URL = "https://github.com/IPADS-SAI/Mobiinfer-Android/releases";

    private static final int CONNECT_TIMEOUT_MS = 1500;
    private static final int READ_TIMEOUT_MS = 3000;
    private static final int MAX_RESPONSE_CHARS = 256 * 1024;

    /** MobiInfer {@code /v1/models} 返回的单个模型信息。 */
    public static final class ModelInfo {
        public final String id;
        public final boolean multimodal;
        /** 上下文窗口大小，0 表示未知。 */
        public final int contextSize;

        public ModelInfo(String id, boolean multimodal, int contextSize) {
            this.id = id;
            this.multimodal = multimodal;
            this.contextSize = contextSize;
        }
    }

    private MobiInferClient() {
    }

    /** 当前设备是否已安装 MobiInfer。 */
    public static boolean isInstalled(Context context) {
        if (context == null) return false;
        try {
            context.getPackageManager().getPackageInfo(PACKAGE_NAME, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** 尝试打开 MobiInfer 主界面；没有安装或跳转失败时返回 false。 */
    public static boolean openApp(Context context) {
        if (context == null) return false;
        Intent intent = null;
        try {
            intent = context.getPackageManager().getLaunchIntentForPackage(PACKAGE_NAME);
        } catch (Exception ignored) {
        }
        if (intent == null) return false;
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 打开 MobiInfer 的 GitHub Releases 下载页。 */
    public static void openDownloadPage(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    /** 判断 URL 是否指向本机回环地址（127.0.0.1 / localhost / ::1）。 */
    public static boolean isLoopbackUrl(String url) {
        if (url == null) return false;
        String value = url.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) return false;
        try {
            URI uri = new URI(value.contains("://") ? value : "http://" + value);
            return isLoopbackHost(uri.getHost());
        } catch (Exception e) {
            return false;
        }
    }

    static boolean isLoopbackHost(String host) {
        if (host == null) return false;
        String h = host.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]") && h.length() > 2) {
            h = h.substring(1, h.length() - 1);
        }
        return "127.0.0.1".equals(h)
                || "localhost".equals(h)
                || "::1".equals(h)
                || "0:0:0:0:0:0:0:1".equals(h);
    }

    /**
     * 规范化 Base URL：去空白、缺省补 scheme、去掉尾部斜杠、去掉误粘贴的 /chat/completions
     * 或 /models 后缀；没有路径时补 /v1（与 AiAccountingClient 的路径拼接规则保持一致）。
     */
    public static String normalizeBaseUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return DEFAULT_BASE_URL;
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            String lower = value.toLowerCase(Locale.ROOT);
            boolean local = lower.startsWith("localhost") || lower.startsWith("127.0.0.1")
                    || lower.startsWith("[::1]");
            value = (local ? "http://" : "https://") + value;
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (Exception e) {
            return value;
        }
        String host = uri.getHost();
        if (host == null) return value;
        String path = uri.getPath() == null ? "" : uri.getPath().trim();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.endsWith("/chat/completions")) {
            path = path.substring(0, path.length() - "/chat/completions".length());
        } else if (path.endsWith("/models")) {
            path = path.substring(0, path.length() - "/models".length());
        }
        if (path.isEmpty()) {
            path = "/v1";
        } else if (!path.endsWith("/v1") && !path.contains("/v1/")) {
            path = path + "/v1";
        }
        try {
            return new URI(uri.getScheme(), uri.getUserInfo(), host, uri.getPort(), path, null, null).toString();
        } catch (Exception e) {
            return value;
        }
    }

    /**
     * 挑选用于探测 MobiInfer 的 Base URL：优先沿用用户已填写的本机回环地址（支持自定义端口），
     * 否则回退到默认的 http://127.0.0.1:8080/v1。这样不会因为用户同时填了云端地址而探测错对象。
     */
    public static String pickProbeBaseUrl(String... candidates) {
        if (candidates != null) {
            for (String candidate : candidates) {
                if (isLoopbackUrl(candidate)) {
                    return normalizeBaseUrl(candidate);
                }
            }
        }
        return DEFAULT_BASE_URL;
    }

    /** 由 Base URL 拼出 {@code /v1/models} 完整地址。 */
    public static String buildModelsUrl(String baseUrl) {
        return normalizeBaseUrl(baseUrl) + "/models";
    }

    /**
     * 请求 MobiInfer 的 {@code GET /v1/models} 并返回当前已加载的模型列表。
     * 失败时抛出带可展示中文说明的 IOException。
     */
    public static List<ModelInfo> listModels(String rawBaseUrl, String apiKey) throws IOException {
        String url = buildModelsUrl(rawBaseUrl);
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/json");
            String key = apiKey == null ? "" : apiKey.trim();
            if (!key.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + key);
            }
            int code = connection.getResponseCode();
            String body = readBody(connection, code);
            if (code == 401 || code == 403) {
                throw new IOException("MobiInfer 拒绝了请求（HTTP " + code
                        + "）：请检查 API 密钥是否与 MobiInfer 本地 API 设置一致。");
            }
            if (code < 200 || code >= 300) {
                throw new IOException("MobiInfer 本地 API 返回 HTTP " + code + shorten(body));
            }
            return parseModels(body);
        } catch (SocketTimeoutException e) {
            throw new IOException("连接 MobiInfer 超时：请在 MobiInfer「模型管理 → 本地 API 服务」确认已点「启动」。");
        } catch (ConnectException e) {
            throw new IOException("没有连上 MobiInfer 本地 API（" + url
                    + "）：请确认已安装并打开 MobiInfer，并在「模型管理 → 运行与连接 → 本地 API 服务」点「启动」。");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /** 解析 MobiInfer（llama.cpp server）的 {@code /v1/models} 响应。 */
    static List<ModelInfo> parseModels(String json) throws IOException {
        if (json == null || json.trim().isEmpty()) {
            throw new IOException("MobiInfer 返回了空响应。");
        }
        try {
            JSONObject root = new JSONObject(json);
            boolean topMultimodal = capabilitiesContain(
                    firstObject(root.optJSONArray("models")), "multimodal");
            List<ModelInfo> result = new ArrayList<>();
            JSONArray data = root.optJSONArray("data");
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) continue;
                    String id = item.optString("id", "").trim();
                    if (id.isEmpty()) continue;
                    boolean multimodal = topMultimodal
                            || capabilitiesContain(item.optJSONArray("capabilities"), "multimodal");
                    JSONObject meta = item.optJSONObject("meta");
                    if (!multimodal && meta != null) {
                        multimodal = meta.optBoolean("multimodal", false);
                    }
                    int nCtx = meta == null ? 0 : meta.optInt("n_ctx", 0);
                    result.add(new ModelInfo(id, multimodal, Math.max(0, nCtx)));
                }
            }
            if (result.isEmpty()) {
                // 兼容只返回 Ollama 风格 models[] 的实现
                JSONArray models = root.optJSONArray("models");
                if (models != null) {
                    for (int i = 0; i < models.length(); i++) {
                        JSONObject item = models.optJSONObject(i);
                        if (item == null) continue;
                        String id = item.optString("name", item.optString("model", "")).trim();
                        if (id.isEmpty()) continue;
                        boolean multimodal = capabilitiesContain(item.optJSONArray("capabilities"), "multimodal");
                        result.add(new ModelInfo(id, multimodal, 0));
                    }
                }
            }
            return result;
        } catch (JSONException e) {
            throw new IOException("无法解析 MobiInfer 返回的模型列表：" + e.getMessage());
        }
    }

    private static JSONObject firstObject(JSONArray array) {
        if (array == null || array.length() == 0) return null;
        return array.optJSONObject(0);
    }

    private static boolean capabilitiesContain(JSONObject item, String value) {
        if (item == null) return false;
        return capabilitiesContain(item.optJSONArray("capabilities"), value);
    }

    private static boolean capabilitiesContain(JSONArray capabilities, String value) {
        if (capabilities == null) return false;
        for (int i = 0; i < capabilities.length(); i++) {
            if (value.equalsIgnoreCase(capabilities.optString(i))) return true;
        }
        return false;
    }

    private static String readBody(HttpURLConnection connection, int code) throws IOException {
        InputStream in;
        if (code >= 400) {
            in = connection.getErrorStream();
        } else {
            try {
                in = connection.getInputStream();
            } catch (IOException e) {
                in = connection.getErrorStream();
                if (in == null) throw e;
            }
        }
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buffer = new char[4096];
            int n;
            while ((n = reader.read(buffer)) >= 0) {
                sb.append(buffer, 0, n);
                if (sb.length() > MAX_RESPONSE_CHARS) break;
            }
        }
        return sb.toString();
    }

    private static String shorten(String body) {
        if (body == null) return "";
        String s = body.replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) return "";
        return "：" + (s.length() > 160 ? s.substring(0, 160) + "…" : s);
    }
}