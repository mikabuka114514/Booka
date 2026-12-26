package com.example.budgetapp.util;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityManager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

public class ShizukuManager {

    private static final long COMMAND_TIMEOUT_MS = 10_000L;

    private static String getAccessibilityServiceComponent(Context context) {
        return context.getPackageName() + "/com.google.android.accessibility.selecttospeak.SelectToSpeakService";
    }

    /**
     * 判断当前系统是否运行了 Shizuku 服务
     */
    public static boolean isShizukuAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 后台线程有限等待 Shizuku Binder 就绪；Shizuku 未安装时立即返回 false。
     * 禁止在主线程调用。
     */
    public static boolean waitForShizukuBinder(Context context, long timeoutMs) {
        if (isShizukuAvailable()) return true;
        if (context == null || timeoutMs <= 0) return false;
        try {
            context.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
        } catch (Throwable t) {
            return false;
        }
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(50);
            if (isShizukuAvailable()) return true;
        }
        return isShizukuAvailable();
    }

    /**
     * 判断当前 App 是否获得了 Shizuku 的权限
     */
    public static boolean hasShizukuPermission() {
        if (!isShizukuAvailable()) {
            return false;
        }
        try {
            if (Shizuku.isPreV11()) {
                return false;
            }
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Shizuku 服务已运行且本应用已获得授权。
     */
    public static boolean isShizukuReady() {
        return isShizukuAvailable() && hasShizukuPermission();
    }

    public static void requestPermission(int requestCode) {
        if (isShizukuAvailable() && !hasShizukuPermission()) {
            Shizuku.requestPermission(requestCode);
        }
    }

    public static String execCommand(String command) {
        return execCommand(new String[]{"sh", "-c", command});
    }

    private static final class ProcessResult {
        final String output;
        final int exitCode;
        final boolean finished;

        ProcessResult(String output, int exitCode, boolean finished) {
            this.output = output;
            this.exitCode = exitCode;
            this.finished = finished;
        }
    }

    private static ProcessResult runProcess(String[] command, long timeoutMs) throws Exception {
        Process process = newProcess(command);
        if (process == null) return new ProcessResult(null, -1, false);

        StringBuilder output = new StringBuilder();
        Thread stdoutThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (output) {
                        output.append(line).append("\n");
                    }
                }
            } catch (Throwable ignored) {
            }
        }, "shizuku-stdout");
        Thread stderrThread = new Thread(() -> {
            try (InputStream err = process.getErrorStream()) {
                byte[] buf = new byte[1024];
                while (err.read(buf) != -1) {
                    // 排空 stderr，避免子进程写满缓冲区阻塞
                }
            } catch (Throwable ignored) {
            }
        }, "shizuku-stderr");
        stdoutThread.setDaemon(true);
        stderrThread.setDaemon(true);
        stdoutThread.start();
        stderrThread.start();

        boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
        if (!finished) process.destroyForcibly();
        try {
            stdoutThread.join(1000);
            stderrThread.join(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!finished) return new ProcessResult(null, -1, false);
        String text;
        synchronized (output) {
            text = output.toString().trim();
        }
        return new ProcessResult(text, process.exitValue(), true);
    }

    /**
     * 通过 Shizuku 执行命令并返回 stdout。命令超时或失败时返回 null。
     */
    public static String execCommand(String[] command) {
        try {
            ProcessResult result = runProcess(command, COMMAND_TIMEOUT_MS);
            return result.finished ? result.output : null;
        } catch (Throwable t) {
            t.printStackTrace();
            return null;
        }
    }

    /**
     * 执行系统设置类命令，返回退出码是否成功。
     */
    public static boolean execCommandOk(String[] command) {
        try {
            ProcessResult result = runProcess(command, COMMAND_TIMEOUT_MS);
            return result.finished && result.exitCode == 0;
        } catch (Throwable t) {
            t.printStackTrace();
            return false;
        }
    }

    /**
     * 纯 Shizuku 截图：直接调用系统 screencap，不需要 MediaProjection 授权弹窗。
     * 必须在后台线程调用。
     */
    public static Bitmap captureScreenshot() {
        if (!isShizukuReady()) return null;
        try {
            Process process = newProcess(new String[]{"screencap", "-p"});
            if (process == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thread stdoutThread = new Thread(() -> {
                try (InputStream inputStream = process.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = inputStream.read(buf)) != -1) {
                        out.write(buf, 0, n);
                    }
                } catch (Throwable ignored) {
                }
            }, "shizuku-screencap");
            Thread stderrThread = new Thread(() -> {
                try (InputStream err = process.getErrorStream()) {
                    byte[] buf = new byte[1024];
                    while (err.read(buf) != -1) {
                        // 排空 stderr
                    }
                } catch (Throwable ignored) {
                }
            }, "shizuku-screencap-err");
            stdoutThread.setDaemon(true);
            stderrThread.setDaemon(true);
            stdoutThread.start();
            stderrThread.start();

            boolean finished = process.waitFor(COMMAND_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (!finished) process.destroyForcibly();
            try {
                stdoutThread.join(2000);
                stderrThread.join(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (!finished) return null;
            byte[] data = out.toByteArray();
            if (data.length == 0) return null;
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        } catch (Throwable t) {
            t.printStackTrace();
            return null;
        }
    }

    private static Process newProcess(String[] command) throws Exception {
        Method newProcessMethod = Shizuku.class.getDeclaredMethod(
                "newProcess",
                String[].class,
                String[].class,
                String.class
        );
        newProcessMethod.setAccessible(true);
        return (Process) newProcessMethod.invoke(null, new Object[]{command, null, null});
    }

    public static boolean isAccessibilityRunning(Context context) {
        AccessibilityManager am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null) return false;
        List<AccessibilityServiceInfo> enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        if (enabledServices != null) {
            String expectedPrefix = context.getPackageName() + "/";
            for (AccessibilityServiceInfo service : enabledServices) {
                String id = service.getId();
                if (id != null && id.startsWith(expectedPrefix) && id.contains("SelectToSpeakService")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean enableAccessibilityService(Context context) {
        if (!hasShizukuPermission()) return false;

        String currentServices = execCommand(new String[]{"settings", "get", "secure", "enabled_accessibility_services"});
        Set<String> serviceSet = new LinkedHashSet<>();
        if (currentServices != null && !currentServices.isEmpty() && !"null".equalsIgnoreCase(currentServices)) {
            String[] split = currentServices.split(":");
            serviceSet.addAll(Arrays.asList(split));
        }

        serviceSet.add(getAccessibilityServiceComponent(context));
        String updatedServices = String.join(":", serviceSet);

        boolean servicesOk = execCommandOk(new String[]{"settings", "put", "secure", "enabled_accessibility_services", updatedServices});
        boolean enabledOk = execCommandOk(new String[]{"settings", "put", "secure", "accessibility_enabled", "1"});

        return servicesOk && enabledOk;
    }
}
