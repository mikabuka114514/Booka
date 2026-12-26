package com.example.budgetapp.util;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.provider.Settings;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 系统语音识别服务解析与错误提示工具。
 *
 * `SpeechRecognizer.isRecognitionAvailable()` 只检查系统里是否存在 RecognitionService，
 * 不会检查系统是否选中了默认服务。HyperOS / 部分国产 ROM 上默认服务未配置
 * （Settings.Secure.VOICE_RECOGNITION_SERVICE 为空），此时直接用系统默认创建识别器
 * 会在 startListening 时打印 “no selected voice recognition service” 并回调 ERROR_CLIENT。
 * 因此优先使用系统默认服务；默认服务缺失或不在可查询列表里时，从 PackageManager
 * 查询到的服务中挑选系统预装 / 常见语音服务显式传入。
 */
public final class SystemSpeechRecognitionHelper {

    private SystemSpeechRecognitionHelper() {
    }

    /**
     * 解析可用的系统语音识别服务组件。
     */
    public static ComponentName resolveRecognitionComponent(Context context) {
        if (context == null) return null;
        List<ResolveInfo> resolved;
        try {
            resolved = context.getPackageManager().queryIntentServices(
                    new Intent(RecognitionService.SERVICE_INTERFACE), 0);
        } catch (Throwable t) {
            return null;
        }
        if (resolved == null) return null;
        ArrayList<ComponentName> candidates = new ArrayList<>();
        String selfPkg = context.getPackageName();
        for (ResolveInfo info : resolved) {
            if (info == null || info.serviceInfo == null) continue;
            if (selfPkg.equals(info.serviceInfo.packageName)) continue;
            if (!info.serviceInfo.exported) continue;
            candidates.add(new ComponentName(
                    info.serviceInfo.packageName, info.serviceInfo.name));
        }
        if (candidates.isEmpty()) return null;

        try {
            String selected = Settings.Secure.getString(
                    context.getContentResolver(), "voice_recognition_service");
            if (selected != null && !selected.trim().isEmpty()) {
                ComponentName cn = ComponentName.unflattenFromString(selected);
                if (cn != null && candidates.contains(cn)) {
                    return cn;
                }
            }
        } catch (Throwable ignored) {
        }
        return pickBestRecognitionComponent(context, candidates);
    }

    private static ComponentName pickBestRecognitionComponent(
            Context context, List<ComponentName> candidates) {
        ComponentName best = candidates.get(0);
        int bestScore = scoreRecognitionComponent(context, best);
        for (int i = 1; i < candidates.size(); i++) {
            ComponentName candidate = candidates.get(i);
            int score = scoreRecognitionComponent(context, candidate);
            if (score > bestScore) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }

    private static int scoreRecognitionComponent(Context context, ComponentName component) {
        int score = 0;
        try {
            ServiceInfo si = context.getPackageManager().getServiceInfo(component, 0);
            if (si.enabled) score += 5;
            ApplicationInfo appInfo = si.applicationInfo;
            if (appInfo != null && (appInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                score += 10;
            }
        } catch (Throwable ignored) {
        }
        String pkg = component.getPackageName().toLowerCase(Locale.ROOT);
        if (pkg.equals("com.miui.voiceassist") || pkg.startsWith("com.xiaomi.")) {
            score += 20;
        } else if (pkg.equals("com.google.android.googlequicksearchbox")
                || pkg.equals("com.google.android.tts")) {
            score += 15;
        } else if (pkg.startsWith("com.huawei.vassistant")
                || pkg.startsWith("com.hihonor.")) {
            score += 15;
        } else if (pkg.contains("iflytek") || pkg.contains("speech") || pkg.contains("voice")) {
            score += 3;
        }
        if (component.getClassName().contains("RecognitionService")) score += 2;
        return score;
    }

    /**
     * 把 SpeechRecognizer 错误码转换为用户可读的中文提示。
     */
    public static String describeError(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "需要麦克风权限，请在系统设置中允许布卡记账使用麦克风。";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "系统语音识别网络异常，请检查网络后重试。";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "系统语音识别正忙，请稍后重试。";
            case SpeechRecognizer.ERROR_AUDIO:
                return "麦克风可能被占用，请检查后重试。";
            case SpeechRecognizer.ERROR_SERVER:
                return "系统语音识别服务异常，请稍后重试。";
            case SpeechRecognizer.ERROR_CLIENT:
                return "系统语音识别服务连接失败，请确认系统语音输入/语音识别已启用后重试。";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return "系统语音识别暂不支持中文，请检查系统语音输入语言设置。";
            default:
                return "语音识别失败（错误码 " + error + "），请再试一次。";
        }
    }
}
