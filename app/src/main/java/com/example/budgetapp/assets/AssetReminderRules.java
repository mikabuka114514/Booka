package com.example.budgetapp.assets;

import com.example.budgetapp.database.AssetAccount;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 资产提醒的纯规则逻辑（不依赖 Android，可在 JVM 单测）。
 *
 * 口径约定：
 * 1. 余额提醒只检查 type=0 的资产账户，并且只与默认货币同币种的账户比较阈值，
 *    不同币种账户不直接拿金额数字比较；
 * 2. 余额低于阈值（严格小于）才提醒；
 * 3. 到期提醒复用 {@link FixedDepositSettlement#maturityDate(AssetAccount)} 的到期日口径，
 *    在到期前 N 天至到期日当天（含当天）提醒；已结息的定期不再提醒。
 */
public final class AssetReminderRules {

    public static final double DEFAULT_THRESHOLD = 500.0;
    public static final int DEFAULT_DAYS_BEFORE = 3;
    private static final double EPSILON = 0.005;

    private AssetReminderRules() {}

    /** 到期提醒条目。 */
    public static final class ExpiryAlert {
        public final AssetAccount account;
        public final LocalDate maturityDate;
        public final long daysLeft;

        public ExpiryAlert(AssetAccount account, LocalDate maturityDate, long daysLeft) {
            this.account = account;
            this.maturityDate = maturityDate;
            this.daysLeft = daysLeft;
        }
    }

    /** 规范化货币符号：空值回退为人民币，全角 ￥ 统一为 ¥。 */
    public static String normalizeCurrencySymbol(String symbol) {
        if (symbol == null) return "¥";
        String s = symbol.trim();
        if (s.isEmpty()) return "¥";
        if ("￥".equals(s)) return "¥";
        return s;
    }

    /**
     * 找出余额低于阈值的资产账户（type=0 且与默认货币同币种）。
     * 结果按余额升序、账户 id 升序排列。
     */
    public static List<AssetAccount> findLowBalanceAccounts(
            List<AssetAccount> accounts,
            double threshold,
            String defaultCurrencySymbol
    ) {
        List<AssetAccount> result = new ArrayList<>();
        if (accounts == null || threshold <= 0.0 || Double.isNaN(threshold)) return result;
        String currency = normalizeCurrencySymbol(defaultCurrencySymbol);
        for (AssetAccount account : accounts) {
            if (account == null) continue;
            if (account.type != 0) continue;
            String accountCurrency = normalizeCurrencySymbol(account.currencySymbol);
            if (!currency.equals(accountCurrency)) continue;
            if (account.amount < threshold - EPSILON) {
                result.add(account);
            }
        }
        result.sort(Comparator
                .comparingDouble((AssetAccount a) -> a.amount)
                .thenComparingInt(a -> a.id));
        return result;
    }

    /**
     * 找出在 [today, today + daysBefore] 范围内到期的定期存款（已结息的不再提醒）。
     * 结果按到期日升序、账户 id 升序排列。
     */
    public static List<ExpiryAlert> findExpiringDeposits(
            List<AssetAccount> accounts,
            LocalDate today,
            int daysBefore
    ) {
        List<ExpiryAlert> result = new ArrayList<>();
        if (accounts == null || today == null || daysBefore < 0) return result;
        LocalDate windowEnd = today.plusDays(daysBefore);
        for (AssetAccount account : accounts) {
            if (!FixedDepositSettlement.isEligible(account)) continue;
            if (FixedDepositSettlement.isAlreadySettled(account)) continue;
            LocalDate maturity = FixedDepositSettlement.maturityDate(account);
            if (maturity == null) continue;
            if (maturity.isBefore(today) || maturity.isAfter(windowEnd)) continue;
            long daysLeft = ChronoUnit.DAYS.between(today, maturity);
            result.add(new ExpiryAlert(account, maturity, daysLeft));
        }
        result.sort(Comparator
                .comparing((ExpiryAlert a) -> a.maturityDate)
                .thenComparingInt(a -> a.account.id));
        return result;
    }

    /** 到期提醒文案：今日到期 / N 天后到期。 */
    public static String expiryCountdownText(long daysLeft) {
        if (daysLeft <= 0L) return "今日到期";
        if (daysLeft == 1L) return "明天到期";
        return String.format(Locale.CHINA, "%d 天后到期", daysLeft);
    }
}