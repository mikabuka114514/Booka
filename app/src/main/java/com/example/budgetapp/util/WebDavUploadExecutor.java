package com.example.budgetapp.util;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * WebDAV 备份上传执行器（纯 Java + OkHttp，不依赖 Android Context，可纯 JVM 单测）。
 *
 * <p>设计目标：</p>
 * <ul>
 *   <li>流式写本地临时 zip（JsonWriter/Gson 直接写入 Writer，不在内存生成完整 JSON String / byte[] / byte[] 副本），
 *       上传时用 OkHttp 基于 File 的固定长度 {@link RequestBody} 流式读取；</li>
 *   <li>MKCOL / PUT / MOVE / DELETE 全部走同一个共享 {@link OkHttpClient} 复用连接池；</li>
 *   <li>MKCOL 目录验证去重（PUT 遇 409 补发 MKCOL 并重试一次）、MOVE 不支持目录记忆直接 PUT；</li>
 *   <li>重试时由调用方传入已打包好的临时 zip（数据未变不重新打包），备份内容与恢复解析完全不变。</li>
 * </ul>
 */
public final class WebDavUploadExecutor {

    private static final Logger LOGGER = Logger.getLogger("WebDavUploadExecutor");
    private static final MediaType ZIP_MEDIA_TYPE = MediaType.parse("application/zip");
    private static final MediaType TEXT_MEDIA_TYPE = MediaType.parse("text/plain; charset=utf-8");

    private WebDavUploadExecutor() {
    }

    /** 状态记忆接口（生产环境由 SharedPreferences 实现，测试用内存 Map 实现）。 */
    public interface StateStore {
        boolean isMoveUnsupported(String dirUrl);

        void markMoveUnsupported(String dirUrl);

        boolean isDirVerified(String dirUrl);

        void markDirVerified(String dirUrl);

        void clearDirVerified(String dirUrl);
    }

    /** 直接流式把 JSON 内容写入目标 Writer 的数据源。 */
    public interface JsonSource {
        void writeJson(Writer writer) throws Exception;
    }

    /** Basic Auth 编码（UTF-8、无换行，与 android.util.Base64.NO_WRAP 等价）。 */
    public static String buildBasicAuthToken(String username, String password) {
        String raw = (username == null ? "" : username) + ":" + (password == null ? "" : password);
        return java.util.Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** 确保目录 URL 以斜杠结尾。 */
    public static String ensureTrailingSlash(String url) {
        if (url == null) return "";
        return url.endsWith("/") ? url : url + "/";
    }

    /** 在指定私有缓存目录下创建唯一的上传临时 zip 文件。 */
    public static File createTempZip(File workDir) throws IOException {
        if (workDir == null) throw new IOException("WebDAV 临时目录为空");
        if (!workDir.exists() && !workDir.mkdirs() && !workDir.isDirectory()) {
            throw new IOException("无法创建 WebDAV 临时目录: " + workDir.getAbsolutePath());
        }
        return File.createTempFile("upload_", ".zip", workDir);
    }

    /**
     * 流式把 JSON 写入临时 zip（64KB 缓冲 + UTF-8 OutputStreamWriter 直接连接 ZipOutputStream），
     * 不经过中间 String / byte[] 大数组。关闭 ZipOutputStream 时自动 finish 中央目录。
     */
    public static void writeZipStreaming(File destZip, String entryName, JsonSource source) throws Exception {
        if (destZip == null || source == null) throw new IllegalArgumentException("destZip/source 不能为空");
        try (FileOutputStream fos = new FileOutputStream(destZip);
             BufferedOutputStream bos = new BufferedOutputStream(fos, 64 * 1024);
             ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.putNextEntry(new ZipEntry(entryName));
            Writer writer = new OutputStreamWriter(zos, StandardCharsets.UTF_8);
            source.writeJson(writer);
            writer.flush();
            zos.closeEntry();
            zos.finish();
        }
    }

    /** 清理超过 maxAgeMs 未修改的残留孤儿 zip（防止进程被强杀后临时 zip 永久占满磁盘），返回删除文件数。 */
    public static int cleanupOldTempZips(File dir, long maxAgeMs, long nowMs) {
        if (dir == null || !dir.isDirectory()) return 0;
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return 0;
        int deleted = 0;
        for (File f : files) {
            if (f == null || !f.isFile() || !f.getName().endsWith(".zip")) continue;
            if (nowMs - f.lastModified() >= maxAgeMs) {
                if (f.delete()) deleted++;
            }
        }
        return deleted;
    }

    /**
     * 把已打包好的 zipFile 上传到 dirUrl（文件名 dataFileName，临时名 tmpFileName）。
     * 本方法不删除 zipFile，生命周期与重试复用由调用方管理。
     */
    public static void uploadZip(OkHttpClient client, String dirUrl, String basicAuthToken,
                                 File zipFile, String dataFileName, String tmpFileName,
                                 StateStore stateStore) throws Exception {
        if (client == null) throw new IllegalArgumentException("OkHttpClient 不能为空");
        if (zipFile == null || !zipFile.isFile()) throw new IOException("待上传的备份 zip 不存在");
        String normalizedDir = ensureTrailingSlash(dirUrl);
        String authHeader = "Basic " + basicAuthToken;
        String fileUrl = normalizedDir + dataFileName;
        String tmpUrl = normalizedDir + tmpFileName;

        ensureDirBestEffort(client, normalizedDir, authHeader, stateStore);

        if (stateStore != null && stateStore.isMoveUnsupported(normalizedDir)) {
            putZipWithMkcolRetry(client, fileUrl, normalizedDir, authHeader, zipFile, stateStore);
            return;
        }

        putZipWithMkcolRetry(client, tmpUrl, normalizedDir, authHeader, zipFile, stateStore);
        int moveCode = sendMove(client, tmpUrl, fileUrl, authHeader);
        if (moveCode >= 200 && moveCode < 300) {
            return;
        }
        // 服务器不支持 MOVE：持久化记忆到 StateStore，后续上传直接 PUT 正式文件（只传一次）
        if (stateStore != null) stateStore.markMoveUnsupported(normalizedDir);
        putZipWithMkcolRetry(client, fileUrl, normalizedDir, authHeader, zipFile, stateStore);
        deleteBestEffort(client, tmpUrl, authHeader);
    }

    private static void ensureDirBestEffort(OkHttpClient client, String dirUrl, String authHeader,
                                            StateStore stateStore) {
        if (stateStore != null && stateStore.isDirVerified(dirUrl)) return;
        int code = doMkcol(client, dirUrl, authHeader);
        if (code >= 200 && code < 300 || code == 405 || code == 409) {
            if (stateStore != null) stateStore.markDirVerified(dirUrl);
        }
    }

    private static int doMkcol(OkHttpClient client, String dirUrl, String authHeader) {
        RequestBody emptyBody = RequestBody.create(new byte[0], TEXT_MEDIA_TYPE);
        Request request = new Request.Builder()
                .url(dirUrl)
                .method("MKCOL", emptyBody)
                .header("Authorization", authHeader)
                .build();
        try (Response response = client.newCall(request).execute()) {
            return response.code();
        } catch (Exception e) {
            // 与原行为一致：MKCOL 失败不立即中断，后续 PUT 的真实错误码会给出准确提示
            LOGGER.log(Level.FINE, "WebDAV MKCOL failed: " + e.getClass().getSimpleName()
                    + " - " + e.getMessage());
            return -1;
        }
    }

    private static void putZipWithMkcolRetry(OkHttpClient client, String targetUrl, String dirUrl,
                                             String authHeader, File zipFile,
                                             StateStore stateStore) throws Exception {
        int code = doPutZip(client, targetUrl, authHeader, zipFile);
        if (code == 409) {
            // 父目录不存在（例如更换了目录或服务器清理了目录）：补发 MKCOL 后重试一次 PUT
            int mkcolCode = doMkcol(client, dirUrl, authHeader);
            if (mkcolCode >= 200 && mkcolCode < 300 || mkcolCode == 405 || mkcolCode == 409) {
                if (stateStore != null) stateStore.markDirVerified(dirUrl);
            }
            code = doPutZip(client, targetUrl, authHeader, zipFile);
        }
        if (code >= 200 && code < 300) return;
        if (code == 401) {
            throw new Exception("账号或密码(授权码)错误，服务器拒绝访问 (401)。");
        }
        if (code == 404 || code == 409) {
            throw new Exception("服务器返回 " + code + "。请检查 WebDAV 地址是否拼写错误，或手动前往网盘新建该文件夹。");
        }
        throw new Exception("服务器返回错误状态码: " + code);
    }

    private static int doPutZip(OkHttpClient client, String url, String authHeader, File zipFile) throws Exception {
        RequestBody body = RequestBody.create(zipFile, ZIP_MEDIA_TYPE);
        Request request = new Request.Builder()
                .url(url)
                .put(body)
                .header("Authorization", authHeader)
                .header("Content-Type", "application/zip")
                .build();
        try (Response response = client.newCall(request).execute()) {
            return response.code();
        }
    }

    private static int sendMove(OkHttpClient client, String srcUrl, String destUrl, String authHeader) {
        try {
            String destination = destUrl;
            okhttp3.HttpUrl parsed = okhttp3.HttpUrl.parse(destUrl);
            if (parsed != null) destination = parsed.toString();
            Request request = new Request.Builder()
                    .url(srcUrl)
                    .method("MOVE", null)
                    .header("Authorization", authHeader)
                    .header("Destination", destination)
                    .header("Overwrite", "T")
                    .build();
            try (Response response = client.newCall(request).execute()) {
                return response.code();
            }
        } catch (Exception e) {
            // 与原 sendWebDavMove 行为一致：网络异常视为 MOVE 不可用，回退覆盖 PUT
            LOGGER.log(Level.FINE, "WebDAV MOVE failed, fallback to PUT: "
                    + e.getClass().getSimpleName() + " - " + e.getMessage());
            return 405;
        }
    }

    private static void deleteBestEffort(OkHttpClient client, String url, String authHeader) {
        try {
            Request request = new Request.Builder()
                    .url(url)
                    .delete()
                    .header("Authorization", authHeader)
                    .build();
            try (Response ignored = client.newCall(request).execute()) {
                // 仅清理远端 .tmp，尽力而为
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "WebDAV DELETE tmp failed: "
                    + e.getClass().getSimpleName() + " - " + e.getMessage());
        }
    }
}
