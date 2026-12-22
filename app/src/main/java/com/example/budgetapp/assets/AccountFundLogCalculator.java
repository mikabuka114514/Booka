package com.example.budgetapp.assets;

import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 账户资金明细（P2-1）：完全由 AssetAccount 当前余额 + 交易记录派生，不新增数据表。
 *
 * 口径：
 * 1. 以账户当前余额为锚点，按时间正序倒推 running balance（滚动余额）；
 * 2. 普通账单按账户类型应用与 FinanceViewModel.applyAssetBalance 相同的正负方向；
 * 3. 资产互转只生成一条 type=2 交易（assetId=转出账户，note 含 "A -> B"），
 *    转出账户显示负数，转入账户通过解析 note 对方账户名显示正数（按对方币种金额）；
 *    跨币种/优惠金额从 note 中解析，找不到明确对方账户时不臆测；
 * 4. 只统计已生效（isSettled=true）交易；未生效的周期预生成账单不计入；
 * 5. 期初余额 = 当前余额 - 全部流水净变化；账户初始金额/手动调账等没有流水的变动
 *    会自然体现在期初余额中，保证「期初余额 + 净变化 = 当前余额」。
 */
public final class AccountFundLogCalculator {
    public static final double EPSILON = 0.005;
    // 必须带非空币种符号才算「名称(币种金额)」；"招商银行(1234)" 这类卡号尾号不会被误拆。
    private static final Pattern CURRENCY_AMOUNT = Pattern.compile("^(.*)\\(([^()0-9]+?)(\\d+(?:\\.\\d+)?)\\)$");
    private static final Pattern BILL_AMOUNT = Pattern.compile("账单[:：]\\s*(\\d+(?:\\.\\d+)?)");

    private AccountFundLogCalculator() {}

    /** 转账 note 解析结果（兼容同币种、优惠账单、跨币种与末尾备注）。 */
    public static final class TransferInfo {
        public final String fromName;
        public final String toName;
        public final String toCurrencySymbol;
        public final double toAmount;
        public final boolean parsedToAmount;

        TransferInfo(String fromName, String toName, String toCurrencySymbol,
                     double toAmount, boolean parsedToAmount) {
            this.fromName = fromName;
            this.toName = toName;
            this.toCurrencySymbol = toCurrencySymbol;
            this.toAmount = toAmount;
            this.parsedToAmount = parsedToAmount;
        }
    }

    /** 一条资金流水（正数=流入，负数=流出）。 */
    public static final class Entry {
        public final Transaction transaction;
        public final long date;
        public final int transactionId;
        public final int transactionType;
        public final int direction;
        public final double delta;
        public final double balanceAfter;
        public final String title;
        public final String detail;
        public final boolean transferIn;
        public final boolean transferOut;

        Entry(Transaction transaction, double delta, double balanceAfter,
              String title, String detail, boolean transferIn, boolean transferOut) {
            this.transaction = transaction;
            this.date = transaction.date;
            this.transactionId = transaction.id;
            this.transactionType = transaction.type;
            this.direction = delta >= 0 ? 1 : -1;
            this.delta = delta;
            this.balanceAfter = balanceAfter;
            this.title = title;
            this.detail = detail;
            this.transferIn = transferIn;
            this.transferOut = transferOut;
        }
    }

    /** 某个账户的完整资金流水结果。 */
    public static final class Ledger {
        public final int accountId;
        public final double currentBalance;
        public final double openingBalance;
        public final double netChange;
        public final List<Entry> entries;

        Ledger(int accountId, double currentBalance, double openingBalance,
               double netChange, List<Entry> entries) {
            this.accountId = accountId;
            this.currentBalance = currentBalance;
            this.openingBalance = openingBalance;
            this.netChange = netChange;
            this.entries = entries;
        }
    }

    private static final class NameAmount {
        final String name;
        final String currencySymbol;
        final Double amount;

        NameAmount(String name, String currencySymbol, Double amount) {
            this.name = name;
            this.currencySymbol = currencySymbol;
            this.amount = amount;
        }
    }

    private static final class RawEntry {
        final Transaction tx;
        final double delta;
        final String title;
        final String detail;
        final boolean transferIn;
        final boolean transferOut;

        RawEntry(Transaction tx, double delta, String title, String detail,
                 boolean transferIn, boolean transferOut) {
            this.tx = tx;
            this.delta = delta;
            this.title = title;
            this.detail = detail;
            this.transferIn = transferIn;
            this.transferOut = transferOut;
        }
    }

    private static NameAmount stripCurrencyAmount(String text) {
        String trimmed = text == null ? "" : text.trim();
        Matcher m = CURRENCY_AMOUNT.matcher(trimmed);
        if (m.matches()) {
            String name = m.group(1) == null ? "" : m.group(1).trim();
            String symbol = m.group(2) == null ? "" : m.group(2).trim();
            Double amount = null;
            try {
                amount = Double.parseDouble(m.group(3));
            } catch (Exception ignored) {
            }
            if (!name.isEmpty() && amount != null) {
                return new NameAmount(name, symbol, amount);
            }
        }
        return new NameAmount(trimmed, "", null);
    }

    /**
     * 解析「转出账户 -> 转入账户」说明。
     * 支持：A -> B；A -> B (账单:100.0 优惠:10.0)；A(¥100.00) -> B($14.00) (优惠:1.0)；末尾「 | 备注: ...」。
     */
    public static TransferInfo parseTransferNote(String note, double fallbackAmount) {
        if (note == null) return null;
        String s = note;
        int remarkIdx = s.indexOf(" | 备注:");
        if (remarkIdx >= 0) s = s.substring(0, remarkIdx);
        s = s.trim();
        int arrow = s.indexOf(" -> ");
        if (arrow <= 0) return null;
        String left = s.substring(0, arrow).trim();
        String right = s.substring(arrow + 4).trim();

        Double billedAmount = null;
        if (right.endsWith(")")) {
            int p = right.lastIndexOf(" (");
            if (p > 0) {
                String seg = right.substring(p + 2, right.length() - 1);
                if (seg.contains("优惠") || seg.contains("账单")) {
                    Matcher bm = BILL_AMOUNT.matcher(seg);
                    if (bm.find()) {
                        try {
                            billedAmount = Double.parseDouble(bm.group(1));
                        } catch (Exception ignored) {
                        }
                    }
                    right = right.substring(0, p).trim();
                }
            }
        }

        NameAmount from = stripCurrencyAmount(left);
        NameAmount to = stripCurrencyAmount(right);
        if (from.name.isEmpty() || to.name.isEmpty()) return null;
        double toAmount = fallbackAmount;
        if (to.amount != null) {
            toAmount = to.amount;
        } else if (billedAmount != null) {
            toAmount = billedAmount;
        }
        return new TransferInfo(from.name, to.name, to.currencySymbol, toAmount, to.amount != null);
    }

    /** 按名称（+跨币种时的币种符号）定位转入账户 ID；找不到返回 -1。 */
    private static int resolveTransferTargetId(Transaction tx, TransferInfo info, List<AssetAccount> allAccounts) {
        if (info == null || allAccounts == null) return -1;
        List<AssetAccount> candidates = new ArrayList<>();
        for (AssetAccount a : allAccounts) {
            if (a == null || a.id == tx.assetId) continue;
            if (a.name == null || !a.name.equals(info.toName)) continue;
            candidates.add(a);
        }
        if (candidates.isEmpty()) return -1;
        if (!info.toCurrencySymbol.isEmpty()) {
            List<AssetAccount> byCurrency = new ArrayList<>();
            for (AssetAccount a : candidates) {
                String symbol = a.currencySymbol == null || a.currencySymbol.isEmpty() ? "¥" : a.currencySymbol;
                if (symbol.equals(info.toCurrencySymbol)) byCurrency.add(a);
            }
            if (!byCurrency.isEmpty()) candidates = byCurrency;
        }
        return candidates.get(0).id;
    }

    private static boolean isLegacyNoteMatched(AssetAccount account, Transaction tx) {
        if (account.name == null || account.name.isEmpty()) return false;
        if (tx.assetId == account.id) return false;
        if (tx.note == null || !tx.note.equals(account.name)) return false;
        if (account.type == 1 && tx.type == 0) return true;
        return account.type == 2 && tx.type == 1;
    }

    /** 账户作为转出方时，一笔普通交易/资产变动对余额的带符号影响。 */
    static double ownDelta(AssetAccount account, Transaction tx) {
        int t = account.type;
        if (tx.type == 0 || tx.type == 4) {
            if (t == 0 || t == 3) return -tx.amount;
            if (t == 1 || t == 2) return tx.amount;
        } else if (tx.type == 1) {
            if (t == 0 || t == 3) return tx.amount;
            if (t == 1 || t == 2) return -tx.amount;
        } else if (tx.type == 3) {
            if (t == 0) return tx.amount;
            if (t == 1 || t == 2) return -tx.amount;
        } else if (tx.type == 2) {
            // transferAsset：负债账户转出是负债增加，其余账户余额减少。
            return t == 1 ? tx.amount : -tx.amount;
        }
        return 0.0;
    }

    private static String titleFor(Transaction tx) {
        String category = tx.category == null || tx.category.trim().isEmpty() ? "未分类" : tx.category.trim();
        if (tx.subCategory != null && !tx.subCategory.trim().isEmpty()) {
            return category + " · " + tx.subCategory.trim();
        }
        return category;
    }

    private static String detailFor(Transaction tx) {
        String remark = tx.remark == null ? "" : tx.remark.trim();
        if (!remark.isEmpty()) return remark;
        String note = tx.note == null ? "" : tx.note.trim();
        return note;
    }

    /** 由账户当前余额与候选交易集合派生资金明细（按时间正序）。 */
    public static Ledger build(AssetAccount account, List<AssetAccount> allAccounts, List<Transaction> transactions) {
        if (account == null) {
            return new Ledger(0, 0.0, 0.0, 0.0, Collections.emptyList());
        }
        List<RawEntry> raws = new ArrayList<>();
        List<Transaction> safe = transactions == null ? Collections.emptyList() : transactions;
        for (Transaction tx : safe) {
            if (tx == null || !tx.isSettled) continue;
            if (tx.type == 2) {
                if (tx.assetId == account.id) {
                    TransferInfo info = parseTransferNote(tx.note, tx.amount);
                    double delta = ownDelta(account, tx);
                    if (Math.abs(delta) <= EPSILON) continue;
                    String detail = info != null
                            ? info.fromName + " → " + info.toName
                            : (tx.note == null ? "" : tx.note.trim());
                    raws.add(new RawEntry(tx, delta, "转账转出", detail, false, true));
                } else {
                    TransferInfo info = parseTransferNote(tx.note, tx.amount);
                    if (info == null) continue;
                    int targetId = resolveTransferTargetId(tx, info, allAccounts);
                    if (targetId != account.id) continue;
                    double delta = account.type == 1 ? -info.toAmount : info.toAmount;
                    if (Math.abs(delta) <= EPSILON) continue;
                    String detail = info.fromName + " → " + info.toName;
                    raws.add(new RawEntry(tx, delta, "转账转入", detail, true, false));
                }
            } else if (tx.assetId == account.id) {
                double delta = ownDelta(account, tx);
                if (Math.abs(delta) <= EPSILON) continue;
                raws.add(new RawEntry(tx, delta, titleFor(tx), detailFor(tx), false, false));
            } else if (isLegacyNoteMatched(account, tx)) {
                double delta = -tx.amount;
                if (Math.abs(delta) <= EPSILON) continue;
                String title = account.type == 1 ? "还款（备注匹配）" : "收回借出（备注匹配）";
                raws.add(new RawEntry(tx, delta, title, detailFor(tx), false, false));
            }
        }
        Collections.sort(raws, new Comparator<RawEntry>() {
            @Override
            public int compare(RawEntry a, RawEntry b) {
                int c = Long.compare(a.tx.date, b.tx.date);
                return c != 0 ? c : Integer.compare(a.tx.id, b.tx.id);
            }
        });
        double net = 0.0;
        for (RawEntry r : raws) net += r.delta;
        double current = account.amount;
        double opening = current - net;
        double running = opening;
        List<Entry> entries = new ArrayList<>(raws.size());
        for (RawEntry r : raws) {
            running += r.delta;
            entries.add(new Entry(r.tx, r.delta, running, r.title, r.detail, r.transferIn, r.transferOut));
        }
        return new Ledger(account.id, current, opening, net, entries);
    }

    /** 过滤条件：startMs/endMs <= 0 表示不限时间；type 为 null 表示不限类型（按底层交易类型 0/1/2）。 */
    public static List<Entry> filter(List<Entry> entries, long startMs, long endMs, Integer type) {
        if (entries == null || entries.isEmpty()) return Collections.emptyList();
        List<Entry> result = new ArrayList<>();
        for (Entry e : entries) {
            if (startMs > 0L && e.date < startMs) continue;
            if (endMs > 0L && e.date > endMs) continue;
            if (type != null && e.transactionType != type) continue;
            result.add(e);
        }
        return result;
    }

    public static double sumDelta(List<Entry> entries) {
        if (entries == null) return 0.0;
        double sum = 0.0;
        for (Entry e : entries) sum += e.delta;
        return sum;
    }

    /** 筛选区间期初余额 = 筛选前紧邻的滚动余额（按全部历史倒推；无筛选记录时返回当前余额）。 */
    public static double openingBalanceFor(List<Entry> filtered, double currentBalance) {
        if (filtered == null || filtered.isEmpty()) return currentBalance;
        Entry first = filtered.get(0);
        return first.balanceAfter - first.delta;
    }
}