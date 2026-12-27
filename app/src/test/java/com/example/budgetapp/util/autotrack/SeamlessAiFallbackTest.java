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
}
