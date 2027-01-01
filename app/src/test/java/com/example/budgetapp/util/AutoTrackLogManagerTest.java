package com.example.budgetapp.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link AutoTrackLogManager} 厂商/框架噪声过滤规则单测。
 */
public class AutoTrackLogManagerTest {

    @Test
    public void vendorNoise_dropsHyperOsLogsFromBookaProcess() {
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "ub.poorka.booka",
                "hiddenapi: Accessing hidden field Landroid/view/View$ListenerInfo;->mOnDragListener:Landroid/view/View$OnDragListener; (runtime_flags=0, domain=platform, api=max-target-r) from Ldev/dragshare/catcher/Bridge; (domain=app, TargetSdkVersion=36) using reflection: denied"));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "ub.poorka.booka",
                "backgroundBlur prePrepareTree update mUsed(0) impl(0xb40000784be08b88)"));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "RenderInspector",
                "QueueBuffer time out on io.github.poorka.booka/com.example.budgetapp.ui.SettingsActivity, count=1, avg=12 ms, max=12 ms."));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "SKIA",
                "CreateGraphicsPipeline shader cache missed."));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "SKIA",
                "CreateGraphicsPipeline pipeline cache missed. elapsed time: 33.74 ms."));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "RenderInspector",
                "DequeueBuffer time out on io.github.poorka.booka/com.example.budgetapp.MainActivityMarch7Alt2, count=1, avg=13 ms, max=13 ms."));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "DragSharePoC",
                "cropComposeImage failed"));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "InsetsAnimThreadDebug",
                "allViewsRemoved! last root=android.view.ViewRootImpl@f50e8cb isSwipeUpWindow=false release=true"));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "IconCustomizer",
                "getCustomizedIconW 251"));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "InputTransport",
                "PerfMonitor: 242ms so far, channel 'c633ecc io.github.poorka.booka/com.example.budgetapp.ui.SettingsActivity' consumer ~ consumed montion event,seq=2846253"));
    }

    @Test
    public void gcNoise_dropsArtInlineCacheAndHistogramLogs() {
        assertTrue(AutoTrackLogManager.isGcNoiseLine(
                "ub.poorka.booka",
                "Missing inline cache for java.lang.Object m01.d(java.lang.Object, aq0)"));
        assertTrue(AutoTrackLogManager.isGcNoiseLine(
                "ub.poorka.booka",
                "Reducing the number of considered missed Gc histogram windows from 271 to 100"));
        assertFalse(AutoTrackLogManager.isGcNoiseLine(
                "ub.poorka.booka",
                "something unexpected happened"));
        assertFalse(AutoTrackLogManager.isGcNoiseLine(
                "AutoTrack",
                "Missing inline cache for something"));
    }

    @Test
    public void vendorNoise_dropsComposeAccessibilityDrawingOrderWarning() {
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "AccessibilityDelegate",
                "Drawing order is not available, was AccessibilityNodeInfo requested for a child node before its parent?"));
    }

    @Test
    public void vendorNoise_dropsAndroid17HwuiPipelineUploaderLogs() {
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "HWUI", "PipelineInfosUploaderService not found!"));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "HWUI", "flushPendingUploads: service unavailable, data lost"));
        assertFalse(AutoTrackLogManager.isVendorNoiseLine(
                "HWUI", "OpenGLRenderer: some real rendering failure"));
    }

    @Test
    public void noisySystemTags_dropsSkiaJpegCodecInfoLogs() {
        assertTrue(AutoTrackLogManager.isNoisySystemTag("SkJpegCodec"));
        assertTrue(AutoTrackLogManager.isNoisySystemTag("JpegXmCodec"));
        assertFalse(AutoTrackLogManager.isNoisySystemTag("BookaUpdate"));
    }

    @Test
    public void vendorNoise_keepsRealSpeechRecognizerFailure() {
        assertFalse(AutoTrackLogManager.isVendorNoiseLine(
                "SpeechRecognizer", "no selected voice recognition service"));
        assertFalse(AutoTrackLogManager.isVendorNoiseLine(
                "AccessibilityDelegate", "something else"));
        assertFalse(AutoTrackLogManager.isVendorNoiseLine("AutoTrack", "页面刷新"));
    }

    @Test
    public void pageRefreshSnapshot_classifiedAsInfoAndA11yDespiteBodyKeywords() {
        String sample = "►►► [应用商店] 页面刷新 (85 节点) ◄◄◄\n"
                + "    ↳ TextView | T: [支持通控背景同步，修复异常和网络连接错误]";
        assertTrue(AutoTrackLogManager.isAccessibilityPageDump(sample));
        assertEquals(AutoTrackLogManager.LEVEL_INFO,
                AutoTrackLogManager.inferLevelFromMessage(sample));
        assertEquals(AutoTrackLogManager.MODULE_A11Y,
                AutoTrackLogManager.inferModuleFromPackageOrTag("com.app.market", "AutoTrack", sample));
    }

    @Test
    public void inferLevelFromMessage_treatsFallbackReparseSuccessAsInfo() {
        assertEquals(AutoTrackLogManager.LEVEL_INFO,
                AutoTrackLogManager.inferLevelFromMessage("统一管道：仅 text 行提取失败，已回退含 contentDescription 行重解析成功"));
        assertEquals(AutoTrackLogManager.LEVEL_ERROR,
                AutoTrackLogManager.inferLevelFromMessage("统一管道：仅 text 行提取失败"));
        assertEquals(AutoTrackLogManager.LEVEL_ERROR,
                AutoTrackLogManager.inferLevelFromMessage("已回退含 contentDescription 行，但仍提取失败"));
    }

    @Test
    public void vendorNoise_dropsMlKitCctTransportBackendLogs() {
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "TransportRuntime.CctTransportBackend",
                "Couldn't open connection, returning with 500"));
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "TransportRuntime.CctTransportBackend",
                "java.net.SocketTimeoutException: failed to connect to firebaselogging.googleapis.com after 30000ms"));
    }
}