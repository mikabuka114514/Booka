package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import com.example.budgetapp.BuildConfig;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统一应用日志中心：
 * - 捕获本应用进程自身的 Logcat 日志（D/I/W/E）与未捕获崩溃堆栈；
 * - 向下兼容原有的无障碍界面文本抓取日志（归类为「无障碍」模块）；
 * - 使用独立日志文件循环保存，支持按级别、模块、应用包名、关键词多维筛选。
 */
public class AutoTrackLogManager {

    public static final String LEVEL_ALL = "ALL";
    public static final String LEVEL_ERROR = "E";
    public static final String LEVEL_WARN_PLUS = "W+";
    public static final String LEVEL_WARN = "W";
    public static final String LEVEL_INFO = "I";
    public static final String LEVEL_DEBUG = "D";

    public static final String MODULE_ALL = "全部";
    public static final String MODULE_CRASH = "崩溃异常";
    public static final String MODULE_AI = "AI记账";
    public static final String MODULE_VECTOR = "向量分类";
    public static final String MODULE_BACKUP = "备份同步";
    public static final String MODULE_A11Y = "无障碍";
    public static final String MODULE_XIAOAI = "小爱记账";
    public static final String MODULE_OTHER = "其他";

    public static final List<String> ALL_MODULES = Arrays.asList(
            MODULE_ALL,
            MODULE_CRASH,
            MODULE_AI,
            MODULE_VECTOR,
            MODULE_BACKUP,
            MODULE_A11Y,
            MODULE_XIAOAI,
            MODULE_OTHER
    );

    public static class LogEntry {
        public String time;
        public String packageName;
        public String message;
        public String level;
        public String module;
        public String tag;
        public int repeatCount;

        public LogEntry(String packageName, String message) {
            this(
                    formatNow(),
                    packageName,
                    message,
                    inferLevelFromMessage(message),
                    inferModuleFromPackageOrTag(packageName, "", message),
                    packageName != null ? packageName : "",
                    1
            );
        }

        public LogEntry(String time, String packageName, String message) {
            this(
                    time,
                    packageName,
                    message,
                    inferLevelFromMessage(message),
                    inferModuleFromPackageOrTag(packageName, "", message),
                    packageName != null ? packageName : "",
                    1
            );
        }

        public LogEntry(String time, String packageName, String message, String level, String module, String tag) {
            this(time, packageName, message, level, module, tag, 1);
        }

        public LogEntry(String time, String packageName, String message, String level, String module, String tag, int repeatCount) {
            this.time = time != null ? time : "";
            this.packageName = packageName != null ? packageName : "";
            this.message = message != null ? message : "";
            this.level = (level != null && !level.isEmpty()) ? level : LEVEL_INFO;
            this.module = (module != null && !module.isEmpty()) ? module : MODULE_OTHER;
            this.tag = tag != null ? tag : "";
            this.repeatCount = Math.max(1, repeatCount);
        }

        public boolean isError() {
            return LEVEL_ERROR.equals(level)
                    || "A".equals(level)
                    || "F".equals(level)
                    || MODULE_CRASH.equals(module);
        }

        public boolean isWarn() {
            return LEVEL_WARN.equals(level);
        }

        public boolean isSameContentAs(LogEntry other) {
            if (other == null) return false;
            return level.equals(other.level)
                    && module.equals(other.module)
                    && tag.equals(other.tag)
                    && packageName.equals(other.packageName)
                    && message.equals(other.message);
        }
    }

    private static final String PREFS_NAME = "TallySettings";
    private static final String KEY_A11Y_LOG_ENABLED = "enable_auto_track_log";
    private static final String KEY_APP_LOG_ENABLED = "enable_app_log_capture";
    private static final String LEGACY_LOGS_KEY = "saved_auto_track_logs";
    private static final String LOG_FILE_NAME = "app_logs.jsonl";
    private static final int MAX_LOGS = 2500;

    private static final List<LogEntry> logs = new ArrayList<>();
    private static final LinkedHashSet<String> packages = new LinkedHashSet<>();
    private static volatile Runnable observer;
    private static volatile boolean isLoaded = false;
    private static volatile long clearGeneration = 0L;
    private static volatile Context appContext;
    private static volatile boolean captureStarted = false;
    private static volatile boolean crashHandlerInstalled = false;
    private static volatile java.lang.Process logcatProcess;

    private static final Object loadLock = new Object();
    private static final Object saveLock = new Object();
    private static final Object saveScheduleLock = new Object();
    private static final ScheduledExecutorService saveExecutor = Executors.newSingleThreadScheduledExecutor();
    private static ScheduledFuture<?> pendingSaveTask;
    private static final AtomicLogFileWriter logFileWriter = new AtomicLogFileWriter();

    private static final ThreadLocal<SimpleDateFormat> TIME_FORMAT = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault());
        }
    };

    private static String formatNow() {
        SimpleDateFormat fmt = TIME_FORMAT.get();
        return fmt != null ? fmt.format(new Date()) : "";
    }

    // 匹配 `logcat -v time` 行：05-12 18:20:01.123 E/TagName(12345): message
    private static final Pattern LOGCAT_TIME_PATTERN = Pattern.compile(
            "^(\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}:\\d{2}\\.\\d{3})\\s+([VDIWEAF])/([^:(]+?)\\s*\\(\\s*\\d+\\):\\s*(.*)$"
    );

    // 过滤高噪音的 Android 系统框架 D/I 日志（W/E 仍全部保留）
    private static final Set<String> NOISY_SYSTEM_TAGS = new HashSet<>(Arrays.asList(
            "ViewRootImpl", "InputMethodManager", "InsetsController", "InsetsSourceConsumer",
            "Choreographer", "OpenGLRenderer", "HWUI", "SurfaceControl", "BLASTBufferQueue",
            "BufferQueueProducer", "RenderThread", "ImeTracker", "WindowOnBackDispatcher",
            "CompatibilityChangeReporter", "TrafficStats", "libEGL", "AdrenoGLES", "Adreno",
            "vulkan", "gralloc4", "qdgralloc", "ProfileInstaller", "ziparchive", "nativeloader",
            "libc", "DecorView", "DisplayManager", "InputTransport", "VRI", "ScrollIdentify",
            "OplusScrollToTopManager", "MiuiMultiWindowUtils", "HandWritingStubImpl",
            "ForceDarkHelperStubImpl", "Looper", "FramePredict", "FrameInsert", "ScrollerOptimizationManager",
            "AppScoutStateMachine", "SchedBoost", "ActivityThread", "ResourcesManager", "LoadedApk",
            "SKIA", "SkJpegCodec", "JpegXmCodec", "InterceptorProxy", "InterceptorProxy-Helper", "ContentCatcher",
            "ContentCatcher_TaplusBlackListHelper", "Interceptor_Catcher", "ViewContentFactory",
            "DragSharePoC", "DecorViewStubImpl", "DecorViewImmersiveImpl", "backgroundBlur",
            "WmSystemUiDebug", "BufferQueueConsumer", "ComputilityLevel", "SnapAlloc",
            "FirstFrameSpeedUp", "RenderLite", "DesktopExperienceFlags", "ResMonitorStub",
            "Perf", "MI-PreRender", "FloatingWindowInternalStub", "EpFrameworkFactory",
            "CompatChangeReporter", "AppCompatDelegate", "ApplicationLoaders", "ShizukuProvider",
            "TransportRuntime.JobInfoScheduler", "TransportRuntime.SQLiteEventStore",
            "JobService", "AssistStructure", "InteractionJankMonitor", "DynamiteModule",
            "native", "tflite", "Manager", "ServerFlag", "HidlServiceManagement",
            "PipelineManager", "DecoupledTextDelegate", "LB", "FlingPromotion",
            "libbinder.Binder", "libbinder.BpBinder", "Activity",
            "WM-WrkMgrInitializer", "WM-PackageManagerHelper", "WM-Schedulers", "WM-WorkerWrapper",
            "MiInputConsumer", "AutofillManager", "VibrateUtils", "IconCustomizer"
    ));

    // =========================================================================
    // 初始化：进程日志捕获 + 崩溃钩子
    // =========================================================================

    public static void init(Context context) {
        if (context == null) return;
        appContext = context.getApplicationContext();
        // 仅准备上下文；历史日志在用户主动进入日志页时才加载（loadLogsIfNeeded），
        // 运行日志与崩溃采集默认关闭，只有用户在设置中手动开启后才启动。
        if (isAppLogEnabled(appContext)) {
            final Context ctx = appContext;
            // 历史日志读取放到后台单线程，避免 Application.onCreate 主线程同步读盘解析 JSON
            saveExecutor.execute(() -> loadLogsIfNeeded(ctx));
            installCrashHandler(appContext);
            startAppLogCapture();
        }
    }

    private static synchronized void installCrashHandler(Context ctx) {
        if (crashHandlerInstalled) return;
        crashHandlerInstalled = true;
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                String stack = Log.getStackTraceString(throwable);
                String msg = com.example.budgetapp.util.autotrack.LogRedactor.redact("线程 [" + thread.getName() + "] 发生未捕获异常:\n" + stack);
                String now = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
                LogEntry crashEntry = new LogEntry(
                        now,
                        ctx.getPackageName(),
                        msg,
                        LEVEL_ERROR,
                        MODULE_CRASH,
                        "UncaughtException"
                );
                synchronized (AutoTrackLogManager.class) {
                    logs.add(crashEntry);
                    trimIfNeededLocked();
                }
                saveLogsToDiskNow(ctx);
            } catch (Throwable ignored) {
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                }
            }
        });
    }

    public static synchronized void startAppLogCapture() {
        if (captureStarted || appContext == null) return;
        captureStarted = true;
        Thread t = new Thread(() -> {
            int pid = Process.myPid();
            while (captureStarted) {
                java.lang.Process proc = null;
                try {
                    proc = new ProcessBuilder("logcat", "--pid=" + pid, "-v", "time", "-T", "80")
                            .redirectErrorStream(true)
                            .start();
                    logcatProcess = proc;
                    try (BufferedReader reader = new BufferedReader(
                            new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while (captureStarted && (line = reader.readLine()) != null) {
                            handleLogcatLine(line);
                        }
                    }
                } catch (Throwable ignored) {
                    if (!captureStarted) break;
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException ie) {
                        break;
                    }
                } finally {
                    if (proc != null) {
                        try {
                            proc.destroy();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }, "Tally-LogcatCapture");
        t.setDaemon(true);
        t.start();
    }

    public static synchronized void stopAppLogCapture() {
        captureStarted = false;
        java.lang.Process proc = logcatProcess;
        logcatProcess = null;
        if (proc != null) {
            try {
                proc.destroy();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void handleLogcatLine(String line) {
        if (line == null || line.isEmpty() || line.startsWith("---------")) return;
        Matcher m = LOGCAT_TIME_PATTERN.matcher(line);
        if (!m.matches()) return;

        String time = m.group(1);
        String level = m.group(2);
        String tag = m.group(3) != null ? m.group(3).trim() : "";
        String msg = m.group(4) != null ? m.group(4).trim() : "";
        if (msg.isEmpty()) return;

        // 过滤 MIUI 内容识别（contentcatcher）与系统 QoS 在应用进程里打印的厂商噪声：
        // - hiddenapi 拒绝 contentcatcher 反射隐藏字段，随后 SettingTrigger 打出的整段堆栈；
        // - XQos 设置线程 QoS 失败。
        // 这类日志与记账业务无关，不应出现在「仅报错」的导出结果里。
        if (isVendorNoiseLine(tag, msg)) return;

        // 过滤本进程 ART GC/AOT 刷屏日志：
        // 这类日志每秒可产生几十条，被采集后又会因为格式化/序列化继续制造分配，形成 GC 反馈环。
        if (isGcNoiseLine(tag, msg)) return;

        // 跳过 Verbose 与系统高噪音 D/I 日志，保留全部 W/E 报错与项目自身日志
        if ("V".equals(level)) return;
        boolean isWarnOrError = LEVEL_ERROR.equals(level) || "A".equals(level) || "F".equals(level) || LEVEL_WARN.equals(level);
        if (!isWarnOrError && isNoisySystemTag(tag)) {
            return;
        }
        // 避免自身日志写入产生回环
        if ("AutoTrackLogManager".equals(tag)) return;

        String pkg = appContext != null ? appContext.getPackageName() : BuildConfig.APPLICATION_ID;
        String module = inferModuleFromPackageOrTag(pkg, tag, msg);
        addEntryInternal(new LogEntry(time, pkg, msg, normalizeLevel(level), module, tag), false);
    }

    /** 包内可见便于单元测试直接校验噪声过滤规则。 */
    static boolean isVendorNoiseLine(String tag, String msg) {
        String t = tag != null ? tag.trim() : "";
        String m = msg != null ? msg : "";
        // MIUI contentcatcher（传送门/内容识别）反射隐藏字段被拒后，SettingTrigger 打印的堆栈
        if ("SettingTrigger".equals(t)) return true;
        if (m.startsWith("SettingTrigger:")) return true;
        if (m.startsWith("hiddenapi: Accessing hidden field Lmiui/contentcatcher")) return true;
        if (m.contains("Lmiui/contentcatcher/InterceptorProxy")) return true;
        if (m.contains("miui.contentcatcher")) return true;
        // HyperOS 智能拖拽（dev.dragshare.catcher）在应用进程里反射 View$ListenerInfo，
        // Android 17 hiddenapi 拒绝后打印的日志（tag 是截断的进程名，只能按消息过滤）
        if (m.contains("Ldev/dragshare/catcher")) return true;
        if ("DragSharePoC".equals(t) || "InsetsAnimThreadDebug".equals(t) || "IconCustomizer".equals(t)) {
            return true;
        }
        // HyperOS 背景模糊 / RenderInspector / Skia 图形管线 / 输入耗时监控的调试噪声
        if (m.startsWith("backgroundBlur prePrepareTree")) return true;
        if ("RenderInspector".equals(t) && (m.startsWith("QueueBuffer time out")
                || m.startsWith("DequeueBuffer time out"))) {
            return true;
        }
        if ("SKIA".equals(t) && (m.contains("CreateGraphicsPipeline shader cache missed")
                || m.contains("CreateGraphicsPipeline pipeline cache missed"))) {
            return true;
        }
        // Android 17 HWUI 管线信息上传服务在当前 ROM 不存在：仅遥测数据被丢弃，不影响渲染
        if ("HWUI".equals(t) && (m.startsWith("PipelineInfosUploaderService not found")
                || m.startsWith("flushPendingUploads: service unavailable"))) {
            return true;
        }
        if ("InputTransport".equals(t) && m.startsWith("PerfMonitor:")) return true;
        // Jetpack Compose 无障碍代理在系统无障碍先取子节点再取父节点时的已知无害告警
        if ("AccessibilityDelegate".equals(t) && m.startsWith("Drawing order is not available")) return true;
        // 系统 QoS 设置线程优先级失败
        if ("XQos".equals(t)) return true;
        if (m.startsWith("XQos:")) return true;
        // ML Kit 中文 OCR 自带的 datatransport 遥测在国内直连 firebaselogging.googleapis.com 超时刷屏（含 W/E 堆栈）
        if ("TransportRuntime.CctTransportBackend".equals(t)) return true;
        // 已知无害的系统/厂商/框架 W/E 噪声
        if ("MI-PreRender".equals(t) || "LB".equals(t) || "FlingPromotion".equals(t)
                || "FloatingWindowInternalStub".equals(t) || "EpFrameworkFactory".equals(t)
                || "InteractionJankMonitor".equals(t) || "HidlServiceManagement".equals(t)
                || "ServerFlag".equals(t) || "libbinder.Binder".equals(t)
                || "libbinder.BpBinder".equals(t)) {
            return true;
        }
        if ("libc".equals(t) && m.startsWith("Access denied finding property")) return true;
        if ("JobService".equals(t) && m.contains("onNetworkChanged() not implemented")) return true;
        if ("System".equals(t) && m.startsWith("Attempt to load writable file:")) return true;
        if ("System.out".equals(t) && m.contains("Skipping backdrop self-sampling")) return true;
        if ("Looper".equals(t) && m.startsWith("PerfMonitor longMsg")) return true;
        if ("VibratorInfo".equals(t) && m.contains("Invalid frequency profile received from HAL")) return true;
        if ("MQSEventManagerDelegate".equals(t) && m.contains("failed to get MQSService")) return true;
        if ("libunwindstack".equals(t) && m.contains("system timeout")) return true;
        if ("RemoteInputConnectionImpl".equals(t) && m.contains("getExtractedText on inactive InputConnection")) return true;
        if (m.contains("FrameInsert open fail")
                || m.contains("BufferQueueProducer::setFrameRate failed")
                || m.contains("avc:  denied")
                || m.contains("avc:  granted")) {
            return true;
        }
        return false;
    }

    /** 包内可见便于单元测试直接校验 GC/ART 噪声过滤规则。 */
    static boolean isGcNoiseLine(String tag, String msg) {
        if (msg == null) return false;
        boolean appProcessTag = tag != null && (tag.contains("booka") || tag.contains("budgetapp")
                || tag.startsWith("ample.") || tag.startsWith("ub."));
        if (!appProcessTag && !"art".equalsIgnoreCase(tag)) return false;
        return msg.contains("GC")
                || msg.startsWith("WaitForGcToComplete")
                || msg.startsWith("Waiting for a blocking GC")
                || msg.startsWith("Suspending all threads")
                || msg.startsWith("Compiler allocated ")
                || msg.startsWith("JIT allocated ")
                || msg.startsWith("ProcessProfilingInfo ")
                || msg.startsWith("Cleared Reference was only reachable")
                || msg.startsWith("blurUtils, initBackgroundBlurMinInterval")
                || msg.startsWith("Missing inline cache ")
                || msg.startsWith("Reducing the number of considered missed Gc histogram windows");
    }

    /** 包内可见便于单元测试直接校验系统噪声 tag 名单。 */
    static boolean isNoisySystemTag(String tag) {
        if (tag == null || tag.isEmpty()) return true;
        if (NOISY_SYSTEM_TAGS.contains(tag)) return true;
        return tag.startsWith("VRI[")
                || tag.startsWith("ViewRootImpl")
                || tag.startsWith("Miui")
                || tag.startsWith("Oplus")
                || tag.startsWith("Insets")
                || tag.startsWith("Ime")
                || tag.startsWith("Surface")
                || tag.startsWith("HWUI")
                || tag.startsWith("Gralloc")
                || tag.startsWith("Adreno")
                || tag.startsWith("GraphicBuffer")
                || tag.startsWith("Skia");
    }

    private static String normalizeLevel(String level) {
        if ("F".equals(level) || "A".equals(level)) return LEVEL_ERROR;
        return level;
    }

    static boolean isAccessibilityPageDump(String message) {
        if (message == null) return false;
        return message.contains("[自动记账] 页面刷新")
                || (message.startsWith("►►► [") && message.contains("] 页面刷新 ("));
    }

    static String inferLevelFromMessage(String message) {
        if (message == null) return LEVEL_INFO;
        // 无障碍页面刷新日志包含第三方应用屏幕原文，不能按正文关键词误判级别
        if (isAccessibilityPageDump(message)) {
            return LEVEL_INFO;
        }
        // 节点文本不足转 OCR 兜底属于正常降级流程，不计入报错
        if (message.contains("转 OCR 兜底")) {
            return LEVEL_INFO;
        }
        // 仅 text 行提取失败后回退含 contentDescription 行重解析成功，属于正常降级成功，不计入报错
        if (message.contains("已回退") && message.contains("重解析成功")) {
            return LEVEL_INFO;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("exception") || lower.contains("fatal") || lower.contains("crash")
                || message.contains("失败") || message.contains("异常") || message.contains("错误") || message.contains("❌")) {
            return LEVEL_ERROR;
        }
        if (lower.contains("warn") || message.contains("警告") || message.contains("超时") || message.contains("⚠")) {
            return LEVEL_WARN;
        }
        return LEVEL_INFO;
    }

    static String inferModuleFromPackageOrTag(String packageName, String tag, String msg) {
        // 无障碍页面刷新日志固定归类为「无障碍」，避免屏幕原文误触发其他模块标签
        if (isAccessibilityPageDump(msg)) {
            return MODULE_A11Y;
        }
        String combined = ((tag != null ? tag : "") + " " + (msg != null ? msg : "")).toLowerCase(Locale.ROOT);
        if (combined.contains("uncaughtexception") || combined.contains("androidruntime") || combined.contains("fatal exception")) {
            return MODULE_CRASH;
        }
        if (combined.contains("xiaoai") || combined.contains("小爱")) {
            return MODULE_XIAOAI;
        }
        if (combined.contains("vector") || combined.contains("bge") || combined.contains("categorypredictor")
                || combined.contains("samplefilter") || combined.contains("向量")) {
            return MODULE_VECTOR;
        }
        if (combined.contains("aichat") || combined.contains("aiaccounting") || combined.contains("vision")
                || combined.contains("ocr") || combined.contains("prompt") || combined.contains("ai 记账") || combined.contains("ai记账")) {
            return MODULE_AI;
        }
        if (combined.contains("backup") || combined.contains("webdav") || combined.contains("demomode") || combined.contains("同步")) {
            return MODULE_BACKUP;
        }
        if (combined.contains("accessibility") || combined.contains("selecttospeak") || combined.contains("autotrack") || combined.contains("无障碍")) {
            return MODULE_A11Y;
        }
        // 非本应用包名通常来自无障碍界面抓取
        if (packageName != null && !packageName.isEmpty() && !BuildConfig.APPLICATION_ID.equals(packageName)) {
            return MODULE_A11Y;
        }
        return MODULE_OTHER;
    }

    // =========================================================================
    // 开关配置
    // =========================================================================

    /** 无障碍文本抓取开关（保持原方法名兼容既有调用） */
    public static boolean isLogEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_A11Y_LOG_ENABLED, false);
    }

    public static void setLogEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_A11Y_LOG_ENABLED, enabled).apply();
    }

    /** 应用自身运行日志抓取开关（默认关闭，仅由用户在设置页手动开启） */
    public static boolean isAppLogEnabled(Context context) {
        if (context == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_APP_LOG_ENABLED, false);
    }

    public static void setAppLogEnabled(Context context, boolean enabled) {
        if (context == null) return;
        appContext = context.getApplicationContext();
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_APP_LOG_ENABLED, enabled).apply();
        if (enabled) {
            loadLogsIfNeeded(appContext);
            installCrashHandler(appContext);
            startAppLogCapture();
        } else {
            stopAppLogCapture();
        }
    }

    // =========================================================================
    // 日志写入、持久化与读取
    // =========================================================================

    public static void loadLogsIfNeeded(Context context) {
        if (isLoaded || context == null) return;
        synchronized (loadLock) {
            if (isLoaded) return;
            Context ctx = context.getApplicationContext();
            appContext = ctx;
            long genBefore = clearGeneration;

            // 先在类锁外把磁盘旧日志读入临时列表并完成 JSON 解析；避免阻塞主线程/无障碍线程写日志
            List<LogEntry> diskEntries = new ArrayList<>();
            Set<String> diskPackages = new LinkedHashSet<>();
            File logFile = new File(ctx.getFilesDir(), LOG_FILE_NAME);
            if (logFile.exists()) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(logFile), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.trim().isEmpty()) continue;
                        try {
                            JSONObject obj = new JSONObject(line);
                            String t = obj.optString("t", "");
                            String p = obj.optString("p", "");
                            String m = obj.optString("m", "");
                            String l = obj.optString("l", inferLevelFromMessage(m));
                            String tag = obj.optString("g", p);
                            String mod = obj.optString("mod", inferModuleFromPackageOrTag(p, tag, m));
                            int count = obj.optInt("c", 1);
                            diskEntries.add(new LogEntry(t, p, m, l, mod, tag, count));
                            if (MODULE_A11Y.equals(mod) && !p.isEmpty()) {
                                diskPackages.add(p);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                } catch (Exception ignored) {
                }
            }

            // 一次性迁移旧 SharedPreferences 中的历史无障碍日志（解析同样在类锁外完成）
            List<LogEntry> legacyEntries = new ArrayList<>();
            Set<String> legacyPackages = new LinkedHashSet<>();
            boolean legacyMigrated = false;
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String savedJson = prefs.getString(LEGACY_LOGS_KEY, null);
            if (savedJson != null && !savedJson.isEmpty()) {
                try {
                    JSONArray array = new JSONArray(savedJson);
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject obj = array.getJSONObject(i);
                        String p = obj.optString("p", "");
                        String m = obj.optString("m", "");
                        legacyEntries.add(new LogEntry(obj.optString("t", ""), p, m, inferLevelFromMessage(m), MODULE_A11Y, p));
                        if (!p.isEmpty()) legacyPackages.add(p);
                    }
                    legacyMigrated = true;
                } catch (Exception ignored) {
                }
            }

            boolean shouldCleanupLegacy = false;
            synchronized (AutoTrackLogManager.class) {
                // 若读取期间发生了 clearLogs，则丢弃旧磁盘结果，避免复活已清空日志
                if (clearGeneration == genBefore) {
                    if (!diskEntries.isEmpty()) {
                        List<LogEntry> merged = new ArrayList<>(diskEntries.size() + logs.size());
                        merged.addAll(diskEntries);
                        merged.addAll(logs);
                        logs.clear();
                        logs.addAll(merged);
                        packages.addAll(diskPackages);
                    }
                    if (!legacyEntries.isEmpty()) {
                        logs.addAll(legacyEntries);
                        packages.addAll(legacyPackages);
                    }
                    shouldCleanupLegacy = legacyMigrated;
                    trimIfNeededLocked();
                }
                isLoaded = true;
            }

            if (shouldCleanupLegacy) {
                prefs.edit().remove(LEGACY_LOGS_KEY).apply();
                scheduleSave();
            }
        }
    }

    public static void saveLogsToDisk(Context context) {
        if (context != null) appContext = context.getApplicationContext();
        scheduleSave();
    }

    private static void scheduleSave() {
        synchronized (saveScheduleLock) {
            if (appContext == null) return;
            if (pendingSaveTask != null && !pendingSaveTask.isDone()) return;
            final Context ctx = appContext;
            pendingSaveTask = saveExecutor.schedule(() -> saveLogsToDiskNow(ctx), 1500, TimeUnit.MILLISECONDS);
        }
    }

    private static void saveLogsToDiskNow(Context context) {
        if (context == null) return;
        synchronized (saveLock) {
            List<LogEntry> snapshot;
            long gen;
            // 类锁内仅拷贝快照，避免序列化 JSON 持锁阻塞日志写入
            synchronized (AutoTrackLogManager.class) {
                gen = clearGeneration;
                int start = Math.max(0, logs.size() - MAX_LOGS);
                snapshot = new ArrayList<>(logs.size() - start);
                for (int i = start; i < logs.size(); i++) {
                    LogEntry e = logs.get(i);
                    snapshot.add(new LogEntry(e.time, e.packageName, e.message, e.level, e.module, e.tag, e.repeatCount));
                }
            }
            List<String> jsonLines = new ArrayList<>(snapshot.size());
            for (LogEntry e : snapshot) {
                try {
                    JSONObject obj = new JSONObject();
                    obj.put("t", e.time);
                    obj.put("p", e.packageName);
                    obj.put("m", e.message);
                    obj.put("l", e.level);
                    obj.put("mod", e.module);
                    obj.put("g", e.tag);
                    if (e.repeatCount > 1) {
                        obj.put("c", e.repeatCount);
                    }
                    jsonLines.add(obj.toString());
                } catch (Exception ignored) {
                }
            }
            File file = new File(context.getFilesDir(), LOG_FILE_NAME);
            synchronized (logFileWriter) {
                if (clearGeneration != gen) {
                    return;
                }
                try {
                    // 原子替换 + 内容未变化跳过磁盘写入（由后台单线程执行，绝不先删目标再改名）
                    logFileWriter.writeIfChanged(file, jsonLines);
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static void setObserver(Runnable obs) {
        observer = obs;
    }

    /** 兼容既有无障碍 / 小爱日志写入入口 */
    public static void addLog(String packageName, String message) {
        String level = inferLevelFromMessage(message);
        String module = inferModuleFromPackageOrTag(packageName, "", message);
        addEntryInternal(new LogEntry(formatNow(), packageName, message, level, module, packageName), true);
    }

    /** 主动写入带级别与模块的应用日志 */
    public static void addAppLog(String level, String module, String tag, String message) {
        String pkg = appContext != null ? appContext.getPackageName() : BuildConfig.APPLICATION_ID;
        addEntryInternal(new LogEntry(formatNow(), pkg, message, level, module, tag), false);
    }

    private static void addEntryInternal(LogEntry entry, boolean recordPackage) {
        if (entry == null) return;
        // 统一脱敏（仅执行一次）：日志中不得出现完整订单号 / 交易单号 / 手机号 / 卡号等长编号。
        String safeMessage = entry.message != null
                ? com.example.budgetapp.util.autotrack.LogRedactor.redact(entry.message)
                : "";
        String safePackage = entry.packageName != null
                ? com.example.budgetapp.util.autotrack.LogRedactor.redact(entry.packageName)
                : "";
        String safeTag = entry.tag != null
                ? com.example.budgetapp.util.autotrack.LogRedactor.redact(entry.tag)
                : "";
        LogEntry sanitized = new LogEntry(entry.time, safePackage, safeMessage,
                entry.level, entry.module, safeTag, entry.repeatCount);
        synchronized (AutoTrackLogManager.class) {
            if (recordPackage && sanitized.packageName != null && !sanitized.packageName.isEmpty()) {
                packages.add(sanitized.packageName);
            }
            // 相邻重复日志折叠：避免刷屏挤掉有价值的历史记录
            boolean folded = false;
            if (!logs.isEmpty() && !MODULE_CRASH.equals(sanitized.module)) {
                LogEntry last = logs.get(logs.size() - 1);
                if (last.isSameContentAs(sanitized)) {
                    last.repeatCount += sanitized.repeatCount;
                    last.time = sanitized.time;
                    folded = true;
                }
            }
            if (!folded) {
                logs.add(sanitized);
                trimIfNeededLocked();
            }
        }
        scheduleSave();
        Runnable obs = observer;
        if (obs != null) {
            obs.run();
        }
    }

    private static void trimIfNeededLocked() {
        int excess = logs.size() - MAX_LOGS;
        if (excess > 0) {
            logs.subList(0, excess).clear();
        }
    }

    // =========================================================================
    // 查询与多维筛选
    // =========================================================================

    public static List<LogEntry> getLogs(Context context, String filterPackage) {
        return getFilteredLogs(context, LEVEL_ALL, MODULE_ALL, filterPackage, "");
    }

    public static List<LogEntry> getFilteredLogs(
            Context context,
            String levelFilter,
            String moduleFilter,
            String packageFilter,
            String keyword
    ) {
        loadLogsIfNeeded(context);
        String kw = keyword != null ? keyword.trim().toLowerCase(Locale.ROOT) : "";
        boolean checkPkg = packageFilter != null && !packageFilter.isEmpty()
                && !"全部".equals(packageFilter) && !"全部应用".equals(packageFilter);
        boolean checkModule = moduleFilter != null && !moduleFilter.isEmpty() && !MODULE_ALL.equals(moduleFilter);

        List<LogEntry> snapshot;
        synchronized (AutoTrackLogManager.class) {
            snapshot = new ArrayList<>(logs);
        }

        List<LogEntry> result = new ArrayList<>();
        for (LogEntry entry : snapshot) {
            if (checkModule && !moduleFilter.equals(entry.module)) {
                continue;
            }
            if (checkPkg && !packageFilter.equals(entry.packageName)) {
                continue;
            }
            if (!matchesLevel(entry, levelFilter)) {
                continue;
            }
            if (!kw.isEmpty()) {
                boolean matchMsg = entry.message != null && entry.message.toLowerCase(Locale.ROOT).contains(kw);
                boolean matchTag = entry.tag != null && entry.tag.toLowerCase(Locale.ROOT).contains(kw);
                boolean matchMod = entry.module != null && entry.module.toLowerCase(Locale.ROOT).contains(kw);
                boolean matchPkg = entry.packageName != null && entry.packageName.toLowerCase(Locale.ROOT).contains(kw);
                if (!matchMsg && !matchTag && !matchMod && !matchPkg) {
                    continue;
                }
            }
            result.add(entry);
        }
        return result;
    }

    private static boolean matchesLevel(LogEntry entry, String levelFilter) {
        if (levelFilter == null || levelFilter.isEmpty() || LEVEL_ALL.equals(levelFilter)) {
            return true;
        }
        if (LEVEL_ERROR.equals(levelFilter)) {
            return entry.isError();
        }
        if (LEVEL_WARN_PLUS.equals(levelFilter)) {
            return entry.isError() || entry.isWarn();
        }
        return levelFilter.equals(entry.level);
    }

    public static int countErrors(List<LogEntry> list) {
        if (list == null) return 0;
        int count = 0;
        for (LogEntry e : list) {
            if (e != null && e.isError()) count++;
        }
        return count;
    }

    public static List<String> getPackages(Context context) {
        loadLogsIfNeeded(context);
        List<String> list = new ArrayList<>();
        list.add("全部");
        synchronized (AutoTrackLogManager.class) {
            list.addAll(packages);
        }
        return list;
    }

    public static void clearLogs(Context context) {
        Context ctx = context != null ? context.getApplicationContext() : appContext;
        synchronized (AutoTrackLogManager.class) {
            clearGeneration++;
            logs.clear();
            packages.clear();
        }
        synchronized (logFileWriter) {
            logFileWriter.reset();
            if (ctx != null) {
                File file = new File(ctx.getFilesDir(), LOG_FILE_NAME);
                if (file.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    file.delete();
                }
                File tmp = new File(ctx.getFilesDir(), LOG_FILE_NAME + ".tmp");
                if (tmp.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
            }
        }
        if (ctx != null) {
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().remove(LEGACY_LOGS_KEY).apply();
        }
        Runnable obs = observer;
        if (obs != null) obs.run();
    }

    /**
     * 写入系统剪贴板的日志文本上限（UTF-16 字符数）。
     * Binder 事务缓冲区约 1MB，原始日志动辄 3~4MB 时会直接触发
     * TransactionTooLargeException 导致闪退；留足余量后只复制最近日志。
     */
    public static final int CLIPBOARD_SAFE_CHARS = 100_000;

    /**
     * 生成可安全写入剪贴板的导出文本：超长时按时间倒序截取最近一段日志，
     * 并在筛选条件里注明截断情况（完整日志请使用「分享日志」导出文件）。
     */
    public static String formatClipboardText(List<LogEntry> chronologicalEntries, String filterSummary) {
        if (chronologicalEntries == null) return "";
        String full = formatExportText(chronologicalEntries, filterSummary);
        if (full.length() <= CLIPBOARD_SAFE_CHARS) return full;

        int budget = CLIPBOARD_SAFE_CHARS - 512;
        int total = chronologicalEntries.size();
        int start = total;
        int used = 0;
        for (int i = total - 1; i >= 0; i--) {
            LogEntry e = chronologicalEntries.get(i);
            if (e == null) continue;
            int len = (e.message == null ? 0 : e.message.length()) + 96;
            if (used + len > budget && start < total) break;
            used += len;
            start = i;
        }
        List<LogEntry> tail = chronologicalEntries.subList(start, total);
        String prefix = (filterSummary == null || filterSummary.isEmpty()) ? "" : filterSummary + "；";
        String truncatedSummary = prefix + "日志过大，剪贴板仅保留最近 " + tail.size() + "/" + total
                + " 条（完整日志请使用分享导出文件）";
        String text = formatExportText(tail, truncatedSummary);
        // 保险丝：即便单条日志异常巨大，也绝不把超过 Binder 上限的文本写进剪贴板
        return text.length() > CLIPBOARD_SAFE_CHARS ? text.substring(0, CLIPBOARD_SAFE_CHARS) : text;
    }

    public static String formatExportText(List<LogEntry> entries, String filterSummary) {
        StringBuilder sb = new StringBuilder();
        int errCount = 0;
        int warnCount = 0;
        if (entries != null) {
            for (LogEntry e : entries) {
                if (e == null) continue;
                if (e.isError()) errCount++;
                else if (e.isWarn()) warnCount++;
            }
        }
        sb.append("--- 布卡记账 运行日志 ---\n");
        sb.append("应用版本: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
        sb.append("设备环境: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("导出时间: ").append(formatNow()).append("\n");
        if (filterSummary != null && !filterSummary.isEmpty()) {
            sb.append("筛选条件: ").append(filterSummary).append("\n");
        }
        sb.append("统计: 共 ").append(entries != null ? entries.size() : 0)
                .append(" 条（报错 ").append(errCount)
                .append(" · 警告 ").append(warnCount).append("）\n\n");
        if (entries != null) {
            for (LogEntry e : entries) {
                if (e == null) continue;
                sb.append("[").append(e.time).append("] [").append(e.level).append("] [")
                        .append(e.module).append("] ")
                        .append(e.tag.isEmpty() ? e.packageName : e.tag);
                if (e.repeatCount > 1) {
                    sb.append(" (×").append(e.repeatCount).append(")");
                }
                sb.append(": ").append(e.message).append("\n");
            }
        }
        return sb.toString();
    }
}
