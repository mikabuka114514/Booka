package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.media.AudioManager;

import org.junit.Test;

public class CallStateGuardTest {

    @Test
    public void callAudioModesAreDetected() {
        assertTrue(CallStateGuard.isCallAudioMode(AudioManager.MODE_IN_COMMUNICATION));
        assertTrue(CallStateGuard.isCallAudioMode(AudioManager.MODE_IN_CALL));
        assertFalse(CallStateGuard.isCallAudioMode(AudioManager.MODE_NORMAL));
        assertFalse(CallStateGuard.isCallAudioMode(AudioManager.MODE_RINGTONE));
    }

    @Test
    public void callActivityClassNamesAreDetected() {
        assertTrue(CallStateGuard.isCallActivity("com.tencent.mm.ui.conversation.VoiceCallUI"));
        assertTrue(CallStateGuard.isCallActivity("com.tencent.mm.plugin.voip.ui.VideoActivity"));
        assertTrue(CallStateGuard.isCallActivity("com.tencent.av.ui.AVActivity"));
        assertTrue(CallStateGuard.isCallActivity("com.example.meeting.MeetingActivity"));
        assertFalse(CallStateGuard.isCallActivity("com.tencent.mm.ui.LauncherUI"));
        assertFalse(CallStateGuard.isCallActivity("com.eg.android.AlipayGphone.AlipayLogin"));
        assertFalse(CallStateGuard.isCallActivity(""));
        assertFalse(CallStateGuard.isCallActivity(null));
    }

    @Test
    public void audioModeCacheRefreshesAfterTtlOrClockReset() {
        assertTrue(CallStateGuard.shouldRefreshAudioMode(1000L, -1L));
        assertFalse(CallStateGuard.shouldRefreshAudioMode(1000L, 1000L));
        assertFalse(CallStateGuard.shouldRefreshAudioMode(
                1000L + CallStateGuard.AUDIO_MODE_CACHE_MS - 1L, 1000L));
        assertTrue(CallStateGuard.shouldRefreshAudioMode(
                1000L + CallStateGuard.AUDIO_MODE_CACHE_MS, 1000L));
        assertTrue(CallStateGuard.shouldRefreshAudioMode(900L, 1000L));
    }
}
