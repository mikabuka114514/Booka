package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 单个支付渠道的识别规则模型。
 *
 * <p>字段来源均为四个 APK 反编译报告中标「已确认」的原文，逐字抄录，不做改写。
 * 对应报告位置见各字段注释中的「出处」标注。</p>
 *
 * <p>规则来源汇总：</p>
 * <ul>
 *   <li>附件1 iCost：{@code apk_analysis/work/base1_report.md}</li>
 *   <li>附件2 小星记账：{@code apk_analysis/work/base2_report.md}</li>
 *   <li>附件3 Sprouts：{@code apk_analysis/work/base3_report.md}</li>
 *   <li>附件4 一木记账：{@code apk_analysis/work/base4_report.md}</li>
 * </ul>
 */
public final class ChannelRule {

    /** 渠道唯一标识，用于日志与调试。 */
    public final String id;
    /** 展示名称，同时作为自动记账的商户名默认值（出处：附件4 各 action 类 t()/u() 返回值）。 */
    public final String displayName;
    /** 渠道对应的记账分类默认值，可为 null 表示交由决策层推断。 */
    public final String defaultCategory;
    /** 命中该渠道即视为收入（收款/退款到账）的状态词，可为空。 */
    public final Set<String> incomeStates;
    /** 命中该渠道即视为支出的状态词，可为空。 */
    public final Set<String> expenseStates;
    /** 命中该渠道即视为「不计收支资金流转」（还款/转出/提现/转账成功等）的状态词，可为空。 */
    public final Set<String> flowStates;
    /** 页面/字段标签，用于「标签→值」配对提取。 */
    public final Set<String> fieldLabels;
    /** 页面门控 Activity 类名（精确匹配），出处：各渠道 s()/u()/t() 方法原串。 */
    public final Set<String> activities;
    /** 渠道账户名，用于账户映射（如 零钱/零钱通/余额宝）。 */
    public final Set<String> accountWords;
    /** 非账单页噪音词：命中即视为任务/金币/活动页，即使出现状态词或标签也不记账。 */
    public final Set<String> noiseKeywords;

    private ChannelRule(Builder b) {
        this.id = b.id;
        this.displayName = b.displayName;
        this.defaultCategory = b.defaultCategory;
        this.incomeStates = Collections.unmodifiableSet(b.incomeStates);
        this.expenseStates = Collections.unmodifiableSet(b.expenseStates);
        this.flowStates = Collections.unmodifiableSet(b.flowStates);
        this.fieldLabels = Collections.unmodifiableSet(b.fieldLabels);
        this.activities = Collections.unmodifiableSet(b.activities);
        this.accountWords = Collections.unmodifiableSet(b.accountWords);
        this.noiseKeywords = Collections.unmodifiableSet(b.noiseKeywords);
    }

    /**
     * 判断给定页面类名是否命中该渠道的门控列表。
     * 采用「类名包含」而非完全相等，因为部分 App 会带包名前缀变化。
     */
    public boolean matchesActivity(String className) {
        if (className == null || className.isEmpty() || activities.isEmpty()) return false;
        for (String a : activities) {
            if (a == null || a.isEmpty()) continue;
            if (className.equals(a) || className.contains(a)) return true;
        }
        return false;
    }

    /** 判断文本是否命中任一收入状态词。 */
    public boolean isIncomeState(String text) {
        return containsAny(incomeStates, text);
    }

    /** 判断文本是否命中任一支出状态词。 */
    public boolean isExpenseState(String text) {
        return containsAny(expenseStates, text);
    }

    /** 判断文本是否命中任一资金流转状态词（不计收支）。 */
    public boolean isFlowState(String text) {
        return containsAny(flowStates, text);
    }

    /** 文本是否命中渠道配置的非账单页噪音词（如极速版的金币任务文案）。 */
    public boolean hasNoiseKeyword(String text) {
        return containsAny(noiseKeywords, text);
    }

    /**
     * 文本是否具备「账单/支付页面」特征。
     *
     * <p>收紧后的判定（用于拦截视频流、直播、聊天页等非账单页面进入 OCR 兜底）：</p>
     * <ul>
     *   <li>状态词必须出现在「像状态行」的行里（整行状态词，或状态词后只跟金额/标点），
     *       不能是评论/聊天句子里顺带出现的字样；</li>
     *   <li>或同时出现至少两个「强字段标签」（时间/金额/账户/支付方式/商户/单号/详情等），
     *       单个「支付方式」「过期时间」之类的词不足以认定为账单页。</li>
     * </ul>
     */
    public boolean hasBillSignal(String text) {
        if (text == null || text.isEmpty()) return false;
        if (hasNoiseKeyword(text)) return false;
        List<String> lines = new ArrayList<>();
        for (String part : text.split("\\r?\\n")) {
            if (part != null && !part.trim().isEmpty()) lines.add(part.trim());
        }
        for (String line : lines) {
            if (!matchStateWordInLine(this, line).isEmpty()) return true;
        }
        return findStrongFieldLabels(this, lines).size() >= 2;
    }

    // ==================== 行级账单特征判定（收紧误识别） ====================

    /**
     * 字段标签/按钮文案类「伪状态词」：即使渠道规则表误收录也不得参与方向判定，
     * 避免「付款方式」「立即支付」「完成」等页面字段/按钮把方向锁死。
     */
    private static final Set<String> NON_STATE_WORDS = new LinkedHashSet<>(java.util.Arrays.asList(
            "当前状态", "付款方式", "支付方式", "收入金额", "本次还款金额",
            "立即还", "分期还", "完成", "立即支付", "确认订单", "提交订单",
            "免密支付", "银行告知已到账", "已退款(￥"));

    /**
     * 字段标签中「强证据」类：时间 / 金额 / 账户 / 支付方式 / 状态 / 单号 / 商户 / 详情等。
     * 对渠道 fieldLabels 做语义筛选，避免给每个渠道手工维护一份重复清单。
     */
    public static boolean isStrongFieldLabel(String rawLabel) {
        if (rawLabel == null) return false;
        String label = rawLabel.trim();
        if (label.isEmpty()) return false;
        if (label.endsWith("：") || label.endsWith(":")) {
            label = label.substring(0, label.length() - 1).trim();
        }
        if (label.length() < 2) return false;
        if (label.contains("过期") || label.contains("有效") || label.contains("活动")
                || label.contains("使用时间") || label.equals("时间") || label.equals("分类")
                || label.equals("标签") || label.equals("优惠") || label.equals("优惠信息")
                || label.equals("优惠金额") || label.equals("已优惠")
                || label.equals("商品名称") || label.equals("商品说明") || label.equals("商品图片")
                || label.equals("交易类型") || label.equals("支付场景")
                || label.equals("付款备注") || label.equals("收款方备注")
                || label.equals("转账备注") || label.equals("付款方留言")) {
            return false;
        }
        if (label.contains("时间")) return true;
        if (label.contains("金额") || label.contains("实付") || label.contains("实收")
                || label.contains("合计") || label.contains("总计") || label.contains("应付")) {
            return true;
        }
        if (label.contains("方式") && (label.contains("支付") || label.contains("付款")
                || label.contains("收款") || label.contains("退款") || label.contains("交易")
                || label.contains("充值") || label.contains("到账") || label.contains("入账"))) {
            return true;
        }
        if (label.contains("账户") || label.contains("银行卡") || label.contains("付款卡")
                || label.contains("收款卡") || label.contains("卡号") || label.contains("尾号")
                || label.equals("提现银行") || label.equals("到账银行")) {
            return true;
        }
        if (label.contains("状态") || label.contains("单号")) return true;
        if (label.contains("商户") || label.contains("收款方") || label.contains("付款商家")
                || label.contains("交易对方")) {
            return true;
        }
        return label.equals("交易详情") || label.equals("账单详情") || label.equals("订单详情");
    }

    /** 判断一行是否像该字段标签（整行就是标签，或行首为标签+分隔符/值）。 */
    public static boolean lineHasLabel(String line, String rawLabel) {
        if (line == null || rawLabel == null) return false;
        String t = line.trim();
        String label = rawLabel.trim();
        if (t.isEmpty() || label.isEmpty()) return false;
        String bare = label;
        if (bare.endsWith("：") || bare.endsWith(":")) {
            bare = bare.substring(0, bare.length() - 1).trim();
        }
        if (bare.isEmpty()) return false;
        if (t.equals(label) || t.equals(bare)) return true;
        if (!t.startsWith(bare)) return false;
        // 行首命中标签：允许「标签：值」「标签 值」「标签值」「标签¥28」等形态，
        // 但限制整行长度，避免把包含标签字样的长句当成字段行。
        return t.length() <= Math.max(bare.length() + 24, 28);
    }

    /** 找出页面行中出现的所有强字段标签（按渠道 fieldLabels 取交集，去重）。 */
    public static Set<String> findStrongFieldLabels(ChannelRule channel, List<String> lines) {
        Set<String> hits = new LinkedHashSet<>();
        if (channel == null || channel.fieldLabels == null || lines == null || lines.isEmpty()) {
            return hits;
        }
        for (String label : channel.fieldLabels) {
            if (label == null || !isStrongFieldLabel(label)) continue;
            for (String line : lines) {
                if (lineHasLabel(line, label)) {
                    hits.add(label);
                    break;
                }
            }
        }
        return hits;
    }

    /**
     * 在一行里查找「像状态词」的命中。
     *
     * <p>要求：状态词前面只能是行首/状态字段前缀（如「当前状态：」），
     * 状态词后面只能是标点、金额/数字或空白；带「吗/呢/？」的评论句、
     * 聊天句子里的顺带字样不算。状态词后紧跟金额的短行（如「支付成功 ¥28.50」）允许。</p>
     */
    public static String matchStateWordInLine(ChannelRule channel, String line) {
        if (channel == null || line == null) return "";
        String t = line.trim();
        if (t.isEmpty() || t.length() > 48) return "";
        String[] best = {""};
        int[] bestScore = {-1, -1, Integer.MAX_VALUE}; // [tier, len, pos]
        checkStateSet(channel.flowStates, t, best, bestScore);
        checkStateSet(channel.incomeStates, t, best, bestScore);
        checkStateSet(channel.expenseStates, t, best, bestScore);
        return best[0];
    }

    private static void checkStateSet(Set<String> states, String line, String[] best, int[] bestScore) {
        if (states == null || states.isEmpty()) return;
        for (String s : states) {
            if (s == null || s.isEmpty() || NON_STATE_WORDS.contains(s)) continue;
            int idx = firstStateOccurrence(line, s);
            if (idx < 0) continue;
            int tier = stateTier(s);
            int len = s.length();
            boolean better = tier > bestScore[0]
                    || (tier == bestScore[0] && len > bestScore[1])
                    || (tier == bestScore[0] && len == bestScore[1] && idx < bestScore[2]);
            if (better) {
                best[0] = s;
                bestScore[0] = tier;
                bestScore[1] = len;
                bestScore[2] = idx;
            }
        }
    }

    private static int firstStateOccurrence(String line, String state) {
        int from = 0;
        while (true) {
            int idx = line.indexOf(state, from);
            if (idx < 0) return -1;
            if (isStateOccurrence(line, idx, state)) return idx;
            from = idx + Math.max(1, state.length());
        }
    }

    /**
     * 状态词分级（P1-2）：终态结果（退款/收款/入账/到账/转入/还款成功/转出成功/转账成功等）> 普通结果词。
     * 不再单纯按字符位置取「最先出现者」。
     */
    static int stateTier(String state) {
        if (state == null) return 2;
        if (state.contains("退款") || state.contains("收款") || state.contains("入账")
                || state.contains("到账") || state.contains("存入") || state.contains("转入")
                || state.contains("还款成功") || state.contains("转出成功")
                || state.contains("转账成功") || state.contains("提现成功")
                || state.contains("充值成功")) {
            return 3;
        }
        return 2;
    }

    private static boolean isStateOccurrence(String line, int idx, String state) {
        String prefix = line.substring(0, idx).trim();
        String suffix = line.substring(idx + state.length()).trim();

        boolean prefixOk = false;
        if (prefix.isEmpty()) {
            prefixOk = true;
        } else {
            // 只允许明确的状态字段前缀（如「当前状态：支付成功」「交易状态 支付成功」）；
            // 不允许任意「用户名：xxx」这类前缀，避免把评论/聊天当成状态行。
            String p = prefix;
            char last = p.charAt(p.length() - 1);
            if (last == ':' || last == '：' || last == ' ') {
                p = p.substring(0, p.length() - 1).trim();
            }
            if (p.equals("当前状态") || p.equals("交易状态") || p.equals("支付状态")
                    || p.equals("订单状态") || p.equals("退款状态") || p.equals("转账状态")
                    || p.equals("付款状态") || p.equals("收款状态") || p.equals("支付结果")
                    || p.equals("交易结果") || p.equals("结果") || p.equals("状态")
                    || p.equals("订单") || p.equals("订单已") || p.equals("已")) {
                prefixOk = true;
            }
        }
        if (!prefixOk) return false;

        if (suffix.isEmpty()) return true;
        char first = suffix.charAt(0);
        boolean startsWithPunct = first == '：' || first == ':' || first == '，' || first == ',' || first == ' '
                || first == '\u3000' || first == '!' || first == '！' || first == '。' || first == '.'
                || first == '·' || first == '-' || first == '¥' || first == '￥' || first == '+' || first == '−';
        // 状态词后面只能跟金额/标点：不含中文/字母
        if (!containsCjkOrLetter(suffix)) return true;
        // 截屏 OCR 常把支付成功页顶部的「支付成功」和同一水平线的「完成」按钮识别成一行，
        // 如「支付成功 完成」。仅放行纯顶部操作按钮词，避免把「支付成功通知」这类预览文案当成状态行。
        if (STATE_TRAILING_ACTION_WORDS.matcher(suffix).matches()) return true;
        // 少数真实页面把状态和说明拼在一行，如「支付成功，金额28.50元」：行内带金额且不含疑问语气词
        if (startsWithPunct && containsAmountMark(suffix) && line.length() <= 36
                && !suffix.contains("吗") && !suffix.contains("？") && !suffix.contains("?")) {
            return true;
        }
        // 微信到账页常见整句「你已收款，资金已存入零钱」
        if ((state.contains("已收款") || state.contains("已存入"))
                && suffix.startsWith("，") && suffix.length() <= 24
                && (suffix.contains("零钱") || suffix.contains("账户") || suffix.contains("余额"))
                && !suffix.contains("吗") && !suffix.contains("？") && !suffix.contains("?")) {
            return true;
        }
        return false;
    }

    private static boolean containsCjkOrLetter(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 0x4E00 && c <= 0x9FFF) || Character.isLetter(c)) return true;
        }
        return false;
    }

    private static final java.util.regex.Pattern DIGIT_AMOUNT =
            java.util.regex.Pattern.compile("\\d+(?:\\.\\d{1,2})?");

    /** 支付结果页顶部常见的无信息量操作按钮词（OCR 与状态词同行时放行）。 */
    private static final java.util.regex.Pattern STATE_TRAILING_ACTION_WORDS =
            java.util.regex.Pattern.compile(
                    "^(?:完成|关闭|返回|回首页|返回首页|查看账单|账单详情|查看详情|知道了|确定|好的)"
                            + "(?:\\s+(?:完成|关闭|返回|回首页|返回首页|查看账单|账单详情|查看详情|知道了|确定|好的))*$");

    private static boolean containsAmountMark(String s) {
        if (s == null) return false;
        return s.contains("¥") || s.contains("￥") || s.contains("元")
                || DIGIT_AMOUNT.matcher(s).find();
    }

    static boolean containsAny(Set<String> set, String text) {
        if (set == null || set.isEmpty() || text == null || text.isEmpty()) return false;
        for (String s : set) {
            if (s != null && !s.isEmpty() && text.contains(s)) return true;
        }
        return false;
    }

    public static final class Builder {
        private final String id;
        private final String displayName;
        private String defaultCategory;
        private final Set<String> incomeStates = new LinkedHashSet<>();
        private final Set<String> expenseStates = new LinkedHashSet<>();
        private final Set<String> flowStates = new LinkedHashSet<>();
        private final Set<String> fieldLabels = new LinkedHashSet<>();
        private final Set<String> activities = new LinkedHashSet<>();
        private final Set<String> accountWords = new LinkedHashSet<>();
        private final Set<String> noiseKeywords = new LinkedHashSet<>();

        public Builder(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        public Builder category(String c) {
            this.defaultCategory = c;
            return this;
        }

        public Builder income(String... words) {
            addAll(incomeStates, words);
            return this;
        }

        public Builder expense(String... words) {
            addAll(expenseStates, words);
            return this;
        }

        /** 资金流转状态词（还款成功/转出成功/转账成功等）：命中后记为不计收支的转账。 */
        public Builder flow(String... words) {
            addAll(flowStates, words);
            return this;
        }

        public Builder labels(String... words) {
            addAll(fieldLabels, words);
            return this;
        }

        public Builder activities(String... words) {
            addAll(activities, words);
            return this;
        }

        public Builder accounts(String... words) {
            addAll(accountWords, words);
            return this;
        }

        /** 非账单页噪音词（金币/任务/签到等活动页），命中即不当作账单。 */
        public Builder noise(String... words) {
            addAll(noiseKeywords, words);
            return this;
        }

        /** 批量追加，忽略 null 与空串。 */
        public Builder addIncome(List<String> words) {
            addAll(incomeStates, words);
            return this;
        }

        public Builder addExpense(List<String> words) {
            addAll(expenseStates, words);
            return this;
        }

        public Builder addLabels(List<String> words) {
            addAll(fieldLabels, words);
            return this;
        }

        public Builder addActivities(List<String> words) {
            addAll(activities, words);
            return this;
        }

        private static void addAll(Set<String> target, List<String> words) {
            if (words == null) return;
            for (String w : words) {
                if (w != null && !w.isEmpty()) target.add(w);
            }
        }

        private static void addAll(Set<String> target, String[] words) {
            if (words == null) return;
            for (String w : words) {
                if (w != null && !w.isEmpty()) target.add(w);
            }
        }

        public ChannelRule build() {
            return new ChannelRule(this);
        }
    }

    /** 便捷构造空列表，避免调用方 null 判断。 */
    public static List<String> list(String... items) {
        List<String> out = new ArrayList<>();
        if (items == null) return out;
        for (String s : items) {
            if (s != null && !s.isEmpty()) out.add(s);
        }
        return out;
    }
}
