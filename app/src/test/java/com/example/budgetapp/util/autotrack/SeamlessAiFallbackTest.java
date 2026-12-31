package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SeamlessAiFallbackTest {

    @Test
    public void gateRequiresEnabledAiAndSafePage() {
        assertTrue(SeamlessAiFallback.shouldAttempt(true, true, true, false, 1000L, 0L, 20000L));
        assertFalse(SeamlessAiFallback.shouldAttempt(false, true, true, false, 1000L, 0L, 20000L));
        assertFalse(SeamlessAiFallback.shouldAttempt(true, false, true, false, 1000L, 0L, 20000L));
        assertFalse(SeamlessAiFallback.shouldAttempt(true, true, false, false, 1000L, 0L, 20000L));
        assertFalse(SeamlessAiFallback.shouldAttempt(true, true, true, true, 1000L, 0L, 20000L));
    }

    @Test
    public void cooldownBlocksRepeatTriggerOnSamePage() {
        assertFalse(SeamlessAiFallback.shouldAttempt(true, true, true, false, 30000L, 20000L, 20000L));
        assertFalse(SeamlessAiFallback.shouldAttempt(true, true, true, false, 39999L, 20000L, 20000L));
        assertTrue(SeamlessAiFallback.shouldAttempt(true, true, true, false, 40000L, 20000L, 20000L));
    }

    @Test
    public void pageKeyNormalizesNullAndWhitespace() {
        assertEquals("com.eg.android.AlipayGphone|OrderDetail",
                SeamlessAiFallback.normalizeKey(" com.eg.android.AlipayGphone ", " OrderDetail "));
        assertEquals("com.tencent.mm|", SeamlessAiFallback.normalizeKey("com.tencent.mm", null));
    }

    @Test
    public void sharedScreenshotIntervalGuardsRapidBackToBackCalls() {
        assertTrue(ScreenOcrFallback.isScreenshotIntervalSatisfied(1000L, 0L, 1500L));
        assertFalse(ScreenOcrFallback.isScreenshotIntervalSatisfied(2000L, 1000L, 1500L));
        assertFalse(ScreenOcrFallback.isScreenshotIntervalSatisfied(2499L, 1000L, 1500L));
        assertTrue(ScreenOcrFallback.isScreenshotIntervalSatisfied(2500L, 1000L, 1500L));
        assertTrue(ScreenOcrFallback.isScreenshotIntervalSatisfied(500L, 1000L, 1500L));

        assertTrue(ScreenOcrFallback.tryAcquireScreenshotSlot(10_000L));
        assertFalse(ScreenOcrFallback.tryAcquireScreenshotSlot(11_400L));
        assertTrue(ScreenOcrFallback.tryAcquireScreenshotSlot(11_500L));
    }

    @Test
    public void suppressesRepeatSeamlessTriggerWithinConfirmOrPackageWindow() {
        assertFalse(SeamlessAiFallback.shouldSuppressForPackage(20_000L, 0L, 0L, 10_000L, 10_000L));
        assertTrue(SeamlessAiFallback.shouldSuppressForPackage(25_000L, 20_000L, 0L, 10_000L, 10_000L));
        assertFalse(SeamlessAiFallback.shouldSuppressForPackage(30_000L, 20_000L, 0L, 10_000L, 10_000L));
        assertTrue(SeamlessAiFallback.shouldSuppressForPackage(23_400L, 0L, 20_000L, 10_000L, 10_000L));
        assertFalse(SeamlessAiFallback.shouldSuppressForPackage(30_000L, 0L, 20_000L, 10_000L, 10_000L));
        // 时钟回退时不误抑
        assertFalse(SeamlessAiFallback.shouldSuppressForPackage(19_000L, 20_000L, 20_000L, 10_000L, 10_000L));
    }
}
