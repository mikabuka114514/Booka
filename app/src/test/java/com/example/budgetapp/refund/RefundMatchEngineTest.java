package com.example.budgetapp.refund;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** 退款原单候选匹配的纯逻辑用例。 */
public class RefundMatchEngineTest {

    private static final long DAY = 24L * 60L * 60L * 1000L;
    private static final long NOW = 1798292820000L;

    private static Transaction expense(long date, double amount, String note, String remark) {
        Transaction tx = new Transaction(date, 0, "餐饮", amount, note, remark);
        tx.isSettled = true;
        return tx;
    }

    @Test
    public void sameAmountAndMerchantIsTopCandidate() {
        List<Transaction> expenses = new ArrayList<>();
        Transaction sameMerchant = expense(NOW - 3 * DAY, 88.0, "麦当劳", "");
        expenses.add(sameMerchant);
        expenses.add(expense(NOW - 10 * DAY, 88.0, "肯德基", ""));

        List<RefundMatchEngine.Candidate> candidates =
                RefundMatchEngine.findCandidates(88.0, "麦当劳退款", "", NOW, expenses);

        assertEquals(2, candidates.size());
        assertEquals(sameMerchant, candidates.get(0).expense);
        assertTrue(candidates.get(0).reason.contains("金额一致"));
        assertTrue(candidates.get(0).reason.contains("商户相同"));
        assertTrue(candidates.get(0).score > candidates.get(1).score);
    }

    @Test
    public void amountOutsideToleranceIsIgnored() {
        List<Transaction> expenses = new ArrayList<>();
        expenses.add(expense(NOW - 2 * DAY, 200.0, "星巴克", ""));

        List<RefundMatchEngine.Candidate> candidates =
                RefundMatchEngine.findCandidates(50.0, "星巴克退款", "", NOW, expenses);

        assertTrue(candidates.isEmpty());
    }

    @Test
    public void onlySettledExpenseIsConsidered() {
        List<Transaction> expenses = new ArrayList<>();
        Transaction income = new Transaction(NOW - DAY, 1, "退款", 66.0, "京东", "");
        income.isSettled = true;
        expenses.add(income);

        Transaction unsettled = expense(NOW - DAY, 66.0, "京东", "");
        unsettled.isSettled = false;
        expenses.add(unsettled);

        assertTrue(RefundMatchEngine.findCandidates(66.0, "京东退款", "", NOW, expenses).isEmpty());
    }

    @Test
    public void olderThanWindowIsIgnored() {
        List<Transaction> expenses = new ArrayList<>();
        expenses.add(expense(NOW - 91 * DAY, 30.0, "美团", ""));
        assertTrue(RefundMatchEngine.findCandidates(30.0, "美团退款", "", NOW, expenses).isEmpty());

        List<Transaction> inside = new ArrayList<>();
        inside.add(expense(NOW - 89 * DAY, 30.0, "美团", ""));
        assertEquals(1, RefundMatchEngine.findCandidates(30.0, "美团退款", "", NOW, inside).size());
    }

    @Test
    public void fullyReimbursedExpenseIsIgnored() {
        List<Transaction> expenses = new ArrayList<>();
        Transaction done = expense(NOW - DAY, 45.0, "滴滴", "");
        done.reimbursedAmount = 45.0;
        done.reimburseStatus = Transaction.REIMBURSE_DONE;
        expenses.add(done);

        assertTrue(RefundMatchEngine.findCandidates(45.0, "滴滴退款", "", NOW, expenses).isEmpty());
    }

    @Test
    public void partialRefundStillMatchesRemainingExpense() {
        List<Transaction> expenses = new ArrayList<>();
        Transaction partial = expense(NOW - 5 * DAY, 120.0, "天猫", "");
        partial.reimbursedAmount = 20.0;
        expenses.add(partial);

        List<RefundMatchEngine.Candidate> candidates =
                RefundMatchEngine.findCandidates(100.0, "天猫退款", "", NOW, expenses);

        assertEquals(1, candidates.size());
        assertEquals(100.0, candidates.get(0).expense.getRemainingReimbursableAmount(), 0.0001);
    }

    @Test
    public void candidatesAreCapped() {
        List<Transaction> expenses = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            expenses.add(expense(NOW - (i + 1) * DAY, 20.0, "图书", ""));
        }

        List<RefundMatchEngine.Candidate> candidates =
                RefundMatchEngine.findCandidates(20.0, "图书退款", "", NOW, expenses);

        assertEquals(RefundMatchEngine.MAX_CANDIDATES, candidates.size());
    }

    @Test
    public void normalizationAndSimilarityBehave() {
        assertEquals("麦当劳退款", RefundMatchEngine.normalize("麦当劳 退款！"));
        assertEquals(1.0, RefundMatchEngine.textSimilarity(
                RefundMatchEngine.normalize("麦当劳退款"),
                RefundMatchEngine.normalize("麦当劳")), 0.0001);
        assertEquals(0.0, RefundMatchEngine.textSimilarity("", "麦当劳"), 0.0001);
    }
}
