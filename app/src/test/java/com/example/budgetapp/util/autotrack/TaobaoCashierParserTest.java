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
}
