package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;

/**
 * 通话状态守卫：语音/视频通话期间跳过无障碍识屏与自动记账确认触发，
 * 避免通话界面文字被误识别成账单或弹窗打断通话。
 *
 * <p>主判据是音频模式（MODE_IN_COMMUNICATION / MODE_IN_CALL），辅以常见通话页 Activity 类名；
 * 不做任何网络/权限查询，可在无障碍主线程安全调用。</p>
 */
public final class CallStateGuard {

    /** 已知通话页 Activity 类名特征（微信语音/视频、QQ 音视频、会议类 App 等）。 */
    private static final String[] CALL_ACTIVITY_MARKERS = {
            "VoiceCallUI",
            "plugin.voip",
            ".av.ui.AVActivity",
            "AVActivity",
            "VoiceCallActivity",
            "VideoCallActivity",
            "AudioCallActivity",
            "TalkRoom",
            "VoiceChat",
            "MeetingActivity",
            "ConferenceActivity",
            "InCallActivity",
            "CallActivity",
            "LiveKit",
            "RtcCall"
    };

    /** 音频模式短时缓存（ms）：避免每次无障碍事件都跨进程调用 AudioManager.getMode()。 */
    static final long AUDIO_MODE_CACHE_MS = 1_500L;

    private static final class AudioModeCache {
        final int mode;
        final long elapsedMs;

        AudioModeCache(int mode, long elapsedMs) {
            this.mode = mode;
            this.elapsedMs = elapsedMs;
        }
    }

    private static volatile AudioModeCache sAudioModeCache;

    private CallStateGuard() {
    }

    public static boolean isInVoiceOrVideoCall(Context context) {
        return isInVoiceOrVideoCall(context, "");
    }

    public static boolean isInVoiceOrVideoCall(Context context, String activityClassName) {
        if (isCallActivity(activityClassName)) return true;
        if (context == null) return false;
        try {
            long now = SystemClock.elapsedRealtime();
            AudioModeCache cached = sAudioModeCache;
            if (cached != null && !shouldRefreshAudioMode(now, cached.elapsedMs)) {
                return isCallAudioMode(cached.mode);
            }
            AudioManager audioManager = (AudioManager) context.getApplicationContext()
                    .getSystemService(Context.AUDIO_SERVICE);
            if (audioManager != null) {
                int mode = audioManager.getMode();
                sAudioModeCache = new AudioModeCache(mode, now);
                return isCallAudioMode(mode);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 纯逻辑：音频模式缓存是否过期或时钟回退。 */
    static boolean shouldRefreshAudioMode(long nowElapsedMs, long cachedElapsedMs) {
        return cachedElapsedMs < 0L || nowElapsedMs < cachedElapsedMs
                || nowElapsedMs - cachedElapsedMs >= AUDIO_MODE_CACHE_MS;
    }

    /** 纯逻辑：音频模式是否处于通话态。 */
    public static boolean isCallAudioMode(int mode) {
        return mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL;
    }

    /** 纯逻辑：Activity 类名是否属于已知通话/会议页面。 */
    public static boolean isCallActivity(String className) {
        if (className == null || className.isEmpty()) return false;
        for (String marker : CALL_ACTIVITY_MARKERS) {
            if (className.contains(marker)) return true;
        }
        return false;
    }
}
