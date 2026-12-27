package com.example.budgetapp.util.autotrack;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * 剪贴板短信自动识别。
 *
 * <p>用户在短信/任意应用复制银行或支付动账短信后，回到本应用前台时读取一次剪贴板文本，
 * 纯本地命中规则后复用短信通道的解析、自动记账与核对窗链路（见 {@link SmsIntakeDispatcher}）。
 * 默认关闭，无短信权限也可使用；仅应用回到前台时检查，不做后台轮询。</p>
 */
public final class ClipboardSmsIntake {

    private static final String TAG = "ClipboardSmsIntake";
    private static final int MIN_TEXT_LENGTH = 6;
    private static final int MAX_TEXT_LENGTH = 2000;
    /** 等窗口获得焦点后再读剪贴板（Android 10+ 仅前台可读）。 */
    private static final long READ_DELAY_MS = 260L;

    private static volatile long lastCheckAtMs = 0L;

    private ClipboardSmsIntake() {
    }

    /**
     * 应用回到前台且已解锁时调用一次；读取剪贴板并提交短信通道解析。
     */
    public static void checkOnForeground(final Context context) {
        if (context == null) return;
        final Context appContext = context.getApplicationContext();
        if (appContext == null) return;
        if (!SmsBillParser.isClipboardIntakeEnabled(appContext)) return;
        getMainHandler().postDelayed(() -> readAndHandle(appContext), READ_DELAY_MS);
    }

    private static void readAndHandle(Context appContext) {
        try {
            if (!SmsBillParser.isClipboardIntakeEnabled(appContext)) return;
            long now = System.currentTimeMillis();
            // 同一次前台恢复内只读一次，避免多个页面恢复时重复触发系统剪贴板提示
            if (now - lastCheckAtMs < 500L) return;
            lastCheckAtMs = now;

            ClipboardManager manager = (ClipboardManager) appContext
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager == null || !manager.hasPrimaryClip()) return;
            ClipDescription description = manager.getPrimaryClipDescription();
            if (description == null
                    || !description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)) {
                return;
            }
            ClipData clip = manager.getPrimaryClip();
            if (clip == null || clip.getItemCount() <= 0) return;
            ClipData.Item item = clip.getItemAt(0);
            CharSequence raw = item.getText();
            if (raw == null) raw = item.coerceToText(appContext);

            String body = normalizeClipboardText(raw);
            if (!isAcceptableClipboardText(body)) return;
            String fingerprint = fingerprint(body);
            if (fingerprint == null) return;
            if (fingerprint.equals(SmsBillParser.getClipboardLastFingerprint(appContext))) {
                return;
            }

            // 先记录指纹：无论是否命中银行短信规则，同一条剪贴板内容都不再重复解析/弹窗
            SmsBillParser.setClipboardLastFingerprint(appContext, fingerprint);
            SmsIntakeDispatcher.submitAsync(
                    appContext, body, "剪贴板短信", "剪贴板短信", false, null);
        } catch (Throwable ignored) {
            // 剪贴板无权限/无焦点/系统限制时静默跳过，不影响前台页面
        }
    }

    /** 统一空白与换行，便于规则匹配与指纹去重。 */
    public static String normalizeClipboardText(CharSequence raw) {
        if (raw == null) return "";
        return raw.toString()
                .replace('\u00A0', ' ')
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .trim();
    }

    public static boolean isAcceptableClipboardText(String body) {
        if (body == null) return false;
        int length = body.length();
        return length >= MIN_TEXT_LENGTH && length <= MAX_TEXT_LENGTH;
    }

    /** 剪贴板文本内容指纹（SHA-256 小写十六进制）。 */
    public static String fingerprint(String body) {
        if (body == null) return null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(body.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Handler getMainHandler() {
        return new Handler(Looper.getMainLooper());
    }
}
