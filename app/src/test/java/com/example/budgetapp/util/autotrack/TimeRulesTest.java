package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 时间解析单元测试。
 *
 * <p>正则出处见 {@link TimeRules} 各常量注释（附件1 R10/R14/R15）。</p>
 */
public class TimeRulesTest {

    private static Calendar cal(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c;
    }

    @Test
    public void parseTime_cnDateTimeWithSeconds() {
        // 出处：附件1 R15，Lyh/c <clinit> 中文年月日+时分秒
        long t = TimeRules.parseTime("支付时间 2024年12月08日 21:04:33");
        assertTrue(t > 0);
        Calendar c = cal(t);
        assertEquals(2024, c.get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, c.get(Calendar.MONTH));
        assertEquals(8, c.get(Calendar.DAY_OF_MONTH));
        assertEquals(21, c.get(Calendar.HOUR_OF_DAY));
        assertEquals(4, c.get(Calendar.MINUTE));
        assertEquals(33, c.get(Calendar.SECOND));
    }

    @Test
    public void parseTime_cnDateTimeWithDianAndFen() {
        // 出处：附件1 R10，vh/n「日 21点04分」
        long t = TimeRules.parseTime("2024年12月08日 21点04分");
        assertTrue(t > 0);
        assertEquals(21, cal(t).get(Calendar.HOUR_OF_DAY));
        assertEquals(4, cal(t).get(Calendar.MINUTE));
    }

    @Test
    public void parseTime_numericDateWithDash() {
        // 出处：附件1 R10/R15，yyyy-MM-dd HH:mm:ss
        long t = TimeRules.parseTime("2024-12-08 21:04:33");
        assertTrue(t > 0);
        Calendar c = cal(t);
        assertEquals(2024, c.get(Calendar.YEAR));
        assertEquals(21, c.get(Calendar.HOUR_OF_DAY));
    }

    @Test
    public void parseTime_numericDateWithDot() {
        // 出处：附件1 R10，vh/n 支持 . 分隔
        long t = TimeRules.parseTime("2024.12.08 21:04");
        assertTrue(t > 0);
        assertEquals(2024, cal(t).get(Calendar.YEAR));
    }

    @Test
    public void parseTime_monthDayUsesReferenceYear() {
        // 出处：附件1 R10，无年份时按参考时间的年份补齐；使用固定参考时间避免跨年日期边界导致单测随系统日期失败
        Calendar ref = Calendar.getInstance();
        ref.clear();
        ref.set(2026, Calendar.DECEMBER, 31, 12, 0, 0);
        long t = TimeRules.parseTimeWithPrecision("12-08 21:04", ref.getTimeInMillis())[0];
        assertTrue(t > 0);
        assertEquals(2026, cal(t).get(Calendar.YEAR));
        assertEquals(Calendar.DECEMBER, cal(t).get(Calendar.MONTH));
        assertEquals(8, cal(t).get(Calendar.DAY_OF_MONTH));

        // 参考时间在次年 1 月、月日尚未到来时回退上一年，避免跨年账单被识别成未来时间
        ref.clear();
        ref.set(2027, Calendar.JANUARY, 1, 1, 0, 0);
        long prevYear = TimeRules.parseTimeWithPrecision("12-08 21:04", ref.getTimeInMillis())[0];
        assertTrue(prevYear > 0);
        assertEquals(2026, cal(prevYear).get(Calendar.YEAR));
    }

    @Test
    public void parseTime_invalidReturnsMinusOne() {
        assertEquals(-1L, TimeRules.parseTime(""));
        assertEquals(-1L, TimeRules.parseTime(null));
        assertEquals(-1L, TimeRules.parseTime("没有时间"));
        // 非法月份
        assertEquals(-1L, TimeRules.parseTime("2024年13月40日 25:00:00"));
    }

    @Test
    public void hasTime_works() {
        assertTrue(TimeRules.hasTime("2024-12-08 21:04"));
        assertFalse(TimeRules.hasTime("纯文字无时间"));
    }

    @Test
    public void timeExp_longOrderIdDoesNotExhaustBudgetOrDropLaterDate() throws Exception {
        java.io.File file = new java.io.File("src/main/assets/time_exp_pattern.txt");
        if (!file.exists()) {
            file = new java.io.File("app/src/main/assets/time_exp_pattern.txt");
        }
        String regex = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                java.nio.charset.StandardCharsets.UTF_8).trim();
        assertFalse("不得保留嵌套量词 \\d+)+", regex.contains("|上|\\d+)+"));
        assertFalse("不得保留双重转义 (?<!\\\\d)", regex.contains("(?<!\\\\d)"));
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(regex);
        String payload = "单号420000249520261229123456789012X 2026年12月29日10:00";
        long start = System.currentTimeMillis();
        java.util.regex.Matcher m = p.matcher(payload);
        boolean found = m.find();
        long elapsed = System.currentTimeMillis() - start;
        assertTrue("长订单号后应能正常提取日期", found);
        assertTrue("匹配耗时过长: " + elapsed + "ms", elapsed < 200L);
    }
}
