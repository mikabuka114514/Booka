package com.example.budgetapp.assets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AccountFundLogCalculatorTest {
    private AssetAccount account(int id, String name, int type, double amount) {
        AssetAccount a = new AssetAccount(name, amount, type);
        a.id = id;
        a.currencySymbol = "¥";
        return a;
    }

    private Transaction tx(int id, long date, int type, String category, double amount, int assetId, String note) {
        Transaction t = new Transaction(date, type, category, amount, note, "");
        t.id = id;
        t.assetId = assetId;
        t.isSettled = true;
        return t;
    }

    @Test public void derivesRunningBalanceAndOpeningFromCurrentBalance() {
        AssetAccount asset = account(1, "银行卡", 0, 850.0);
        Transaction expense = tx(1, 1000L, 0, "餐饮", 100.0, 1, "午饭");
        Transaction income = tx(2, 2000L, 1, "工资", 50.0, 1, "补发");
        AccountFundLogCalculator.Ledger ledger = AccountFundLogCalculator.build(
                asset, Collections.singletonList(asset), Arrays.asList(income, expense));

        assertEquals(2, ledger.entries.size());
        // 按时间正序
        assertEquals(1, ledger.entries.get(0).transactionId);
        assertEquals(-100.0, ledger.entries.get(0).delta, 0.0001);
        assertEquals(800.0, ledger.entries.get(0).balanceAfter, 0.0001);
        assertEquals(50.0, ledger.entries.get(1).delta, 0.0001);
        assertEquals(850.0, ledger.entries.get(1).balanceAfter, 0.0001);
        assertEquals(-50.0, ledger.netChange, 0.0001);
        assertEquals(900.0, ledger.openingBalance, 0.0001);
        assertEquals(asset.amount, ledger.openingBalance + ledger.netChange, 0.0001);
    }

    @Test public void liabilityAccountDirectionMatchesApplyAssetBalance() {
        AssetAccount card = account(1, "信用卡", 1, 300.0);
        Transaction spend = tx(1, 1000L, 0, "购物", 100.0, 1, "");
        Transaction repay = tx(2, 2000L, 1, "还款", 50.0, 1, "");
        AccountFundLogCalculator.Ledger ledger = AccountFundLogCalculator.build(
                card, Collections.singletonList(card), Arrays.asList(spend, repay));
        assertEquals(100.0, ledger.entries.get(0).delta, 0.0001);
        assertEquals(-50.0, ledger.entries.get(1).delta, 0.0001);
        assertEquals(300.0, ledger.entries.get(1).balanceAfter, 0.0001);
        assertEquals(250.0, ledger.openingBalance, 0.0001);
        assertEquals(300.0, ledger.openingBalance + ledger.netChange, 0.0001);
    }

    @Test public void transferShowsOutflowOnSourceAndInflowOnDestinationWithBilledAmount() {
        AssetAccount bank = account(1, "招商银行(1234)", 0, 900.0);
        AssetAccount wallet = account(2, "微信零钱", 0, 100.0);
        List<AssetAccount> accounts = Arrays.asList(bank, wallet);
        Transaction transfer = tx(10, 1000L, 2, "资产互转", 90.0, 1,
                "招商银行(1234) -> 微信零钱 (账单:100.0 优惠:10.0) | 备注: 充值");

        AccountFundLogCalculator.Ledger fromLedger = AccountFundLogCalculator.build(
                bank, accounts, Collections.singletonList(transfer));
        assertEquals(1, fromLedger.entries.size());
        assertTrue(fromLedger.entries.get(0).transferOut);
        assertEquals(-90.0, fromLedger.entries.get(0).delta, 0.0001);
        assertEquals("转账转出", fromLedger.entries.get(0).title);
        assertEquals("招商银行(1234) → 微信零钱", fromLedger.entries.get(0).detail);
        assertEquals(900.0, fromLedger.entries.get(0).balanceAfter, 0.0001);

        AccountFundLogCalculator.Ledger toLedger = AccountFundLogCalculator.build(
                wallet, accounts, Collections.singletonList(transfer));
        assertEquals(1, toLedger.entries.size());
        assertTrue(toLedger.entries.get(0).transferIn);
        // 优惠账单 100 全额入账，而不是转出实际扣款 90
        assertEquals(100.0, toLedger.entries.get(0).delta, 0.0001);
        assertEquals("转账转入", toLedger.entries.get(0).title);
        assertEquals(100.0, toLedger.entries.get(0).balanceAfter, 0.0001);
    }

    @Test public void unmatchedAccountDoesNotReceiveTransfer() {
        AssetAccount bank = account(1, "招商银行(1234)", 0, 900.0);
        AssetAccount other = account(3, "招商银行", 0, 500.0);
        List<AssetAccount> accounts = Arrays.asList(bank, other);
        Transaction transfer = tx(10, 1000L, 2, "资产互转", 90.0, 1,
                "招商银行(1234) -> 微信零钱"); // 对方账户不存在
        AccountFundLogCalculator.Ledger ledger = AccountFundLogCalculator.build(
                other, accounts, Collections.singletonList(transfer));
        assertTrue(ledger.entries.isEmpty());
        assertEquals(500.0, ledger.openingBalance, 0.0001);
    }

    @Test public void crossCurrencyTransferUsesDestinationAmount() {
        AssetAccount cny = account(1, "人民币卡", 0, 900.0);
        cny.currencySymbol = "¥";
        AssetAccount usd = account(2, "美元账户", 0, 114.0);
        usd.currencySymbol = "$";
        List<AssetAccount> accounts = Arrays.asList(cny, usd);
        Transaction transfer = tx(11, 1000L, 2, "资产互转", 100.0, 1,
                "人民币卡(¥100.00) -> 美元账户($14.00) | 备注: 换汇");
        assertEquals(-100.0, AccountFundLogCalculator.build(cny, accounts, Collections.singletonList(transfer))
                .entries.get(0).delta, 0.0001);
        AccountFundLogCalculator.Entry inbound = AccountFundLogCalculator.build(usd, accounts,
                Collections.singletonList(transfer)).entries.get(0);
        assertTrue(inbound.transferIn);
        assertEquals(14.0, inbound.delta, 0.0001);
        assertEquals(114.0, inbound.balanceAfter, 0.0001);
    }

    @Test public void transferIntoLiabilityReducesDebt() {
        AssetAccount wallet = account(1, "零钱", 0, 900.0);
        AssetAccount card = account(2, "信用卡", 1, 400.0);
        List<AssetAccount> accounts = Arrays.asList(wallet, card);
        Transaction transfer = tx(12, 1000L, 2, "资产互转", 200.0, 1, "零钱 -> 信用卡");
        AccountFundLogCalculator.Entry inbound = AccountFundLogCalculator.build(card, accounts,
                Collections.singletonList(transfer)).entries.get(0);
        assertEquals(-200.0, inbound.delta, 0.0001);
        assertEquals(400.0, inbound.balanceAfter, 0.0001);
    }

    @Test public void skipsUnsettledAndUnrelatedTransactions() {
        AssetAccount asset = account(1, "银行卡", 0, 100.0);
        Transaction pending = tx(1, 1000L, 0, "餐饮", 30.0, 1, "");
        pending.isSettled = false;
        Transaction other = tx(2, 2000L, 0, "餐饮", 20.0, 9, "");
        AccountFundLogCalculator.Ledger ledger = AccountFundLogCalculator.build(
                asset, Collections.singletonList(asset), Arrays.asList(pending, other));
        assertTrue(ledger.entries.isEmpty());
        assertEquals(100.0, ledger.openingBalance, 0.0001);
    }

    @Test public void parsesTransferNoteVariants() {
        AccountFundLogCalculator.TransferInfo plain = AccountFundLogCalculator.parseTransferNote("A -> B", 12.0);
        assertNotNull(plain);
        assertEquals("A", plain.fromName);
        assertEquals("B", plain.toName);
        assertEquals(12.0, plain.toAmount, 0.0001);
        assertFalse(plain.parsedToAmount);

        AccountFundLogCalculator.TransferInfo cardTail = AccountFundLogCalculator.parseTransferNote(
                "招商银行(1234) -> 微信零钱 (账单:100.0 优惠:10.0) | 备注: x", 90.0);
        assertNotNull(cardTail);
        assertEquals("招商银行(1234)", cardTail.fromName);
        assertEquals("微信零钱", cardTail.toName);
        assertEquals(100.0, cardTail.toAmount, 0.0001);

        AccountFundLogCalculator.TransferInfo cross = AccountFundLogCalculator.parseTransferNote(
                "人民币卡(¥100.00) -> 美元账户($14.00) (优惠:1.0) | 备注: y", 100.0);
        assertNotNull(cross);
        assertEquals("人民币卡", cross.fromName);
        assertEquals("美元账户", cross.toName);
        assertEquals("$", cross.toCurrencySymbol);
        assertEquals(14.0, cross.toAmount, 0.0001);
        assertTrue(cross.parsedToAmount);
    }

    @Test public void legacyNoteMatchedLiabilityRepaymentIsIncluded() {
        AssetAccount card = account(1, "花呗", 1, 800.0);
        AssetAccount bank = account(2, "银行卡", 0, 500.0);
        Transaction repay = new Transaction(1000L, 0, "还款", 200.0, "花呗", "");
        repay.id = 5;
        repay.assetId = 2; // 账单记在银行卡上，旧逻辑按 note 额外扣减花呗负债
        repay.isSettled = true;
        AccountFundLogCalculator.Ledger ledger = AccountFundLogCalculator.build(
                card, Arrays.asList(card, bank), Collections.singletonList(repay));
        assertEquals(1, ledger.entries.size());
        assertEquals(-200.0, ledger.entries.get(0).delta, 0.0001);
        assertEquals("还款（备注匹配）", ledger.entries.get(0).title);
        assertEquals(1000.0, ledger.openingBalance, 0.0001);
    }

    @Test public void filtersByRangeAndTransactionType() {
        AssetAccount asset = account(1, "银行卡", 0, 100.0);
        Transaction expense = tx(1, 1000L, 0, "餐饮", 30.0, 1, "");
        Transaction income = tx(2, 2000L, 1, "工资", 50.0, 1, "");
        Transaction transferOut = tx(3, 3000L, 2, "资产互转", 20.0, 1, "银行卡 -> 零钱");
        AccountFundLogCalculator.Ledger ledger = AccountFundLogCalculator.build(
                asset, Collections.singletonList(asset), Arrays.asList(expense, income, transferOut));

        List<AccountFundLogCalculator.Entry> recent = AccountFundLogCalculator.filter(ledger.entries, 1500L, 0L, null);
        assertEquals(2, recent.size());
        assertEquals(30.0, AccountFundLogCalculator.sumDelta(recent), 0.0001);

        List<AccountFundLogCalculator.Entry> onlyExpense = AccountFundLogCalculator.filter(ledger.entries, 0L, 0L, 0);
        assertEquals(1, onlyExpense.size());
        assertEquals(-30.0, AccountFundLogCalculator.sumDelta(onlyExpense), 0.0001);
        assertEquals(100.0, AccountFundLogCalculator.openingBalanceFor(onlyExpense, ledger.currentBalance), 0.0001);

        List<AccountFundLogCalculator.Entry> onlyTransfer = AccountFundLogCalculator.filter(ledger.entries, 0L, 0L, 2);
        assertEquals(1, onlyTransfer.size());
        assertEquals(-20.0, AccountFundLogCalculator.sumDelta(onlyTransfer), 0.0001);
        assertEquals(120.0, AccountFundLogCalculator.openingBalanceFor(onlyTransfer, ledger.currentBalance), 0.0001);

        assertTrue(AccountFundLogCalculator.filter(new ArrayList<>(), 0L, 0L, null).isEmpty());
    }
}