package com.example.budgetapp.importbatch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.budgetapp.database.Transaction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 银行流水 PDF 确定性分类与噪音过滤规则引擎（纯 Java，不依赖 Android 运行时，便于 JVM 单测）。
 *
 * <p>职责分层：
 * <ol>
 *   <li>表头户名抽取：用于识别「同名账户互转」。</li>
 *   <li>L1 金融/内部流转规则：识别活期理财快赎（如朝朝宝转入/转出）、理财申赎、信用还款（花呗/白条）、
 *       同名互转、银行羊毛返现/理财分红、正数快捷支付隐性退款。</li>
 *   <li>L1 高频工商马甲商户词典：将银行流水中常见的结算主体名称直接映射到 Booka 预设分类树。</li>
 *   <li>L2 校园/机构统一抬头规则：最长后缀优先（食堂/游泳馆/校医院/超市）+ 纯抬头金额区间启发式。</li>
 *   <li>L3 批量去重辅助：将剩余待 AI 分类记录按 (类型, 商户, 摘要) 聚合，减少重复请求。</li>
 * </ol>
 * </p>
 */
public final class BankStatementRuleClassifier {

    /** 匹配银行流水表头中的户名/姓名（如招行“户 名：张三”）。 */
    private static final Pattern ACCOUNT_HOLDER_PATTERN = Pattern.compile(
            "(?:户\\s*名|姓\\s*名|开\\s*户\\s*人|客户名称|账户名称)[：:\\s]+([\\u4e00-\\u9fa5A-Za-z·]{2,20})"
    );

    /** 剔除 remark 末尾附加的 “[招商银行(1145)]” 账户标记，便于关键词/去重匹配。 */
    private static final Pattern ACCOUNT_TAG_SUFFIX = Pattern.compile("\\s*\\[[^\\]]+\\]\\s*$");

    /** 活期理财自动划转/快赎关键词（高噪音内部流转）。 */
    private static final String[] CASH_SWEEP_KEYWORDS = {
            "朝朝宝转入", "朝朝宝转出", "待清算电子汇差", "代销理财快赎",
            "余额宝转入", "余额宝转出", "零钱通转入", "零钱通转出",
            "活期+转入", "活期+转出", "活期宝转入", "活期宝转出", "天天宝转入", "天天宝转出"
    };

    /** 理财/基金本金申购与赎回关键词。 */
    private static final String[] WEALTH_PRINCIPAL_KEYWORDS = {
            "招银理财有限责任公司", "基金销售有限公司", "理财申购", "理财赎回",
            "基金申购", "基金赎回", "理财本金", "代销理财"
    };

    /** 独立出现的申购/赎回摘要词。 */
    private static final String[] WEALTH_SUMMARY_TOKENS = {
            "申购", "赎回"
    };

    /** 信用账户还款关键词（不计入真实消费，避免与平台账单重复记账）。 */
    private static final String[] CREDIT_REPAYMENT_KEYWORDS = {
            "支付宝信贷业务待还款", "京东白条", "花呗还款", "信用卡还款",
            "还信用卡", "微粒贷还款", "借呗还款", "消费信贷还款"
    };

    /** 同名/内部现金流转摘要关键词。 */
    private static final String[] INTERNAL_TRANSFER_SUMMARY_KEYWORDS = {
            "数字人民币自动兑换", "数字人民币兑出", "数字人民币兑入", "柜台存现", "ATM存现"
    };

    /** 银行营销返现/红包/体验金收益关键词。 */
    private static final String[] PROMO_INCOME_KEYWORDS = {
            "一网通支付鼓励金", "活动现金红包", "现金红包合并提现",
            "体验金收益发放", "理财体验金垫资", "零售客户移动支付鼓励金",
            "B2C现金红包内部户", "消费返现", "立减金返现"
    };

    /** 理财分红/利息收益关键词。 */
    private static final String[] WEALTH_INCOME_KEYWORDS = {
            "分红", "结息", "利息入账", "存款利息", "理财收益"
    };

    /** 消费类支付渠道摘要词：若金额为正（type==1），大概率是隐性退款。 */
    private static final String[] CONSUME_CHANNEL_SUMMARY_KEYWORDS = {
            "快捷支付", "银联快捷支付", "一网通支付", "银联无卡自助消费", "银联线上有卡支付"
    };

    /** 明确的非退款收入词，避免把收款/代付/鼓励金误判为隐性退款。 */
    private static final String[] NON_REFUND_INCOME_GUARD = {
            "收款", "代付", "工资", "薪资", "鼓励金", "红包", "体验金", "分红", "利息", "汇入", "转账转入"
    };

    /** 明确退款/冲账摘要词。 */
    private static final String[] EXPLICIT_REFUND_KEYWORDS = {
            "快捷退款", "冲补账处理", "消费退货", "商户退款", "退货退款", "原路退回"
    };

    /** 命中结果类型。 */
    public enum MatchKind {
        NONE,
        CASH_SWEEP,
        WEALTH_PRINCIPAL,
        CREDIT_REPAYMENT,
        SELF_TRANSFER,
        BANK_PROMO_INCOME,
        WEALTH_INCOME,
        IMPLICIT_REFUND,
        MERCHANT_KEYWORD,
        CAMPUS_SUFFIX,
        CAMPUS_DEFAULT,
        CAMPUS_REVIEW
    }

    /** 校园/机构统一抬头规则。 */
    public static final class CampusRule {
        @NonNull public final String prefix;
        @NonNull public final String defaultCategory;
        @NonNull public final String defaultSubCategory;
        /** 单笔金额不超过该阈值时自动归入 defaultCategory（<= 0 表示不限制）。 */
        public final double maxAutoAmount;
        /** 单笔金额达到或超过该阈值时标记 needsReview（<= 0 表示不启用大额复核）。 */
        public final double reviewThresholdAmount;

        public CampusRule(
                @NonNull String prefix,
                @NonNull String defaultCategory,
                @Nullable String defaultSubCategory,
                double maxAutoAmount,
                double reviewThresholdAmount
        ) {
            this.prefix = prefix.trim();
            this.defaultCategory = defaultCategory.trim();
            this.defaultSubCategory = defaultSubCategory == null ? "" : defaultSubCategory.trim();
            this.maxAutoAmount = maxAutoAmount;
            this.reviewThresholdAmount = reviewThresholdAmount;
        }
    }

    /** 单笔规则判定结果。 */
    public static final class MatchResult {
        @NonNull public final MatchKind kind;
        public final int type; // 0支出, 1收入, 2转账
        @NonNull public final String category;
        @NonNull public final String subCategory;
        public final boolean excludeFromStats;
        public final boolean excludeFromBudget;
        public final boolean isCashSweepNoise;
        public final boolean isRefund;
        public final boolean needsReview;
        public final double confidence;
        @NonNull public final String reason;

        MatchResult(
                @NonNull MatchKind kind,
                int type,
                @NonNull String category,
                @NonNull String subCategory,
                boolean excludeFromStats,
                boolean excludeFromBudget,
                boolean isCashSweepNoise,
                boolean isRefund,
                boolean needsReview,
                double confidence,
                @NonNull String reason
        ) {
            this.kind = kind;
            this.type = type;
            this.category = category;
            this.subCategory = subCategory;
            this.excludeFromStats = excludeFromStats;
            this.excludeFromBudget = excludeFromBudget;
            this.isCashSweepNoise = isCashSweepNoise;
            this.isRefund = isRefund;
            this.needsReview = needsReview;
            this.confidence = confidence;
            this.reason = reason;
        }

        public boolean isMatched() {
            return kind != MatchKind.NONE;
        }

        /** 是否已确定无需再调用云端 AI。 */
        public boolean shouldSkipAi() {
            return isMatched() && !needsReview;
        }

        public static MatchResult none() {
            return new MatchResult(MatchKind.NONE, 0, "", "", false, false, false, false, false, 0d, "");
        }
    }

    private static final class KeywordEntry {
        final String[] keywords;
        final String category;
        final String subCategory;
        final String reason;

        KeywordEntry(String category, String subCategory, String reason, String... keywords) {
            this.keywords = keywords;
            this.category = category;
            this.subCategory = subCategory;
            this.reason = reason;
        }
    }

    /** 校园/机构统一抬头后的具体场所词（最长/最具体优先）。 */
    private static final List<KeywordEntry> CAMPUS_SUFFIX_RULES = Collections.unmodifiableList(Arrays.asList(
            new KeywordEntry("餐饮", "", "校园食堂餐饮", "食堂", "餐厅", "餐饮", "饭堂", "饮品", "奶茶", "咖啡"),
            new KeywordEntry("运动", "", "校园体育场馆", "体育馆", "游泳馆", "健身房", "羽毛球馆", "网球场", "运动场"),
            new KeywordEntry("医疗", "", "校医院医疗", "校医院", "医务室", "卫生所", "药房"),
            new KeywordEntry("购物", "日用百货", "校园超市日用", "教育超市", "校园超市", "超市", "便利店", "小卖部", "文具"),
            new KeywordEntry("居家", "", "校园宿舍水电", "宿舍", "水电", "电费", "水费", "网费", "校园网", "洗衣"),
            new KeywordEntry("办公", "打印复印", "校园打印复印", "打印", "复印", "文印")
    ));

    /** 高频银行流水商户及工商马甲词典（对齐 Booka 预设分类树）。 */
    private static final List<KeywordEntry> MERCHANT_ALIAS_RULES = Collections.unmodifiableList(Arrays.asList(
            new KeywordEntry("交通", "", "铁路/公共交通",
                    "12306", "中国国家铁路", "中铁网络", "汽车客运站", "客运站",
                    "公共交通卡", "城市通交通卡", "交运信息", "青程出行", "高德信息技术",
                    "滴滴出行", "哈啰出行", "地铁", "公交集团"),
            new KeywordEntry("餐饮", "", "餐饮品牌/主体",
                    "环胜电子商务", "百胜餐饮", "百胜咨询", "塔斯汀", "华莱士",
                    "瑞幸咖啡", "luckincoffee", "蜜雪冰城", "奈雪餐饮", "益禾堂",
                    "萨莉亚", "兰州拉面", "餐饮管理有限公司", "轻食健康",
                    "麦当劳", "星巴克", "霸王茶姬", "古茗", "喜茶", "茶百道", "肯德基"),
            new KeywordEntry("购物", "日用百货", "商超/零食/文具",
                    "康成投资", "连锁超市", "综合超市", "配送超市", "教育超市",
                    "便利店", "零食有鸣", "好想来", "赵一鸣", "文具用品", "文具店"),
            new KeywordEntry("购物", "网购拼单", "综合电商平台",
                    "淘宝平台商户", "拼多多平台商户", "京东商城平台商户", "淘天物流"),
            new KeywordEntry("数码", "软件订阅", "软件/AI/云服务订阅",
                    "深度求索", "GOOGLE Singapore", "Google Play", "Apple.com/bill",
                    "小米移动软件", "阿里云", "腾讯云", "OpenAI", "Anthropic"),
            new KeywordEntry("娱乐", "", "游戏/数字娱乐",
                    "网易BUFF", "Steam", "腾讯天游", "米哈游", "哔哩哔哩"),
            new KeywordEntry("人情", "红包转账", "社交红包/转账",
                    "微信红包", "微信转账"),
            new KeywordEntry("居家", "", "通讯/物业缴费",
                    "中国电信", "中国移动", "中国联通", "物业管理有限公司")
    ));

    /** 去重聚合后的待 AI 分类分组。 */
    public static final class DedupeGroup {
        @NonNull public final String groupKey;
        @NonNull public final List<String> itemIds = new ArrayList<>();
        @NonNull public final String representativeId;
        public final int type;
        @NonNull public final String merchant;
        @NonNull public final String summary;
        public double minAmount;
        public double maxAmount;

        DedupeGroup(@NonNull String groupKey, @NonNull String representativeId, int type,
                    @NonNull String merchant, @NonNull String summary, double amount) {
            this.groupKey = groupKey;
            this.representativeId = representativeId;
            this.type = type;
            this.merchant = merchant;
            this.summary = summary;
            this.minAmount = amount;
            this.maxAmount = amount;
        }
    }

    private BankStatementRuleClassifier() {}

    /** 从银行流水首页表头文本中提取账户持有人姓名（找不到返回空串）。 */
    @NonNull
    public static String extractAccountHolderName(@Nullable String headerText) {
        if (headerText == null || headerText.isEmpty()) {
            return "";
        }
        String normalized = headerText.replace('\u00A0', ' ').replace('\u3000', ' ');
        Matcher m = ACCOUNT_HOLDER_PATTERN.matcher(normalized);
        if (m.find()) {
            String candidate = m.group(1);
            if (candidate != null) {
                candidate = candidate.trim();
                if (!candidate.equalsIgnoreCase("Name") && !candidate.equalsIgnoreCase("Account")) {
                    return candidate;
                }
            }
        }
        return "";
    }

    /**
     * 对单笔银行流水执行 L1（金融/内部流转 + 隐性退款 + 工商马甲）与 L2（校园统一抬头）规则匹配。
     */
    @NonNull
    public static MatchResult classify(
            @Nullable Transaction tx,
            @Nullable String accountHolderName,
            @Nullable List<CampusRule> campusRules
    ) {
        if (tx == null) {
            return MatchResult.none();
        }
        String combined = buildCombinedText(tx);
        if (combined.isEmpty()) {
            return MatchResult.none();
        }

        // 1. 活期理财自动快赎/转入（如朝朝宝）
        if (containsAny(combined, CASH_SWEEP_KEYWORDS)) {
            return new MatchResult(
                    MatchKind.CASH_SWEEP, 2, "资产互转", "",
                    true, true, true, false, false, 0.99d, "活期理财自动划转"
            );
        }

        // 2. 银行羊毛返现/红包/体验金收益（需在理财主体之前判定）
        if (containsAny(combined, PROMO_INCOME_KEYWORDS)) {
            return new MatchResult(
                    MatchKind.BANK_PROMO_INCOME, 1, "红包", "",
                    false, false, false, false, false, 0.96d, "银行活动红包/鼓励金"
            );
        }

        // 3. 理财分红/利息收益
        if (tx.type == 1 && containsAny(combined, WEALTH_INCOME_KEYWORDS)) {
            return new MatchResult(
                    MatchKind.WEALTH_INCOME, 1, "理财", "",
                    false, false, false, false, false, 0.96d, "理财分红/结息收益"
            );
        }

        // 4. 定期理财/基金本金申赎
        if (containsAny(combined, WEALTH_PRINCIPAL_KEYWORDS) || containsWholeToken(combined, WEALTH_SUMMARY_TOKENS)) {
            return new MatchResult(
                    MatchKind.WEALTH_PRINCIPAL, 2, "资产互转", "",
                    true, true, false, false, false, 0.97d, "理财/基金本金申赎"
            );
        }

        // 5. 信用账户还款（花呗/白条/信用卡）
        if (containsAny(combined, CREDIT_REPAYMENT_KEYWORDS)) {
            return new MatchResult(
                    MatchKind.CREDIT_REPAYMENT, 2, "资产互转", "",
                    true, true, false, false, false, 0.97d, "信用账户还款"
            );
        }

        // 6. 显性或隐性消费退款
        if (containsAny(combined, EXPLICIT_REFUND_KEYWORDS)
                || (tx.type == 1
                && containsAny(combined, CONSUME_CHANNEL_SUMMARY_KEYWORDS)
                && !containsAny(combined, NON_REFUND_INCOME_GUARD))) {
            KeywordEntry merchantHit = matchKeywordEntries(combined, MERCHANT_ALIAS_RULES);
            String cat = merchantHit != null ? merchantHit.category : "其他收入";
            String sub = merchantHit != null ? merchantHit.subCategory : "";
            return new MatchResult(
                    MatchKind.IMPLICIT_REFUND, 1, cat, sub,
                    false, false, false, true, false, 0.92d, "消费退款/冲账"
            );
        }

        // 7. 同名账户互转 / 数币自动兑换 / 柜台存现
        if (containsAny(combined, INTERNAL_TRANSFER_SUMMARY_KEYWORDS)
                || isSelfCounterParty(combined, accountHolderName)) {
            return new MatchResult(
                    MatchKind.SELF_TRANSFER, 2, "资产互转", "",
                    true, true, false, false, false, 0.95d, "同名账户互转/内部流转"
            );
        }

        // 8. 校园/机构统一抬头（L2：最长后缀优先 + 纯抬头金额启发式）
        if (tx.type == 0 && campusRules != null && !campusRules.isEmpty()) {
            MatchResult campusHit = matchCampusRules(combined, tx.amount, campusRules);
            if (campusHit.isMatched()) {
                return campusHit;
            }
        }

        // 9. 高频银行流水商户/工商马甲词典（仅支出消费）
        if (tx.type == 0) {
            KeywordEntry merchantHit = matchKeywordEntries(combined, MERCHANT_ALIAS_RULES);
            if (merchantHit != null) {
                return new MatchResult(
                        MatchKind.MERCHANT_KEYWORD, 0, merchantHit.category, merchantHit.subCategory,
                        false, false, false, false, false, 0.93d, merchantHit.reason
                );
            }
        }

        return MatchResult.none();
    }

    /** 将规则命中结果写回 Transaction 字段（不改动 amount/date）。 */
    public static void applyToTransaction(@NonNull Transaction tx, @NonNull MatchResult match) {
        if (!match.isMatched()) {
            return;
        }
        tx.type = match.type;
        if (!match.category.isEmpty()) {
            tx.category = match.category;
        }
        tx.subCategory = match.subCategory;
        tx.excludeFromStats = match.excludeFromStats;
        tx.excludeFromBudget = match.excludeFromBudget;
    }

    /** 生成用于批量 AI 分类去重的标准化分组 key。 */
    @NonNull
    public static String buildDedupeKey(int type, @Nullable String merchant, @Nullable String summary) {
        String m = stripAccountTag(merchant).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        String s = stripAccountTag(summary).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        return type + "|" + m + "|" + s;
    }

    /** 构建供银行流水批量归类使用的去重分组列表。 */
    @NonNull
    public static List<DedupeGroup> buildDeduplicatedGroups(
            @NonNull List<String> ids,
            @NonNull List<Integer> types,
            @NonNull List<String> merchants,
            @NonNull List<String> summaries,
            @NonNull List<Double> amounts
    ) {
        Map<String, DedupeGroup> map = new LinkedHashMap<>();
        int n = ids.size();
        for (int i = 0; i < n; i++) {
            String id = ids.get(i);
            int type = types.get(i);
            String merchant = merchants.get(i) == null ? "" : merchants.get(i);
            String summary = summaries.get(i) == null ? "" : summaries.get(i);
            double amount = amounts.get(i);
            String key = buildDedupeKey(type, merchant, summary);
            DedupeGroup group = map.get(key);
            if (group == null) {
                group = new DedupeGroup(key, id, type, merchant, summary, amount);
                map.put(key, group);
            } else {
                if (amount < group.minAmount) group.minAmount = amount;
                if (amount > group.maxAmount) group.maxAmount = amount;
            }
            group.itemIds.add(id);
        }
        return new ArrayList<>(map.values());
    }

    @NonNull
    private static MatchResult matchCampusRules(
            @NonNull String combined,
            double amount,
            @NonNull List<CampusRule> campusRules
    ) {
        for (CampusRule rule : campusRules) {
            if (rule == null || rule.prefix.isEmpty() || !combined.contains(rule.prefix)) {
                continue;
            }
            KeywordEntry suffixHit = matchKeywordEntries(combined, CAMPUS_SUFFIX_RULES);
            if (suffixHit != null) {
                return new MatchResult(
                        MatchKind.CAMPUS_SUFFIX, 0, suffixHit.category, suffixHit.subCategory,
                        false, false, false, false, false, 0.95d, suffixHit.reason
                );
            }
            if (rule.reviewThresholdAmount > 0d && amount >= rule.reviewThresholdAmount) {
                return new MatchResult(
                        MatchKind.CAMPUS_REVIEW, 0, "教育", "",
                        false, false, false, false, true, 0.55d, "校园大额扣款待复核"
                );
            }
            if (rule.maxAutoAmount <= 0d || amount <= rule.maxAutoAmount) {
                return new MatchResult(
                        MatchKind.CAMPUS_DEFAULT, 0, rule.defaultCategory, rule.defaultSubCategory,
                        false, false, false, false, false, 0.88d, "校园统一抬头小额默认分类"
                );
            }
            return new MatchResult(
                    MatchKind.CAMPUS_REVIEW, 0, rule.defaultCategory, rule.defaultSubCategory,
                    false, false, false, false, true, 0.58d, "校园统一抬头中额待复核"
            );
        }
        return MatchResult.none();
    }

    @NonNull
    private static String buildCombinedText(@NonNull Transaction tx) {
        String note = stripAccountTag(tx.note);
        String remark = stripAccountTag(tx.remark);
        if (note.isEmpty()) return remark;
        if (remark.isEmpty() || remark.equals(note)) return note;
        return note + " " + remark;
    }

    @NonNull
    static String stripAccountTag(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return ACCOUNT_TAG_SUFFIX.matcher(text).replaceAll("").trim();
    }

    private static boolean isSelfCounterParty(@NonNull String combined, @Nullable String accountHolderName) {
        if (accountHolderName == null) {
            return false;
        }
        String holder = accountHolderName.trim();
        if (holder.length() < 2) {
            return false;
        }
        if (combined.contains("工资") || combined.contains("薪资") || combined.contains("奖金")) {
            return false;
        }
        String[] tokens = combined.split("\\s+");
        for (String token : tokens) {
            if (holder.equals(token)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(@NonNull String text, @NonNull String[] keywords) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (lower.contains(kw.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsWholeToken(@NonNull String text, @NonNull String[] tokens) {
        String[] parts = text.split("[\\s,，;；/()（）\\[\\]]+");
        for (String part : parts) {
            for (String token : tokens) {
                if (token.equals(part)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static KeywordEntry matchKeywordEntries(@NonNull String text, @NonNull List<KeywordEntry> entries) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (KeywordEntry entry : entries) {
            for (String kw : entry.keywords) {
                if (lower.contains(kw.toLowerCase(Locale.ROOT))) {
                    return entry;
                }
            }
        }
        return null;
    }
}
