package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class OemLiveNoticeRouterTest {

    @Test
    public void attachExtrasForPlatform_unsupportedOrNullPlatformReturnsFalse() {
        assertFalse(OemLiveNoticeRouter.attachExtrasForPlatform(
                null, null, "支出 ¥12.00", "餐饮", "¥12.00", false));
        assertFalse(OemLiveNoticeRouter.attachExtrasForPlatform(
                OemLiveNoticeAdapter.Platform.NONE, null, "支出 ¥12.00", "餐饮", "¥12.00", false));
        assertFalse(OemLiveNoticeRouter.attachExtrasForPlatform(
                OemLiveNoticeAdapter.Platform.XIAOMI_HYPEROS, null, "支出 ¥12.00", "餐饮", "¥12.00", false));
    }

    @Test
    public void attachExtrasForPlatform_nonXiaomiWithNullBuilderFallsBackSafely() {
        assertFalse(OemLiveNoticeRouter.attachExtrasForPlatform(
                OemLiveNoticeAdapter.Platform.OPPO_COLOROS, null, "支出 ¥12.00", "餐饮", "¥12.00", false));
        assertFalse(OemLiveNoticeRouter.attachExtrasForPlatform(
                OemLiveNoticeAdapter.Platform.VIVO_ORIGINOS, null, "支出 ¥12.00", "餐饮", "¥12.00", false));
        assertFalse(OemLiveNoticeRouter.attachExtrasForPlatform(
                OemLiveNoticeAdapter.Platform.HONOR_MAGICOS, null, "支出 ¥12.00", "餐饮", "¥12.00", false));
    }

    @Test
    public void attachNonXiaomiLiveExtras_matchesDetectedPlatformBehavior() {
        boolean viaRouter = OemLiveNoticeRouter.attachNonXiaomiLiveExtras(
                null, "支出 ¥12.00", "餐饮", "¥12.00", false);
        boolean viaExplicit = OemLiveNoticeRouter.attachExtrasForPlatform(
                OemLiveNoticeRouter.detectPlatform(), null, "支出 ¥12.00", "餐饮", "¥12.00", false);
        assertEquals(viaExplicit, viaRouter);
    }

    @Test
    public void superIslandNotifier_oemModeConstantsAndNullContextFallback() {
        assertEquals("floating", SuperIslandNotifier.MODE_FLOATING);
        assertEquals("super_island", SuperIslandNotifier.MODE_SUPER_ISLAND);
        assertEquals("oppo_fluid", SuperIslandNotifier.MODE_OPPO_FLUID);
        assertEquals("vivo_atomic", SuperIslandNotifier.MODE_VIVO_ATOMIC);
        assertEquals("honor_capsule", SuperIslandNotifier.MODE_HONOR_CAPSULE);
        assertEquals("live", SuperIslandNotifier.MODE_LIVE);
        assertEquals(SuperIslandNotifier.MODE_FLOATING, SuperIslandNotifier.getMode(null));
        SuperIslandNotifier.setMode(null, "unknown_oem_mode");
    }
}
