package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.media.AudioManager;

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

    private CallStateGuard() {
    }

    public static boolean isInVoiceOrVideoCall(Context context) {
        return isInVoiceOrVideoCall(context, "");
    }

    public static boolean isInVoiceOrVideoCall(Context context, String activityClassName) {
        if (isCallActivity(activityClassName)) return true;
        if (context == null) return false;
        try {
            AudioManager audioManager = (AudioManager) context.getApplicationContext()
                    .getSystemService(Context.AUDIO_SERVICE);
            if (audioManager != null && isCallAudioMode(audioManager.getMode())) return true;
        } catch (Throwable ignored) {
        }
        return false;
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
