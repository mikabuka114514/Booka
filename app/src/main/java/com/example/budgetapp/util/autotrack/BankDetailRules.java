package com.example.budgetapp.util.autotrack;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 银行 App「收支详情 / 交易详情」页面的通用账单特征识别。
 *
 * <p>农行掌上银行（com.android.bankabc）、建行手机银行（com.chinamworld.main）等银行客户端
 * 没有注册到 {@link ChannelRegistry} 时，手动截图记账会以 {@code channel == null} 进入
 * OCR 兜底解析。银行交易详情页通常没有「支付成功」类状态词，而是靠「收支详情」标题、
 * 带正负号的主金额，以及「交易时间 / 对方户名 / 对方账户 / 交易摘要 / 交易附言 / 余额」
 * 等固定字段来表明这是一笔单笔交易。</p>
 *
 * <p>本类只负责统计这些字段证据，金额与收支方向仍由 {@link AmountRules} 与
 * {@link ParsedBill.Parser} 计算；是否采信见 {@link ParsedBill#hasBillEvidence()}。</p>
 */
public final class BankDetailRules {

    /** 银行交易详情页标题（整行或行首短行命中）。 */
    private static final String[] DETAIL_TITLES = {
            "收支详情", "交易详情", "账单详情", "明细详情", "收支明细", "交易明细"
    };

    /**
     * 银行交易详情页的强字段标签：单独出现即高度指向「某笔交易的详情/通知」。
     * 用 {@link ChannelRule#lineHasLabel(String, String)} 匹配行首标签，
     * 兼容「交易时间 2026-12-08 17:14:01」「交易时间: 2026/12/22 17:24:22」等排版。
     */
    private static final String[] BANK_CORE_LABELS = {
            "交易时间", "交易金额", "交易账户", "交易摘要", "交易附言", "交易对象",
            "交易对方", "对方户名", "对方账户", "对方账号", "对方名称",
            "付款银行", "收款银行", "付款账户", "收款账户", "记账日", "记账日期"
    };

    /** 辅助字段标签：常见于银行详情页，但单独出现也可能在普通余额/钱包页出现，只作数量补充。 */
    private static final String[] BANK_SUPPORT_LABELS = {
            "交易类型", "银行交易类型", "交易状态", "交易币种", "交易网点", "交易地点", "交易渠道",
            "交易卡号", "可用余额", "账户余额", "本次余额", "余额", "手续费"
    };

    private BankDetailRules() {
    }

    /** 页面命中银行交易详情特征的统计结果。 */
    public static final class Evidence {
        /** 是否命中「收支详情 / 交易详情」等详情页标题。 */
        public boolean title = false;
        /** 命中的强字段标签去重数量。 */
        public int coreCount = 0;
        /** 命中的辅助字段标签去重数量。 */
        public int supportCount = 0;
        /** 首个命中的字段标签（强字段优先），用于日志排查。 */
        public String firstLabel = "";

        public int totalCount() {
            return coreCount + supportCount;
        }
    }

    /** 扫描清洗后的行列表，统计银行交易详情页字段证据。 */
    public static Evidence detect(List<String> lines) {
        Evidence evidence = new Evidence();
        if (lines == null || lines.isEmpty()) return evidence;

        Set<String> coreHits = new LinkedHashSet<>();
        Set<String> supportHits = new LinkedHashSet<>();
        for (String raw : lines) {
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (!evidence.title && isDetailTitle(line)) {
                evidence.title = true;
            }
            for (String label : BANK_CORE_LABELS) {
                if (ChannelRule.lineHasLabel(line, label)) {
                    coreHits.add(label);
                    break;
                }
            }
            for (String label : BANK_SUPPORT_LABELS) {
                if (ChannelRule.lineHasLabel(line, label)) {
                    supportHits.add(label);
                    break;
                }
            }
        }
        evidence.coreCount = coreHits.size();
        evidence.supportCount = supportHits.size();
        if (!coreHits.isEmpty()) {
            evidence.firstLabel = coreHits.iterator().next();
        } else if (!supportHits.isEmpty()) {
            evidence.firstLabel = supportHits.iterator().next();
        }
        return evidence;
    }

    /**
     * 是否足以证明当前页面是银行单笔交易详情/动账通知。
     *
     * <ul>
     *   <li>有详情页标题（收支详情 / 交易详情等）：至少 1 个强字段 + 1 个任意字段；</li>
     *   <li>无标题（如建行「详情」/ 动账提醒）：至少 2 个强字段 + 至少 3 个字段总计。</li>
     * </ul>
     *
     * <p>普通页面最多零散出现一个「余额」或「交易时间」，达不到以上门槛。</p>
     */
    public static boolean isBankDetailEvidence(Evidence evidence) {
        if (evidence == null) return false;
        int total = evidence.totalCount();
        if (evidence.title) {
            return evidence.coreCount >= 1 && total >= 2;
        }
        return evidence.coreCount >= 2 && total >= 3;
    }

    /**
     * 页面是否具备「值得进入截屏 OCR 兜底」的银行账单线索（不要求金额/方向已齐全）。
     *
     * <p>用于未注册渠道的通用路径：节点文本里已经出现「收支详情」标题或交易字段，
     * 但可能因节点缺字段/金额解析失败，需要 OCR 补全；普通页面零散出现一个「余额」不会触发。</p>
     */
    public static boolean hasOcrFallbackHint(Evidence evidence) {
        if (evidence == null) return false;
        return evidence.title || evidence.coreCount >= 1 || evidence.totalCount() >= 2;
    }

    /**
     * 从「交易类型 / 收支类型 / 借贷标志」类字段行推断收支方向（无带符号金额时的兜底）。
     *
     * @return 0 支出，1 收入，-1 未命中
     */
    public static int directionFromTypeFields(List<String> lines) {
        if (lines == null || lines.isEmpty()) return -1;
        final String[] labels = {
                "交易类型", "收支类型", "交易方向", "收支方向", "资金方向", "借贷标志", "借贷方向"
        };
        for (String raw : lines) {
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty()) continue;
            for (String label : labels) {
                if (!ChannelRule.lineHasLabel(line, label)) continue;
                String value = line.startsWith(label) ? line.substring(label.length()) : "";
                value = value.replaceAll("^[\\s:：]+", "").trim();
                if (value.isEmpty()) continue;
                boolean income = value.contains("收入") || value.contains("转入")
                        || value.contains("入账") || value.contains("收款");
                boolean expense = value.contains("支出") || value.contains("转出")
                        || value.contains("出账") || value.contains("付款") || value.contains("消费");
                if (income && !expense) return 1;
                if (expense && !income) return 0;
            }
        }
        return -1;
    }

    private static boolean isDetailTitle(String line) {
        for (String title : DETAIL_TITLES) {
            if (line.equals(title)) return true;
            if (line.startsWith(title) && line.length() <= title.length() + 4) return true;
        }
        return false;
    }
}