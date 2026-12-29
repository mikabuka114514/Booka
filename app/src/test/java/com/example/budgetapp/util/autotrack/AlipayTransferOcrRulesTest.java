package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AlipayTransferOcrRulesTest {

    @Test
    public void expenseSignAppliedWhenTypeUnknown() {
        ParsedBill bill = new ParsedBill();
        bill.type = -1;
        assertTrue(AlipayTransferOcrRules.needsDirectionSign("转账给张三 100.00"));
        assertTrue(AlipayTransferOcrRules.applyDirectionSign(bill, "扣款成功 100.00 转账给张三"));
        assertEquals(0, bill.type);
    }

    @Test
    public void incomeSignAppliedWhenTypeUnknown() {
        ParsedBill bill = new ParsedBill();
        bill.type = -1;
        assertTrue(AlipayTransferOcrRules.applyDirectionSign(bill, "提现成功 200.00 转入余额宝"));
        assertEquals(1, bill.type);
    }

    @Test
    public void existingTypeIsNeverOverridden() {
        ParsedBill bill = new ParsedBill();
        bill.type = 1;
        assertFalse(AlipayTransferOcrRules.applyDirectionSign(bill, "扣款成功 100.00"));
        assertEquals(1, bill.type);
    }

    @Test
    public void ambiguousOrEmptyTextKeepsUnknown() {
        ParsedBill bill = new ParsedBill();
        bill.type = -1;
        assertFalse(AlipayTransferOcrRules.applyDirectionSign(bill, "支出 收入 100.00"));
        assertFalse(AlipayTransferOcrRules.applyDirectionSign(bill, "转账 100.00"));
        assertEquals(-1, bill.type);
        assertFalse(AlipayTransferOcrRules.applyDirectionSign(bill, ""));
        assertFalse(AlipayTransferOcrRules.needsDirectionSign("付款成功 100.00"));
    }
}
