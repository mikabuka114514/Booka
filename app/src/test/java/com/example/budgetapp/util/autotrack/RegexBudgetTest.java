package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 用户正则预算护栏纯 JVM 测试（OPT-P1-3 / ReDoS 防护）。
 */
public class RegexBudgetTest {

    @Test
    public void catastrophicBacktrackingIsInterruptedAndReturnsFallbackQuickly() {
        Pattern evil = Pattern.compile("(a+)+$");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5000; i++) sb.append('a');
        sb.append('!'); // 末尾非 a 使 (a+)+$ 无法成功匹配并引发指数级回溯

        long start = System.nanoTime();
        Boolean result = RegexBudget.runWithBudget(
                evil, sb.toString(), 8192, 2_000_000, 30_000_000L,
                Boolean.FALSE, matcher -> matcher.matches());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;

        assertFalse("超预算回溯必须返回 fallback(false)，不能假报匹配", result);
        assertTrue("回溯应在预算附近快速中断而不是卡死，实际耗时=" + elapsedMs + "ms",
                elapsedMs < 2_000L);
    }

    @Test
    public void subSequenceViewsShareOneStepCounterAndCannotResetBudget() {
        CharSequence root = RegexBudget.boundedInput("abcdefghijklmnopqrstuvwxyz", 8192, 950, 60_000_000_000L);
        int completedCharAt = 0;
        boolean threw = false;
        try {
            // 两次 subSequence 各计入 1 步共享预算（累计 2 步）
            CharSequence child = root.subSequence(2, 26);
            CharSequence grandChild = child.subSequence(0, 20);

            for (int i = 0; i < 300; i++) { root.charAt(0); completedCharAt++; }
            for (int i = 0; i < 300; i++) { child.charAt(1); completedCharAt++; }
            // 前两组 + 第三组前 348 次共 948 次 charAt + 2 次 subSequence = 恰好 950 步；
            // 孙视图上的下一次 charAt 是第 951 次共享操作，必须立即中断（若子视图重置计数则不会在此抛出）。
            for (int i = 0; i < 400; i++) { grandChild.charAt(0); completedCharAt++; }
        } catch (RegexBudget.BudgetExceededException expected) {
            threw = true;
        }
        assertTrue("必须在孙视图触发共享预算耗尽异常", threw);
        assertEquals("父/子/孙视图共享同一计数器，精确完成 948 次 charAt 后超限", 948, completedCharAt);
    }

    @Test
    public void captureGroupsReturnExactPlainStringsUnpollutedByWrapper() {
        Pattern p = Pattern.compile("([¥￥])\\s*([0-9]+\\.[0-9]{2})");
        CharSequence input = RegexBudget.boundedInput("商品：拿铁 实付 ¥28.50 元", 8192, 100_000, 1_000_000_000L);
        java.util.regex.Matcher m = p.matcher(input);
        assertTrue(m.find());
        assertEquals("¥28.50", m.group(0));
        assertEquals("¥", m.group(1));
        assertEquals("28.50", m.group(2));
    }

    @Test
    public void inputLongerThanMaxLengthIsTruncatedToMaxLength() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 100; i++) sb.append("xyz");
        CharSequence input = RegexBudget.boundedInput(sb.toString(), 10, 10_000, 1_000_000_000L);
        assertEquals(10, input.length());
        assertEquals(10, input.toString().length());
        assertEquals(sb.substring(0, 10), input.toString());
    }

    @Test
    public void normalRegexMatchSemanticsAreUnchangedUnderBudget() {
        Pattern digits = Pattern.compile("^[0-9]+$");
        assertEquals(Boolean.TRUE, RegexBudget.runWithBudget(
                digits, "12345678", 8192, 100_000, 1_000_000_000L, false, m -> m.matches()));
        assertEquals(Boolean.FALSE, RegexBudget.runWithBudget(
                digits, "12ab56", 8192, 100_000, 1_000_000_000L, false, m -> m.matches()));
        // 空输入或 null 安全
        assertEquals(Boolean.TRUE, RegexBudget.runWithBudget(
                Pattern.compile("^$"), null, 8192, 100_000, 1_000_000_000L, false, m -> m.matches()));
    }
}
