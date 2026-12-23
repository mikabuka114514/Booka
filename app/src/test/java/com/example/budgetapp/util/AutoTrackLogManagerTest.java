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
    }

    @Test
    public void vendorNoise_dropsComposeAccessibilityDrawingOrderWarning() {
        assertTrue(AutoTrackLogManager.isVendorNoiseLine(
                "AccessibilityDelegate",
                "Drawing order is not available, was AccessibilityNodeInfo requested for a child node before its parent?"));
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
}