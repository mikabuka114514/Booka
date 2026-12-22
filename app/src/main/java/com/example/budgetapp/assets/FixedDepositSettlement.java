package com.example.budgetapp.assets;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * 定期存款到期结息的纯规则逻辑（不依赖 Android，可在 JVM 单测）。
 *
 * 口径约定：
 * 1. 到期日 = depositDate 所在自然日 + durationMonths，到期日当天起可结息；
 * 2. 结息金额 = expectedReturn - amount（账户当前金额视为在存本金）；
 * 3. 利息是已实现的真实收益：excludeFromBudget=true（不占消费预算），
 *    excludeFromStats=false（计入收支统计，与活期理财每日计息保持一致）；
 * 4. 理财账户（type=3）的余额不经过 FinanceViewModel.applyAssetBalance，
 *    因此结息事务直接把账户 amount 更新为 expectedReturn，并以「账户 + 到期说明」显式查重。
 */
public final class FixedDepositSettlement {
    public static final double EPSILON = 0.005;
    public static final String INTEREST_CATEGORY = "投资";
    public static final String INTEREST_SUBCATEGORY = "理财收益";
    public static final String NOTE_PREFIX = "定期存款到期结息 · ";
    public static final String NOTE_MATURITY_SEGMENT = " · 到期 ";
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA);

    private FixedDepositSettlement() {}

    public enum Status {
        /** 本次成功结息。 */
        SETTLED,
        /** 已结息过或没有可结利息，未重复入账。 */
        ALREADY_SETTLED,
        /** 尚未到到期日。 */
        NOT_DUE,
        /** 不是已填写存入时间与存期的定期存款。 */
        NOT_ELIGIBLE,
        /** 账户不存在。 */
        NOT_FOUND
    }

    /** 结息结果，供 UI 提示与日志使用。 */
    public static final class Outcome {
        public final Status status;
        public final String message;
        public final double interest;
        public final int transactionId;

        private Outcome(Status status, String message, double interest, int transactionId) {
            this.status = status;
            this.message = message;
            this.interest = interest;
            this.transactionId = transactionId;
        }

        public boolean isSuccess() {
            return status == Status.SETTLED;
        }

        public static Outcome settled(double interest, int transactionId, String message) {
            return new Outcome(Status.SETTLED, message, interest, transactionId);
        }

        public static Outcome alreadySettled(String message) {
            return new Outcome(Status.ALREADY_SETTLED, message, 0.0, 0);
        }

        public static Outcome notDue(String message) {
            return new Outcome(Status.NOT_DUE, message, 0.0, 0);
        }

        public static Outcome notEligible(String message) {
            return new Outcome(Status.NOT_ELIGIBLE, message, 0.0, 0);
        }

        public static Outcome notFound(String message) {
            return new Outcome(Status.NOT_FOUND, message, 0.0, 0);
        }
    }

    /** 到期日；未填写存入时间或存期非法时返回 null。 */
    public static LocalDate maturityDate(AssetAccount account) {
        if (account == null || account.depositDate <= 0L || account.durationMonths <= 0) return null;
        return Instant.ofEpochMilli(account.depositDate)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .plusMonths(account.durationMonths);
    }

    /** 是否具备定期结息资格（理财账户 + 定期 + 存入时间 + 存期）。 */
    public static boolean isEligible(AssetAccount account) {
        return account != null
                && account.type == 3
                && account.isFixedTerm
                && maturityDate(account) != null;
    }

    /** 到期日当天及之后视为可结息。 */
    public static boolean isDue(AssetAccount account, LocalDate today) {
        LocalDate maturity = maturityDate(account);
        return maturity != null && today != null && !maturity.isAfter(today);
    }

    /** 预计利息 = 预计最终资产 - 当前在存本金，不为负。 */
    public static double interestOf(AssetAccount account) {
        if (account == null) return 0.0;
        return Math.max(0.0, account.expectedReturn - account.amount);
    }

    /** 账户当前金额是否已达到预计到期金额（视为已结息）。 */
    public static boolean isAlreadySettled(AssetAccount account) {
        return account != null
                && account.expectedReturn > EPSILON
                && account.amount >= account.expectedReturn - EPSILON;
    }

    /** 结息后的账户余额（预计到期金额；若当前已更高则保持不变）。 */
    public static double settledBalance(AssetAccount account) {
        if (account == null) return 0.0;
        return Math.max(account.amount, account.expectedReturn);
    }

    /** 幂等标识说明：同一账户、同一到期日对应同一条说明；续存/改期后到期日变化，可再次结息。 */
    public static String settlementNote(AssetAccount account) {
        LocalDate maturity = maturityDate(account);
        if (maturity == null) throw new IllegalArgumentException("fixed deposit maturity date unavailable");
        String name = account.name == null || account.name.trim().isEmpty() ? "未命名定期" : account.name.trim();
        return NOTE_PREFIX + name + NOTE_MATURITY_SEGMENT + maturity.format(DAY_FORMAT);
    }

    /**
     * 构造到期结息利息收入账单。调用前需确认已到期且 interestOf(account) > EPSILON。
     */
    public static Transaction buildInterestTransaction(AssetAccount account, long timestamp, long ledgerId) {
        if (account == null) throw new IllegalArgumentException("account is null");
        double interest = interestOf(account);
        if (interest <= EPSILON) throw new IllegalArgumentException("interest must be positive");
        String note = settlementNote(account);
        Transaction tx = new Transaction(timestamp, 1, INTEREST_CATEGORY, interest, note, "");
        tx.subCategory = INTEREST_SUBCATEGORY;
        tx.assetId = account.id;
        tx.currencySymbol = account.currencySymbol == null || account.currencySymbol.isEmpty()
                ? "¥" : account.currencySymbol;
        tx.targetObject = "";
        tx.photoPath = "";
        tx.isSettled = true;
        tx.ledgerId = ledgerId > 0L ? ledgerId : 1L;
        tx.reimburseStatus = Transaction.REIMBURSE_NONE;
        tx.reimbursedAmount = 0.0;
        // 利息是已实现收益：不占消费预算，但计入收支统计（与每日理财计息口径一致）。
        tx.excludeFromBudget = true;
        tx.excludeFromStats = false;
        return tx;
    }
}