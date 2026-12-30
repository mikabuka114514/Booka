package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TaobaoCashierParserTest {

    @Test
    public void parse_matchesTaobaoPaySuccessPage() {
        TaobaoCashierParser.Result r = TaobaoCashierParser.parse(Arrays.asList(
                "支付成功",
                "实付款 ¥58.90",
                "花呗分期",
                "某品牌无线耳机",
                "查看订单"
        ));
        assertNotNull(r);
        assertEquals(58.90d, r.amount, 0.001d);
        assertEquals("花呗", r.account);
        assertEquals("某品牌无线耳机", r.title);
        assertTrue(r.confidence < DecisionEngine.CONFIDENCE_AUTO_POST);
    }

    @Test
    public void parse_ignoresConfirmOnlyPage() {
        TaobaoCashierParser.Result r = TaobaoCashierParser.parse(Arrays.asList(
                "确认订单",
                "实付款 ¥58.90",
                "提交订单"
        ));
        assertNull(r);
    }

    @Test
    public void parse_ignoresChatOrSummaryContainingPaySuccess() {
        TaobaoCashierParser.Result r = TaobaoCashierParser.parse(Arrays.asList(
                "客服",
                "亲，您的订单支付成功了吗",
                "¥58.90"
        ));
        assertNull(r);
    }

    @Test
    public void parse_ignoresBillListPage() {
        TaobaoCashierParser.Result r = TaobaoCashierParser.parse(Arrays.asList(
                "账单",
                "筛选交易",
                "查找交易",
                "支付成功",
                "¥58.90"
        ));
        assertNull(r);
    }

    @Test
    public void parse_skipsUiLabelsAndAcceptsMergedSuccessLine() {
        TaobaoCashierParser.Result r = TaobaoCashierParser.parse(Arrays.asList(
                "返回",
                "客服",
                "淘宝",
                "支付成功 ¥58.90",
                "花呗",
                "某保温杯"
        ));
        assertNotNull(r);
        assertEquals(58.90d, r.amount, 0.001d);
        assertEquals("花呗", r.account);
        assertEquals("某保温杯", r.title);
    }
}
