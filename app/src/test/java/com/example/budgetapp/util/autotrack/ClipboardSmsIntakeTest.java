package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class ClipboardSmsIntakeTest {

    @Test
    public void normalizeClipboardTextTrimsAndNormalizesLineBreaks() {
        String raw = "  \u00A0【招商银行】您尾号1234账户消费12.00元\r\n可用余额100.00元\r  ";
        String normalized = ClipboardSmsIntake.normalizeClipboardText(raw);
        assertEquals("【招商银行】您尾号1234账户消费12.00元\n可用余额100.00元", normalized);
        assertEquals("", ClipboardSmsIntake.normalizeClipboardText(null));
    }

    @Test
    public void acceptableClipboardTextEnforcesLengthBounds() {
        assertFalse(ClipboardSmsIntake.isAcceptableClipboardText(null));
        assertFalse(ClipboardSmsIntake.isAcceptableClipboardText("12345"));
        assertTrue(ClipboardSmsIntake.isAcceptableClipboardText("123456"));
        assertTrue(ClipboardSmsIntake.isAcceptableClipboardText(repeat('a', 2000)));
        assertFalse(ClipboardSmsIntake.isAcceptableClipboardText(repeat('a', 2001)));
    }

    @Test
    public void fingerprintIsStableAndDistinguishesContent() {
        String body = "【招商银行】您尾号1234账户消费12.00元";
        String fp1 = ClipboardSmsIntake.fingerprint(body);
        String fp2 = ClipboardSmsIntake.fingerprint(body);
        String fp3 = ClipboardSmsIntake.fingerprint(body + " ");
        assertNotNull(fp1);
        assertEquals(64, fp1.length());
        assertEquals(fp1, fp2);
        assertNotEquals(fp1, fp3);
        assertTrue(fp1.matches("[0-9a-f]{64}"));
    }

    @Test
    public void normalizedClipboardVariantsShareFingerprint() {
        String a = ClipboardSmsIntake.normalizeClipboardText(" 消费12.00元\r\n");
        String b = ClipboardSmsIntake.normalizeClipboardText("消费12.00元\n\u00A0");
        assertEquals(ClipboardSmsIntake.fingerprint(a), ClipboardSmsIntake.fingerprint(b));
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) sb.append(c);
        return sb.toString();
    }
}
