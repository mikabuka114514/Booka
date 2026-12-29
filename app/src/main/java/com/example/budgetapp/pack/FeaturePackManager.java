package com.example.budgetapp.pack;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;

import com.example.budgetapp.BuildConfig;
import com.example.budgetapp.R;
import com.example.budgetapp.util.AppIconManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 大体积识别组件的按需下载管理器（纯自建下载，不依赖 Google Play 服务）。
 *
 * 组件包下载/导入到应用私有目录 {@code filesDir/feature_packs/<id>/}，
 * 先校验整个 zip 的 SHA-256，再逐文件校验，通过后原子切换目录并写入就绪标记。
 * 侧载/无 Play 服务场景可直接导入下载好的离线 zip。
 */
public final class FeaturePackManager {

    private static final String TAG = "FeaturePackManager";
    private static final String PACK_ROOT = "feature_packs";
    private static final String READY_MARKER = ".ready";
    private static final String NOTIFY_CHANNEL = "feature_pack_download";
    private static final int MAX_DOWNLOAD_BYTES = 128 * 1024 * 1024;
    /** GitHub 直连失败时依次尝试的镜像前缀（把完整 github.com 地址拼在域名后）。 */
    private static final String[] GITHUB_MIRROR_PREFIXES = {
            "https://gh-proxy.org/",
            "https://gh-proxy.com/",
    };
    private static final int MAX_DOWNLOAD_ATTEMPTS = 80;

    private static final ExecutorService EXEC = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<Pack, PackStatus> STATUS = new ConcurrentHashMap<>();
    private static final Map<Pack, Boolean> VERIFIED = new ConcurrentHashMap<>();
    private static final Map<Pack, Long> LAST_BACKGROUND_ATTEMPT = new ConcurrentHashMap<>();
    private static final Set<String> LOADED_NATIVE_LIBS = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static boolean vectorNativeLoaded = false;
    private static boolean ocrNativeLoaded = false;
    private static boolean mlkitNativeLoaded = false;
    private static boolean ortNativeLoaded = false;

    private FeaturePackManager() {
    }

    public static final class PackFile {
        public final String path;
        public final long size;
        public final String sha256;

        PackFile(String path, long size, String sha256) {
            this.path = path;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    public enum Pack {
        VECTOR(
                "vector",
                "向量模型组件",
                "bge-small-zh + CPU ONNX Runtime，用于离线语义分类与向量学习",
                "vector-pack-v1.zip",
                22_841_906L,
                "81a746d1091be95703fe39a6ad4743a123bc803f1d3888c99bf4879f7b2e7608",
                1,
                new PackFile[]{
                        new PackFile("lib/arm64-v8a/libonnxruntime.so", 18_214_224L,
                                "999ecfdb5b5a13e4097487773b6d71ce8a075408a237daab072e8f5e817bd78e"),
                        new PackFile("lib/arm64-v8a/libonnxruntime4j_jni.so", 100_600L,
                                "5614bd018cca9031c4dbcfc2a3bece42fae52861a92ff09c4bd2491bd93ac758"),
                        new PackFile("models/bge-small-zh-v1.5-int8.onnx", 24_010_842L,
                                "15b717c382bcb518ba457b93ea6850ede7f4f1cd8937454aa06972366cd19bcc")
                }
        ),
        OCR(
                "ocr",
                "OCR 识别组件",
                "PP-OCRv6 Small 中文 ONNX 引擎（ML Kit 仅作低置信度/异常兜底），用于截图账单和自动记账图片识别",
                "ocr-pack-v2.zip",
                38_133_942L,
                "8a8cfde28c317ff1db56aebe3fe2b8e2435764353fcb84b4be6282d015827071",
                2,
                new PackFile[]{
                        new PackFile("models/PP-OCRv6_det_small.onnx", 9_929_594L,
                                "090f04abcd9d9a7498bc4ebf677e4cb9bdce1fe4197ddb7e529f1ef44e1ff94f"),
                        new PackFile("models/PP-OCRv6_rec_small.onnx", 21_234_383L,
                                "6f327246b50388f3c176ae304bd95767ea6dc0c9ae92153ef8cbe210b3c14884"),
                        new PackFile("lib/arm64-v8a/libonnxruntime.so", 18_214_224L,
                                "999ecfdb5b5a13e4097487773b6d71ce8a075408a237daab072e8f5e817bd78e"),
                        new PackFile("lib/arm64-v8a/libonnxruntime4j_jni.so", 100_600L,
                                "5614bd018cca9031c4dbcfc2a3bece42fae52861a92ff09c4bd2491bd93ac758"),
                        new PackFile("lib/arm64-v8a/libmlkit_google_ocr_pipeline.so", 11_064_544L,
                                "fa41d509a661e8aa8b3e3ac1a28541f8823f308414fcad733fe26d61feea2646")
                }
        ),
        PRESET_HEAD(
                "preset_head",
                "预训练分类头",
                "冷启动轻量 MLP 分类头（只读兜底，绝不覆盖本地已学习的向量库与自定义规则）",
                "preset-head-pack-v1.zip",
                438_055L,
                "8fad9ca007867d2e75cbdd23c05587aa6e55ffe595131c1c30e942b3e7f30f62",
                1,
                new PackFile[]{
                        new PackFile("models/preset_head_v1.bin", 477_017L,
                                "92aaf7de3acf505ae337cda565718730d6f445a783e4f7465f5588769a42fc6c")
                }
        );

        public final String id;
        public final String displayName;
        public final String description;
        public final String fileName;
        public final long zipSize;
        public final String zipSha256;
        public final int version;
        public final PackFile[] files;

        Pack(String id, String displayName, String description, String fileName,
             long zipSize, String zipSha256, int version, PackFile[] files) {
            this.id = id;
            this.displayName = displayName;
            this.description = description;
            this.fileName = fileName;
            this.zipSize = zipSize;
            this.zipSha256 = zipSha256;
            this.version = version;
            this.files = files;
        }

        public String approximateSize() {
            return String.format(java.util.Locale.CHINA, "%.1f MB", zipSize / 1000000.0);
        }
    }

    public static final class PackStatus {
        public enum State {
            NOT_DOWNLOADED,
            UPDATE_AVAILABLE,
            DOWNLOADING,
            VERIFYING,
            READY,
            OFFLINE,
            ERROR
        }

        public final State state;
        public final int progress;
        public final String message;

        PackStatus(State state, int progress, String message) {
            this.state = state;
            this.progress = progress;
            this.message = message;
        }

        public boolean isBusy() {
            return state == State.DOWNLOADING || state == State.VERIFYING;
        }

        public boolean isReady() {
            return state == State.READY;
        }
    }

    public static final class PackNotReadyException extends Exception {
        public PackNotReadyException(String message) {
            super(message);
        }
    }

    public interface Listener {
        void onFinished(boolean success, PackStatus status);
    }

    public static PackStatus getStatus(Context context, Pack pack) {
        Context app = context.getApplicationContext();
        PackStatus current = STATUS.get(pack);
        if (current != null) {
            if (current.state == PackStatus.State.READY) {
                return current;
            }
            if (current.state != PackStatus.State.NOT_DOWNLOADED) {
                return current;
            }
        }
        if (isInstalled(app, pack)) {
            PackStatus ready = new PackStatus(PackStatus.State.READY, 100, "已下载并通过完整性校验");
            STATUS.put(pack, ready);
            return ready;
        }
        int installedVersion = getInstalledVersion(app, pack);
        if (installedVersion > 0 && installedVersion < pack.version) {
            PackStatus update = new PackStatus(
                    PackStatus.State.UPDATE_AVAILABLE,
                    0,
                    "已安装 v" + installedVersion + "，发现新版本 v" + pack.version
                            + "（约 " + pack.approximateSize() + "）"
            );
            STATUS.put(pack, update);
            return update;
        }
        return new PackStatus(
                PackStatus.State.NOT_DOWNLOADED,
                0,
                "未下载（约 " + pack.approximateSize() + "）"
        );
    }

    /**
     * 返回当前已安装的组件版本（最新版的校验通过会直接返回 {@code pack.version}）。
     * 旧版 OCR 包没有 v2 的 ONNX 模型文件，但保留了旧版 ML Kit 运行库，这里识别为 v1，
     * 用于在设置页提示“有更新可用”，而不是误显示成“未下载”。
     */
    public static int getInstalledVersion(Context context, Pack pack) {
        Context app = context.getApplicationContext();
        if (isInstalled(app, pack)) return pack.version;
        int markerVersion = readMarkerVersion(app, pack);
        if (markerVersion > 0 && markerVersion < pack.version) {
            if (pack == Pack.OCR) {
                return hasLegacyMlkitRuntime(app) ? markerVersion : 0;
            }
            return markerVersion;
        }
        if (pack == Pack.OCR && hasLegacyMlkitRuntime(app)) return 1;
        return 0;
    }

    /** 是否已有旧版组件可用、且存在更高版本可更新（不会自动下载，由用户点击更新）。 */
    public static boolean isUpdateAvailable(Context context, Pack pack) {
        int installed = getInstalledVersion(context, pack);
        return installed > 0 && installed < pack.version;
    }

    private static int readMarkerVersion(Context app, Pack pack) {
        File marker = new File(getPackDir(app, pack), READY_MARKER);
        if (!marker.isFile()) return 0;
        try {
            String raw = new String(readAllBytes(marker), StandardCharsets.UTF_8).trim();
            int sep = raw.indexOf('|');
            String versionPart = sep >= 0 ? raw.substring(0, sep) : raw;
            return Integer.parseInt(versionPart.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    public static boolean isInstalled(Context context, Pack pack) {
        Context app = context.getApplicationContext();
        Boolean cached = VERIFIED.get(pack);
        if (Boolean.TRUE.equals(cached)) return true;
        synchronized (pack) {
            if (Boolean.TRUE.equals(VERIFIED.get(pack))) return true;
            boolean ok = verifyInstalledFiles(app, pack);
            if (ok) VERIFIED.put(pack, true);
            return ok;
        }
    }

    public static File getPackDir(Context context, Pack pack) {
        return new File(new File(context.getApplicationContext().getFilesDir(), PACK_ROOT), pack.id);
    }

    public static File vectorModelFile(Context context) {
        return new File(getPackDir(context, Pack.VECTOR), "models/bge-small-zh-v1.5-int8.onnx");
    }

    public static File ocrDetModelFile(Context context) {
        return new File(getPackDir(context, Pack.OCR), "models/PP-OCRv6_det_small.onnx");
    }

    public static File ocrRecModelFile(Context context) {
        return new File(getPackDir(context, Pack.OCR), "models/PP-OCRv6_rec_small.onnx");
    }

    /**
     * 本地 OCR 是否可用：已安装 v2（PP-OCRv6 small）或仍保留旧版 OCR 包里的 ML Kit 原生库。
     * 用于升级过渡期，避免已下载 ocr-pack-v1 的用户在下载 v2 前丢掉离线识别入口。
     */
    public static boolean isOcrAvailable(Context context) {
        if (context == null) return false;
        Context app = context.getApplicationContext();
        return isInstalled(app, Pack.OCR) || hasLegacyMlkitRuntime(app);
    }

    private static final String LEGACY_MLKIT_LIB = "lib/arm64-v8a/libmlkit_google_ocr_pipeline.so";

    private static PackFile findPackFile(Pack pack, String relativePath) {
        for (PackFile spec : pack.files) {
            if (relativePath.equals(spec.path)) return spec;
        }
        return null;
    }

    private static boolean verifyLegacyMlkitFile(File lib) {
        PackFile spec = findPackFile(Pack.OCR, LEGACY_MLKIT_LIB);
        if (spec == null || !lib.isFile() || lib.length() != spec.size) return false;
        try {
            return spec.sha256.equalsIgnoreCase(sha256(lib));
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean hasLegacyMlkitRuntime(Context app) {
        File lib = new File(getPackDir(app, Pack.OCR), LEGACY_MLKIT_LIB);
        return verifyLegacyMlkitFile(lib);
    }

    /** 向量推理前调用：校验私有目录产物并预加载真实 ONNX Runtime JNI 库。 */
    public static synchronized void requireVectorRuntime(Context context) throws PackNotReadyException {
        Context app = context.getApplicationContext();
        if (!isInstalled(app, Pack.VECTOR)) {
            throw new PackNotReadyException("向量模型组件未下载或完整性校验失败，请前往下载或导入离线功能包");
        }
        if (vectorNativeLoaded) return;
        File dir = getPackDir(app, Pack.VECTOR);
        try {
            loadOrtLibsIfNeeded(dir);
            vectorNativeLoaded = true;
        } catch (Throwable t) {
            throw new PackNotReadyException("向量模型组件加载失败：" + safeMessage(t));
        }
    }

    /** PP-OCRv6 small 推理前调用：校验 v2 功能包并预加载 ONNX Runtime JNI 库。 */
    public static synchronized void requireOcrRuntime(Context context) throws PackNotReadyException {
        Context app = context.getApplicationContext();
        if (!isInstalled(app, Pack.OCR)) {
            throw new PackNotReadyException("OCR 识别组件未下载或完整性校验失败，请前往下载或导入离线功能包");
        }
        if (ocrNativeLoaded && ortNativeLoaded) return;
        File dir = getPackDir(app, Pack.OCR);
        try {
            loadOrtLibsIfNeeded(dir);
            ocrNativeLoaded = true;
        } catch (Throwable t) {
            throw new PackNotReadyException("OCR 识别组件加载失败：" + safeMessage(t));
        }
    }

    /** 旧版 ML Kit 兜底链路：从 OCR 组件目录加载 ML Kit 原生库（v2 包内仍保留该文件）。 */
    public static synchronized void requireLegacyMlkitRuntime(Context context) throws PackNotReadyException {
        Context app = context.getApplicationContext();
        File lib = new File(getPackDir(app, Pack.OCR), LEGACY_MLKIT_LIB);
        if (!verifyLegacyMlkitFile(lib)) {
            throw new PackNotReadyException("OCR 识别组件未下载或完整性校验失败，请前往下载或导入离线功能包");
        }
        if (mlkitNativeLoaded) return;
        try {
            loadLibOnce(lib);
            mlkitNativeLoaded = true;
        } catch (Throwable t) {
            throw new PackNotReadyException("OCR 识别组件加载失败：" + safeMessage(t));
        }
    }

    private static void loadOrtLibsIfNeeded(File packDir) throws Throwable {
        if (ortNativeLoaded) return;
        loadLibOnce(new File(packDir, "lib/arm64-v8a/libonnxruntime.so"));
        loadLibOnce(new File(packDir, "lib/arm64-v8a/libonnxruntime4j_jni.so"));
        ortNativeLoaded = true;
    }

    /** 进程级去重的 System.load：同一路径重复加载会被跳过，失败时允许下次重试。 */
    private static void loadLibOnce(File lib) throws Throwable {
        if (lib == null || !lib.isFile()) {
            throw new IOException("缺少组件文件：" + (lib == null ? "null" : lib.getName()));
        }
        String path = lib.getAbsolutePath();
        if (!LOADED_NATIVE_LIBS.add(path)) return;
        try {
            ensureExecutable(lib);
            System.load(path);
        } catch (Throwable t) {
            LOADED_NATIVE_LIBS.remove(path);
            throw t;
        }
    }

    /** 在线下载（已安装则直接返回 READY，不重复下载）。 */
    public static void startDownload(Context context, Pack pack, Listener listener) {
        Context app = context.getApplicationContext();
        if (isInstalled(app, pack)) {
            PackStatus ready = new PackStatus(PackStatus.State.READY, 100, "已下载并通过完整性校验");
            STATUS.put(pack, ready);
            if (listener != null) MAIN.post(() -> listener.onFinished(true, ready));
            return;
        }
        PackStatus current = STATUS.get(pack);
        if (current != null && current.isBusy()) {
            if (listener != null) MAIN.post(() -> listener.onFinished(false, current));
            return;
        }
        String base = BuildConfig.FEATURE_PACK_BASE_URL == null
                ? "" : BuildConfig.FEATURE_PACK_BASE_URL.trim();
        if (TextUtils.isEmpty(base)) {
            PackStatus error = new PackStatus(PackStatus.State.ERROR, 0,
                    "未配置下载源，请导入已下载的离线功能包");
            STATUS.put(pack, error);
            if (listener != null) MAIN.post(() -> listener.onFinished(false, error));
            return;
        }
        PackStatus start = new PackStatus(PackStatus.State.DOWNLOADING, 0, "准备下载…");
        STATUS.put(pack, start);
        EXEC.execute(() -> {
            PackStatus result;
            try {
                File tmp = new File(packRoot(app), "." + pack.id + ".download.tmp");
                downloadToFile(base, pack, tmp);
                STATUS.put(pack, new PackStatus(PackStatus.State.VERIFYING, 100, "正在校验完整性…"));
                installFromZip(app, pack, tmp);
                result = new PackStatus(PackStatus.State.READY, 100, "已下载并通过完整性校验");
                VERIFIED.put(pack, true);
            } catch (Exception e) {
                if (isNetworkFailure(e)) {
                    result = new PackStatus(PackStatus.State.OFFLINE, 0,
                            "当前无网络或无法连接下载服务器，请检查网络后重试，或导入离线功能包");
                } else {
                    result = new PackStatus(PackStatus.State.ERROR, 0,
                            "下载失败：" + safeMessage(e));
                }
            }
            STATUS.put(pack, result);
            notifyResult(app, pack, result);
            if (listener != null) {
                final PackStatus delivered = result;
                MAIN.post(() -> listener.onFinished(delivered.isReady(), delivered));
            }
        });
    }

    /** 通过系统文件选择器导入离线 zip（侧载/无 Play 服务降级路径）。 */
    public static void importFromUri(Context context, Pack pack, Uri uri, Listener listener) {
        Context app = context.getApplicationContext();
        PackStatus current = STATUS.get(pack);
        if (current != null && current.isBusy()) {
            if (listener != null) MAIN.post(() -> listener.onFinished(false, current));
            return;
        }
        PackStatus start = new PackStatus(PackStatus.State.VERIFYING, 0, "正在读取并校验离线包…");
        STATUS.put(pack, start);
        EXEC.execute(() -> {
            PackStatus result;
            try {
                File tmp = new File(packRoot(app), "." + pack.id + ".import.tmp");
                copyUriToFile(app, uri, tmp);
                installFromZip(app, pack, tmp);
                result = new PackStatus(PackStatus.State.READY, 100, "已导入并通过完整性校验");
                VERIFIED.put(pack, true);
            } catch (Exception e) {
                result = new PackStatus(PackStatus.State.ERROR, 0,
                        "导入失败：" + safeMessage(e));
            }
            STATUS.put(pack, result);
            notifyResult(app, pack, result);
            if (listener != null) {
                final PackStatus delivered = result;
                MAIN.post(() -> listener.onFinished(delivered.isReady(), delivered));
            }
        });
    }

    /**
     * 后台/无界面场景触发：尝试下载，发送状态通知；离线或失败时给出可读提示。
     * 已有旧版可用时只记录“有更新可用”，绝不静默下载覆盖，更新需用户在组件页主动点击。
     */
    public static void requestBackgroundPack(Context context, Pack pack) {
        Context app = context.getApplicationContext();
        if (isInstalled(app, pack)) return;
        if (isUpdateAvailable(app, pack)) {
            getStatus(app, pack);
            return;
        }
        PackStatus status = getStatus(app, pack);
        if (!status.isBusy()) {
            long now = SystemClock.elapsedRealtime();
            Long last = LAST_BACKGROUND_ATTEMPT.get(pack);
            if (last == null || now - last >= 60_000L) {
                LAST_BACKGROUND_ATTEMPT.put(pack, now);
                startDownload(app, pack, (success, result) -> notifyResult(app, pack, result));
            }
        }
        PackStatus afterStart = getStatus(app, pack);
        notifyResult(app, pack, afterStart);
    }

    private static File packRoot(Context app) {
        File root = new File(app.getFilesDir(), PACK_ROOT);
        if (!root.exists()) root.mkdirs();
        return root;
    }

    private static boolean verifyInstalledFiles(Context app, Pack pack) {
        File dir = getPackDir(app, pack);
        File marker = new File(dir, READY_MARKER);
        if (!marker.isFile()) return false;
        try {
            String expected = pack.version + "|" + pack.zipSha256;
            String actual = new String(readAllBytes(marker), StandardCharsets.UTF_8).trim();
            if (!expected.equals(actual)) return false;
            for (PackFile spec : pack.files) {
                File f = new File(dir, spec.path);
                if (!f.isFile() || f.length() != spec.size) return false;
                if (!spec.sha256.equalsIgnoreCase(sha256(f))) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 下载组件包：官方地址与 GitHub 镜像线路轮流尝试；任一线路连接中断时保留已下载部分，
     * 下一次尝试用 HTTP Range 从断点续传（各线路返回的文件内容一致）。
     * 一整轮线路都没有任何进度才判定失败。
     */
    private static void downloadToFile(String base, Pack pack, File tmp) throws IOException {
        List<String> candidates = new ArrayList<>();
        String primary = base + "/" + pack.fileName;
        candidates.add(primary);
        if (primary.startsWith("https://github.com/")) {
            for (String mirror : GITHUB_MIRROR_PREFIXES) {
                candidates.add(mirror + primary);
            }
        }
        if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        IOException lastError = null;
        int next = 0;
        int noProgressAttempts = 0;
        int maxNoProgressAttempts = candidates.size() * 2;
        int attempts = 0;
        while (noProgressAttempts < maxNoProgressAttempts && attempts < MAX_DOWNLOAD_ATTEMPTS) {
            attempts++;
            boolean isPrimary = next % candidates.size() == 0;
            String url = candidates.get(next % candidates.size());
            next++;
            long before = tmp.exists() ? tmp.length() : 0;
            try {
                downloadAttempt(url, tmp, pack);
                if (tmp.length() == pack.zipSize) return;
                throw new IOException("下载包大小校验失败（实际 " + tmp.length()
                        + "，预期 " + pack.zipSize + "）");
            } catch (IOException e) {
                lastError = e;
                long after = tmp.exists() ? tmp.length() : 0;
                if (after > before && after < pack.zipSize) {
                    // 有进度：清空失败计数，下次换一条线路继续从断点续传
                    noProgressAttempts = 0;
                    int percent = (int) Math.min(99, after * 100 / pack.zipSize);
                    STATUS.put(pack, new PackStatus(PackStatus.State.DOWNLOADING, percent,
                            "连接中断，正在断点续传 " + percent + "%…"));
                } else {
                    noProgressAttempts++;
                    if (after >= pack.zipSize) {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                    }
                    STATUS.put(pack, new PackStatus(PackStatus.State.DOWNLOADING, 0,
                            isPrimary ? "主线路不可用，正在尝试备用下载源…"
                                    : "下载源连接中断，正在切换线路重试…"));
                }
            }
        }
        if (lastError != null) throw lastError;
        throw new IOException("没有可用的下载源，请导入离线功能包");
    }

    /** 单次下载尝试；tmp 已有部分数据时带 Range 续传，服务器忽略 Range 时自动从头覆盖。 */
    private static void downloadAttempt(String urlText, File tmp, Pack pack) throws IOException {
        long existing = tmp.exists() ? tmp.length() : 0;
        if (existing > pack.zipSize) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            existing = 0;
        }
        if (existing == pack.zipSize) return;
        File parent = tmp.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlText).openConnection();
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(30_000);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("User-Agent", "Tally-FeaturePack/1");
            if (existing > 0) conn.setRequestProperty("Range", "bytes=" + existing + "-");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_PARTIAL && existing > 0) {
                // 续传响应，按剩余字节校验大小；Content-Range 起点必须与断点一致
                String contentRange = conn.getHeaderField("Content-Range");
                if (contentRange != null && !contentRange.startsWith("bytes " + existing + "-")) {
                    throw new IOException("断点续传位置不符：" + contentRange);
                }
            } else if (code == HttpURLConnection.HTTP_OK) {
                existing = 0; // 服务器不支持或忽略了 Range，从头覆盖下载
            } else if (code < 200 || code >= 300) {
                throw new IOException("服务器返回 HTTP " + code);
            }
            long total = conn.getContentLengthLong();
            long expectedRemaining = pack.zipSize - existing;
            if (total > 0 && total != expectedRemaining) {
                throw new IOException("下载包大小不符（实际 " + (existing + total)
                        + "，预期 " + pack.zipSize + "）");
            }
            long copied = existing;
            long lastReported = copied;
            byte[] buf = new byte[64 * 1024];
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp, existing > 0))) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    copied += n;
                    if (copied > MAX_DOWNLOAD_BYTES) {
                        throw new IOException("下载包超过安全大小限制");
                    }
                    out.write(buf, 0, n);
                    if (copied - lastReported >= 256 * 1024) {
                        lastReported = copied;
                        int percent = (int) Math.min(99, copied * 100 / pack.zipSize);
                        STATUS.put(pack, new PackStatus(
                                PackStatus.State.DOWNLOADING, percent, "正在下载 " + percent + "%…"));
                    }
                }
                out.flush();
            }
            if (copied != pack.zipSize) {
                throw new IOException("下载中断（已下载 " + copied + "/" + pack.zipSize + " 字节）");
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void copyUriToFile(Context app, Uri uri, File tmp) throws IOException {
        File parent = tmp.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        try (InputStream in = app.getContentResolver().openInputStream(uri);
             OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            if (in == null) throw new IOException("无法打开所选文件");
            byte[] buf = new byte[64 * 1024];
            long copied = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                copied += n;
                if (copied > MAX_DOWNLOAD_BYTES) {
                    throw new IOException("所选文件超过安全大小限制");
                }
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (IOException e) {
            if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            throw e;
        }
    }

    private static void installFromZip(Context app, Pack pack, File zipFile) throws IOException {
        try {
            if (zipFile.length() != pack.zipSize) {
                throw new IOException("安装包大小校验失败（实际 " + zipFile.length()
                        + "，预期 " + pack.zipSize + "）");
            }
            String actualZipSha = sha256(zipFile);
            if (!pack.zipSha256.equalsIgnoreCase(actualZipSha)) {
                throw new IOException("安装包 SHA-256 校验失败，文件可能损坏或与当前版本不匹配");
            }
            File root = packRoot(app);
            File staging = new File(root, "." + pack.id + ".staging");
            deleteRecursively(staging);
            if (!staging.mkdirs()) throw new IOException("无法创建组件解压目录");

            Map<String, PackFile> expected = new HashMap<>();
            for (PackFile f : pack.files) expected.put(f.path, f);
            int extracted = 0;
            try (ZipInputStream zis = new ZipInputStream(
                    new BufferedInputStream(new FileInputStream(zipFile)))) {
                ZipEntry entry;
                byte[] buf = new byte[64 * 1024];
                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if (entry.isDirectory()) continue;
                    PackFile spec = expected.get(name);
                    if (spec == null) continue;
                    if (name.startsWith("/") || name.contains("..")) {
                        throw new IOException("安装包内含非法路径");
                    }
                    File outFile = new File(staging, name);
                    String stagingPath = staging.getCanonicalPath();
                    String outPath = outFile.getCanonicalPath();
                    if (!outPath.startsWith(stagingPath + File.separator)) {
                        throw new IOException("安装包路径越界");
                    }
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("无法创建组件文件目录");
                    }
                    long written = 0;
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile))) {
                        int n;
                        while ((n = zis.read(buf)) > 0) {
                            written += n;
                            if (written > spec.size) {
                                throw new IOException("组件文件大小超出预期：" + name);
                            }
                            out.write(buf, 0, n);
                        }
                        out.flush();
                    }
                    extracted++;
                }
            }
            if (extracted != pack.files.length) {
                throw new IOException("安装包内容不完整（缺少组件文件）");
            }
            for (PackFile spec : pack.files) {
                File f = new File(staging, spec.path);
                if (!f.isFile() || f.length() != spec.size) {
                    throw new IOException("组件文件大小校验失败：" + spec.path);
                }
                if (!spec.sha256.equalsIgnoreCase(sha256(f))) {
                    throw new IOException("组件文件 SHA-256 校验失败：" + spec.path);
                }
                ensureExecutable(f);
            }
            File marker = new File(staging, READY_MARKER);
            try (FileOutputStream fos = new FileOutputStream(marker)) {
                fos.write((pack.version + "|" + pack.zipSha256).getBytes(StandardCharsets.UTF_8));
            }

            VERIFIED.remove(pack);
            if (pack == Pack.VECTOR) {
                vectorNativeLoaded = false;
                ortNativeLoaded = false;
            }
            if (pack == Pack.OCR) {
                ocrNativeLoaded = false;
                mlkitNativeLoaded = false;
            }
            LOADED_NATIVE_LIBS.clear();
            File finalDir = getPackDir(app, pack);
            File backupDir = new File(finalDir.getParentFile(), finalDir.getName() + ".bak");
            deleteRecursively(backupDir);
            boolean hadExisting = finalDir.exists();
            if (hadExisting && !finalDir.renameTo(backupDir)) {
                deleteRecursively(finalDir);
                hadExisting = false;
            }
            if (!staging.renameTo(finalDir)) {
                if (hadExisting) {
                    //noinspection ResultOfMethodCallIgnored
                    backupDir.renameTo(finalDir);
                }
                throw new IOException("无法写入组件目录（请检查存储空间）");
            }
            deleteRecursively(backupDir);
        } finally {
            if (zipFile.exists()) //noinspection ResultOfMethodCallIgnored
                zipFile.delete();
        }
    }

    private static boolean isNetworkFailure(Throwable t) {
        return t instanceof UnknownHostException
                || t instanceof ConnectException
                || t instanceof NoRouteToHostException
                || t instanceof SocketTimeoutException;
    }

    private static String safeMessage(Throwable t) {
        String msg = t == null ? null : t.getMessage();
        return TextUtils.isEmpty(msg) ? (t == null ? "未知错误" : t.getClass().getSimpleName()) : msg;
    }

    private static String sha256(File file) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException("SHA-256 算法不可用", e);
        }
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] readAllBytes(File file) throws IOException {
        try (InputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static void ensureExecutable(File file) {
        if (file != null && file.isFile()) {
            // 仅属主可读可执行并置只读，满足 Android 14+ 动态原生库安全加载要求
            //noinspection ResultOfMethodCallIgnored
            file.setWritable(false, false);
            //noinspection ResultOfMethodCallIgnored
            file.setReadable(true, true);
            //noinspection ResultOfMethodCallIgnored
            file.setExecutable(true, true);
        }
    }

    private static void notifyResult(Context app, Pack pack, PackStatus status) {
        try {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(
                        NOTIFY_CHANNEL, "识别组件下载", NotificationManager.IMPORTANCE_LOW);
                channel.setDescription("向量模型与 OCR 识别组件下载状态");
                nm.createNotificationChannel(channel);
            }
            Intent intent = new Intent(app, FeaturePackActivity.class)
                    .putExtra(FeaturePackActivity.EXTRA_PACK, pack.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(app, 0x7000 + pack.ordinal(), intent, flags);
            boolean ongoing = status.isBusy();
            NotificationCompat.Builder builder = new NotificationCompat.Builder(app, NOTIFY_CHANNEL)
                    .setSmallIcon(R.drawable.ic_miuix_refresh)
                    .setLargeIcon(AppIconManager.getNotificationLargeIcon(app))
                    .setContentTitle(pack.displayName)
                    .setContentText(status.message)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(status.message))
                    .setContentIntent(pi)
                    .setAutoCancel(!ongoing)
                    .setOnlyAlertOnce(true)
                    .setOngoing(ongoing)
                    .setPriority(NotificationCompat.PRIORITY_LOW);
            nm.notify(0x7100 + pack.ordinal(), builder.build());
        } catch (Throwable ignored) {
            // 通知权限被关闭或 ROM 限制时不影响下载与功能降级。
        }
    }
}
