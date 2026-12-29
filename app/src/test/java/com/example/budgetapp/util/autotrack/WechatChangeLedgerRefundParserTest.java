package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WechatChangeLedgerRefundParserTest {

    @Test
    public void parse_refundDetailWithOriginOrderId_extractsAmountAndLinkTag() {
        WechatChangeLedgerRefundParser.Result result = WechatChangeLedgerRefundParser.parse(Arrays.asList(
                "退款详情",
                "退款-星巴克咖啡",
                "退款金额",
                "¥32.50",
                "已退款到零钱",
                "原交易单号: 4200001234567890"
        ));

        assertNotNull(result);
        assertEquals(32.50d, result.amount, 0.001d);
        assertEquals("4200001234567890", result.originTransactionId);
        assertEquals("4200001234567890",
                WechatChangeLedgerRefundParser.extractOriginTransactionId(result.note));
        assertTrue(result.confidence < DecisionEngine.CONFIDENCE_AUTO_POST);
    }

    @Test
    public void parse_confirmPaymentPage_returnsNull() {
        WechatChangeLedgerRefundParser.Result result = WechatChangeLedgerRefundParser.parse(Arrays.asList(
                "微信退款",
                "确认付款",
                "¥32.50"
        ));
        assertNull(result);
    }

    @Test
    public void parse_withoutRefundToken_returnsNull() {
        WechatChangeLedgerRefundParser.Result result = WechatChangeLedgerRefundParser.parse(
                Collections.singletonList("¥32.50"));
        assertNull(result);
    }

    @Test
    public void parse_pendingOrFailedRefund_returnsNull() {
        assertNull(WechatChangeLedgerRefundParser.parse(Arrays.asList("退款详情", "退款处理中", "¥20.00")));
        assertNull(WechatChangeLedgerRefundParser.parse(Arrays.asList("退款详情", "退款失败", "¥20.00")));
        assertNull(WechatChangeLedgerRefundParser.parse(Arrays.asList("退款详情", "申请退款", "¥20.00")));
    }
}
