package com.example.budgetapp.recognition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 全维度自动记账本地规则引擎（纯本地、零 AI API、确定性执行）。
 *
 * <p>严格按原始规范从层 0 到层 8 短路匹配：</p>
 * <ul>
 *   <li>层 0：文本标准化（全角转半角、小写、去控制字符、压缩空白）与收单机构壳子剥离；</li>
 *   <li>层 1：绝对屏蔽词（命中即丢弃）；</li>
 *   <li>层 2：非消费资金流转（内部转账/投资流转/债务还款/退款冲正/特殊往来）；</li>
 *   <li>层 3：账户与支付方式画像（信用卡优先、银行/钱包/卡券词库）；</li>
 *   <li>层 4：超级平台精准拆解（最高消费优先级）；</li>
 *   <li>层 5：高频撞车消歧复合规则（在层 6 之前执行）；</li>
 *   <li>层 6：31 大生活场景支出关键词；</li>
 *   <li>层 7：收入与正向资金关键词；</li>
 *   <li>层 8：综合平台兜底、个人码启发式与静默/弹窗分流策略。</li>
 * </ul>
 *
 * <p>词库数据见 {@link LocalAutoTrackRuleData}（由规范文档编译生成）。</p>
 */
public final class LocalAutoTrackRulePack {

    /** 层 8「兜底待确认」一级分类；未命中任何行业特征时输出「兜底待确认/待确认支出」。 */
    public static final String PENDING_CATEGORY = "兜底待确认";
    public static final String PENDING_SUB = "待确认支出";
    public static final String PENDING_TARGET = "兜底待确认/待确认支出";

    /** 标准分类树（一级分类 -> 二级分类），所有规则命中结果只能是其中的「一级/二级」。 */
    private static final Map<String, List<String>> STANDARD_EXPENSE_TREE =
            buildTree(LocalAutoTrackRuleData.STANDARD_EXPENSE_TARGETS);
    private static final Map<String, List<String>> STANDARD_INCOME_TREE =
            buildTree(LocalAutoTrackRuleData.STANDARD_INCOME_TARGETS);
    private static final Map<String, List<String>> STANDARD_FLOW_TREE =
            buildTree(LocalAutoTrackRuleData.STANDARD_FLOW_TARGETS);

    private static Map<String, List<String>> buildTree(String[] targets) {
        Map<String, List<String>> tree = new HashMap<>();
        for (String t : targets) {
            int i = t.indexOf('/');
            if (i <= 0 || i + 1 >= t.length()) continue;
            String p = t.substring(0, i);
            String s = t.substring(i + 1);
            List<String> subs = tree.get(p);
            if (subs == null) {
                subs = new ArrayList<>();
                tree.put(p, subs);
            }
            subs.add(s);
        }
        return Collections.unmodifiableMap(tree);
    }

    /** 校验并返回标准树中的二级分类；非法组合返回空串。 */
    private static String standardSub(Map<String, List<String>> tree, String category, String sub) {
        if (category == null || category.isEmpty() || sub == null || sub.isEmpty()) return "";
        List<String> subs = tree.get(category);
        return (subs != null && subs.contains(sub)) ? sub : "";
    }

    private static boolean validStandardTarget(Map<String, List<String>> tree, String category, String sub) {
        return !standardSub(tree, category, sub).isEmpty();
    }

    /** 金额 &gt;= 500 元属于大额消费，按规范建议弹窗确认而非静默入账。 */
    private static final double LARGE_AMOUNT = 500.0d;

    public enum Kind {
        /** 层 1 绝对屏蔽。 */
        BLOCK,
        /** 层 2 内部转账/投资申赎（不计入收支）。 */
        TRANSFER,
        /** 层 2 信用账单/贷款还款（债务还款，不计入支出）。 */
        REPAYMENT,
        /** 层 2 退款/冲正/价保/押金退还（抵扣原支出，严禁记为收入）。 */
        REFUND,
        /** 层 2 特殊往来（亲属卡/押金/借贷），待核算。 */
        SPECIAL,
        /** 层 4/5/6 支出分类命中。 */
        CATEGORY,
        /** 层 5/7 收入分类命中。 */
        INCOME,
        /** 层 8 综合平台兜底分类。 */
        PLATFORM_FALLBACK,
        /** 层 8 个人收款码启发式候选（需弹窗确认）。 */
        PERSONAL_QR_SUGGESTION,
        /** 层 8 无法判定，归入待确认支出。 */
        UNCONFIRMED
    }

    /** 规则命中结果。 */
    public static final class Result {
        public final Kind kind;
        public final int layer;
        /** 0 支出，1 收入，2 内部转账。 */
        public final int type;
        public final String category;
        public final String subCategory;
        public final String keyword;
        public final String groupId;
        public final String groupLabel;
        /** 层 2 特殊标记文案（如「押金往来（应收款）」）。 */
        public final String specialTag;
        public final boolean excludeFromStats;
        public final boolean excludeFromBudget;
        /** 是否按规范建议保留弹窗确认。 */
        public final boolean needsConfirm;
        /** 按规范层 8.3 是否可放心静默自动保存（仅作策略标记，不改动现有确认窗流程）。 */
        public final boolean suggestSilent;
        public final String hint;

        Result(Kind kind, int layer, int type, String category, String subCategory, String keyword,
               String groupId, String groupLabel, String specialTag,
               boolean excludeFromStats, boolean excludeFromBudget,
               boolean needsConfirm, boolean suggestSilent, String hint) {
            this.kind = kind;
            this.layer = layer;
            this.type = type;
            this.category = category == null ? "" : category;
            this.subCategory = subCategory == null ? "" : subCategory;
            this.keyword = keyword == null ? "" : keyword;
            this.groupId = groupId == null ? "" : groupId;
            this.groupLabel = groupLabel == null ? "" : groupLabel;
            this.specialTag = specialTag == null ? "" : specialTag;
            this.excludeFromStats = excludeFromStats;
            this.excludeFromBudget = excludeFromBudget;
            this.needsConfirm = needsConfirm;
            this.suggestSilent = suggestSilent;
            this.hint = hint == null ? "" : hint;
        }

        public boolean isBlocked() {
            return kind == Kind.BLOCK;
        }

        /** 最终目标分类字段，格式统一为「一级分类/二级分类」。 */
        public String target() {
            if (category.isEmpty()) return "";
            return subCategory.isEmpty() ? category : category + "/" + subCategory;
        }
    }

    /** 分类匹配结果（用于与现有 DefaultCategoryRules 链路衔接）。 */
    public static final class Match {
        public final int layer;
        /** 0 支出，1 收入。 */
        public final int type;
        public final String category;
        public final String subCategory;
        public final String keyword;
        public final String groupId;
        public final String groupLabel;

        Match(int layer, int type, String category, String subCategory, String keyword,
              String groupId, String groupLabel) {
            this.layer = layer;
            this.type = type;
            this.category = category == null ? "" : category;
            this.subCategory = subCategory == null ? "" : subCategory;
            this.keyword = keyword == null ? "" : keyword;
            this.groupId = groupId == null ? "" : groupId;
            this.groupLabel = groupLabel == null ? "" : groupLabel;
        }

        /** 最终目标分类字段，格式统一为「一级分类/二级分类」。 */
        public String target() {
            if (category.isEmpty()) return "";
            return subCategory.isEmpty() ? category : category + "/" + subCategory;
        }
    }

    /** 层 3 账户画像。 */
    public static final class AccountProfile {
        public final String creditFeature;
        public final String debitFeature;
        public final String bankKeyword;
        public final String bankCanonical;
        public final String walletKeyword;
        public final String voucherKeyword;

        AccountProfile(String creditFeature, String debitFeature, String bankKeyword, String bankCanonical,
                       String walletKeyword, String voucherKeyword) {
            this.creditFeature = creditFeature == null ? "" : creditFeature;
            this.debitFeature = debitFeature == null ? "" : debitFeature;
            this.bankKeyword = bankKeyword == null ? "" : bankKeyword;
            this.bankCanonical = bankCanonical == null ? "" : bankCanonical;
            this.walletKeyword = walletKeyword == null ? "" : walletKeyword;
            this.voucherKeyword = voucherKeyword == null ? "" : voucherKeyword;
        }

        public boolean hasMatch() {
            return !creditFeature.isEmpty() || !debitFeature.isEmpty() || !bankKeyword.isEmpty()
                    || !walletKeyword.isEmpty() || !voucherKeyword.isEmpty();
        }

        /** 账户类型：credit / debit / 空。同一银行出现信用特征词时优先判为信用卡。 */
        public String accountType() {
            if (!creditFeature.isEmpty()) return "credit";
            if (!debitFeature.isEmpty()) return "debit";
            return "";
        }

        /** 供现有 AutoAssetManager 模糊匹配使用的候选账户名（按优先级）。 */
        public List<String> lookupHints() {
            List<String> hints = new ArrayList<>();
            if (!bankCanonical.isEmpty()) {
                String type = accountType();
                if ("credit".equals(type)) {
                    hints.add(bankCanonical + "信用卡");
                } else if ("debit".equals(type)) {
                    hints.add(bankCanonical + "储蓄卡");
                }
                hints.add(bankCanonical);
            }
            if (!walletKeyword.isEmpty()) hints.add(walletKeyword);
            if (!voucherKeyword.isEmpty()) hints.add(voucherKeyword);
            return hints;
        }
    }

    // ===================== 层 0：标准化与壳子清洗 =====================

    private static final String[] SHELL_PREFIXES = {
            "特约商户-", "特约商户_", "商户-", "商户_", "扫呗-", "收钱吧-", "拉卡拉-", "银联商务-",
            "富友-", "乐刷-", "通联-", "嘉联-", "移卡-", "付临门-", "杉德-", "随行付-", "汇付天下-",
            "易生-", "联动优势-", "钱方好近-", "哆啦宝-", "利楚扫呗-", "微信支付-", "支付宝-",
            "财付通-", "网联清算-", "美团收银-", "客如云-", "二维火-",
            // 二级平台/通道壳：支持「支付宝-美团-某某药房」这类多层嵌套逐层剥离
            "银联-", "云闪付-", "美团外卖-", "美团-", "大众点评-", "抖音支付-", "抖音-", "京东支付-",
            "京东-", "拼多多-", "饿了么-", "支付宝中国-", "微信支付商户-", "翼支付-", "度小满-"
    };

    private static final String[] SHELL_SUFFIXES = {
            "有限责任公司", "股份有限公司", "有限公司", "个体工商户", "经营部", "工作室", "分公司",
            "分店", "直营店", "加盟店", "旗舰店", "专卖店", "自营店", "商行"
    };

    private static final Pattern STORE_PAREN_SUFFIX = Pattern.compile("\\([^()]{1,24}店\\)$");

    private static final Set<String> BARE_SHELL_NAMES = new HashSet<>(java.util.Arrays.asList(
            "特约商户", "商户", "扫呗", "收钱吧", "拉卡拉", "银联商务", "富友", "乐刷", "通联", "嘉联",
            "移卡", "付临门", "杉德", "随行付", "汇付天下", "易生", "联动优势", "钱方好近", "哆啦宝",
            "利楚扫呗", "微信支付", "支付宝", "财付通", "网联清算", "美团收银", "客如云", "二维火"
    ));

    /** 两轮电动车语境词：充电桩/换电品牌与之同现时归 城市交通/电动车充换电 而非 私家车/新能源充换电。 */
    private static final String[] TWO_WHEEL_WORDS = {
            "电动车", "电瓶车", "电动自行车", "两轮", "小电驴", "助力车", "电单车",
            "小绿人", "驴充充", "猛犸充电", "铁塔换电", "哈啰换电", "小哈换电",
            "雅迪", "爱玛", "台铃", "九号", "小牛", "绿源"
    };

    /** 网购充电宝的常见品牌/渠道词：出现时「充电宝」应归数码配件而非共享充电宝。 */
    private static final String[] PURCHASED_POWER_BANK_HINTS = {
            "绿联", "安克", "anker", "倍思", "品胜", "酷态科", "罗马仕", "小米", "华为", "移动电源"
    };

    /** 充换电类层 5/6 关键词：受两轮电动车语境二次分流。 */
    private static final Set<String> CHARGING_KEYWORDS = new HashSet<>(java.util.Arrays.asList(
            "特来电", "星星充电", "小桔充电", "云快充", "蔚来换电", "特斯拉超充", "充电桩", "充电站",
            "国家电网充电", "e充电", "南方电网充电", "顺易充", "快电", "蔚来能源", "Tesla Supercharger",
            "小鹏超充", "理想超充", "极氪能源", "华为液冷超充", "充电", "换电"
    ));

    private static final Set<String> YIELD_WORDS = new HashSet<>(java.util.Arrays.asList("收益", "分红", "派息", "结息", "利息"));

    /** 内部转账命中这些钱包/基金名且同时出现收益词时，应让位给层 7 收益分类。 */
    private static final Set<String> WALLET_YIELD_NAMES = new HashSet<>(java.util.Arrays.asList(
            "零钱通", "余额宝", "余利宝", "朝朝宝", "活期+", "活期富", "天天宝", "薪金宝", "现金宝",
            "龙钱宝", "招财宝", "小荷包", "蚂蚁财富", "腾讯理财通", "天天基金", "雪球基金", "蛋卷基金", "且慢"
    ));

    /** 宝类/钱包产品词（按长度优先提取，如「零钱通」优先于「零钱」）。 */
    private static final String[] WALLET_PRODUCT_HINTS = {
            "腾讯理财通", "理财通", "蚂蚁财富", "余额宝", "零钱通", "余利宝", "朝朝宝", "活期+", "活期富",
            "天天宝", "薪金宝", "现金宝", "龙钱宝", "招财宝", "小金库", "小荷包", "零钱"
    };

    /** 活期收益先截胡：钱包/宝类词 + 收益词（任意顺序，窗口限制在 120 字符内，避免跨行远距离误命中）。 */
    private static final Pattern WALLET_YIELD_PATTERN = Pattern.compile(
            "(?:余额宝|零钱通|余利宝|朝朝宝|活期\\+|活期富|天天宝|薪金宝|现金宝|龙钱宝|招财宝|理财通|小荷包|零钱|小金库)"
                    + "[\\s\\S]{0,120}?(?:收益|分红|派息|结息|利息)"
                    + "|(?:收益|分红|派息|结息|利息)[\\s\\S]{0,120}?"
                    + "(?:余额宝|零钱通|余利宝|朝朝宝|活期\\+|活期富|天天宝|薪金宝|现金宝|龙钱宝|招财宝|理财通|小荷包|零钱|小金库)");

    private static final String WALLET_SEP = "[\\s\\-–—_:：·]*";
    private static final String WALLET_TERM = "(?:余额宝|零钱通|余利宝|朝朝宝|活期\\+|活期富|天天宝|薪金宝|现金宝|龙钱宝|招财宝|理财通|小荷包|零钱|小金库)";

    /** 转入/充值到钱包：余额宝-单次转入、余额宝自动转入、笔笔攒、转入余额宝、零钱充值、银行卡转出到余额宝 … */
    private static final Pattern WALLET_IN_PATTERN = Pattern.compile(
            WALLET_TERM + WALLET_SEP + "(?:单次转入|自动转入|定时转入|工资转入|心愿转入|笔笔攒|转入|买入|充值|存入)"
                    + "|(?:转入|充值到?|充入|(?<!已)存入|转出到|提现到)" + WALLET_SEP + WALLET_TERM);

    /** 从钱包转出/提现：余额宝-快速转出、余额宝提现、零钱提现、余额宝转出到银行卡、转出余额宝 …（排除「提现到<钱包>」入账方向） */
    private static final Pattern WALLET_OUT_PATTERN = Pattern.compile(
            WALLET_TERM + WALLET_SEP + "(?:快速转出|普通转出|转出|提现|赎回|取出)"
                    + "|(?<![卡行户])(?<!账户)(?:快速转出|普通转出|转出|提现)(?!到)" + WALLET_SEP + WALLET_TERM);

    /** 外部资金「已转入零钱/零钱通」视为入账到账（仅在无银行卡/余额宝/本人等内部划转前缀时中和）。 */
    private static final Pattern EXTERNAL_WALLET_RECEIVED = Pattern.compile(
            "(?<!银行卡)(?<!余额宝)(?<!零钱通)(?<!本人)(?<!已从)已转入零钱通?");

    /** 钱包是否为转出方（如「余额宝转出到银行卡」「零钱提现」）；「银行卡转出到余额宝」不算转出。 */
    public static boolean isWalletTransferOutbound(String text) {
        if (text == null || text.trim().isEmpty()) return false;
        String normalized = normalize(text);
        return WALLET_OUT_PATTERN.matcher(normalized).find();
    }

    /** 信用账户还款：信用卡-还款、花呗自动还款、白条还款、抖音月付还款 … */
    private static final Pattern CREDIT_REPAY_PATTERN = Pattern.compile(
            "(?:信用卡|花呗|借呗|京东白条|白条|金条|抖音月付|美团月付|微粒贷|招联金融|马上消费|账单|分期)"
                    + WALLET_SEP + "(?:自动还款|主动还款|预约还款|关联还款|购汇还款|还款)");

    private static final String[] CREDIT_ACCOUNT_HINTS = {
            "京东白条", "抖音月付", "美团月付", "招联金融", "马上消费", "信用卡", "花呗", "借呗", "白条", "金条", "微粒贷"
    };

    private static final String[] CAR_CONTEXT_WORDS = {
            "汽车", "车衣", "车身", "车漆", "车窗", "挡风", "玻璃膜", "车膜", "行车记录仪"
    };

    private static final String[] BANK_INSURANCE_GUARD = {"保险", "保费", "寿险", "财险", "车险"};

    /** 进入规则引擎的文本长度上限：防止超长垃圾通知/聊天记录拖慢解析线程。 */
    static final int MAX_TEXT_LENGTH = 8000;

    /** 全角转半角 + 小写 + 去控制字符 + 压缩空白。 */
    public static String normalize(String raw) {
        if (raw == null) return "";
        if (raw.length() > MAX_TEXT_LENGTH) raw = raw.substring(0, MAX_TEXT_LENGTH);
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\u3000') {
                sb.append(' ');
                continue;
            }
            if (c >= '\uFF01' && c <= '\uFF5E') {
                c = (char) (c - 0xFEE0);
            }
            if (c == '\u2018' || c == '\u2019') {
                sb.append('\'');
                continue;
            }
            if (c < 0x20 || c == 0x7F) {
                sb.append(' ');
                continue;
            }
            sb.append(c);
        }
        String lower = sb.toString().toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        boolean lastSpace = false;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!lastSpace && out.length() > 0) out.append(' ');
                lastSpace = true;
            } else {
                out.append(c);
                lastSpace = false;
            }
        }
        return out.toString().trim();
    }

    /** 剥离聚合支付/收单机构干扰前后缀。输入需先经 {@link #normalize(String)}。 */
    public static String stripMerchantShells(String normalized) {
        if (normalized == null || normalized.isEmpty()) return "";
        String s = normalized.trim();
        boolean changed = true;
        while (changed && !s.isEmpty()) {
            changed = false;
            for (String prefix : SHELL_PREFIXES) {
                if (s.startsWith(prefix)) {
                    s = s.substring(prefix.length()).trim();
                    changed = true;
                    break;
                }
            }
        }
        changed = true;
        while (changed && !s.isEmpty()) {
            changed = false;
            for (String suffix : SHELL_SUFFIXES) {
                if (s.length() > suffix.length() && s.endsWith(suffix)) {
                    s = s.substring(0, s.length() - suffix.length()).trim();
                    changed = true;
                    break;
                }
            }
            if (!changed && STORE_PAREN_SUFFIX.matcher(s).find()) {
                s = STORE_PAREN_SUFFIX.matcher(s).replaceFirst("").trim();
                changed = true;
            }
        }
        return s;
    }

    /** 剥离收单壳子后的规范化商户名（用于跨入口共享记忆键与主体文本）。 */
    public static String canonicalMerchant(String rawMerchant) {
        if (rawMerchant == null || rawMerchant.trim().isEmpty()) return "";
        String normalized = normalize(rawMerchant.trim());
        String stripped = stripMerchantShells(normalized);
        return stripped.isEmpty() ? normalized : stripped;
    }

    /** 剥离壳子后是否已无可读主体（仅显示「收钱吧」「拉卡拉」「扫呗」等壳子）。 */
    public static boolean isShellOnly(String normalized) {
        if (normalized == null || normalized.trim().isEmpty()) return false;
        String stripped = stripMerchantShells(normalized);
        if (stripped.isEmpty()) return true;
        String[] tokens = normalized.split(" ");
        if (tokens.length > 0) {
            boolean allShell = true;
            for (String t : tokens) {
                if (t.isEmpty()) continue;
                if (!BARE_SHELL_NAMES.contains(t) && !BARE_SHELL_NAMES.contains(stripMerchantShells(t))) {
                    allShell = false;
                    break;
                }
            }
            if (allShell) return true;
        }
        return false;
    }

    private static String[] variants(String raw) {
        return variantsFromNormalized(normalize(raw));
    }

    /** 已归一化文本的变体构造：避免 matchFlow/matchYield 等热路径重复 normalize。 */
    private static String[] variantsFromNormalized(String n) {
        if (n == null || n.isEmpty()) return new String[]{""};
        String stripped = stripMerchantShells(n);
        if (stripped.isEmpty() || stripped.equals(n)) return new String[]{n};
        return new String[]{n, stripped};
    }

    // ===================== 词库编译与匹配 =====================

    private static final class CompiledGroup {
        final LocalAutoTrackRuleData.Group group;
        final String[] keywords;
        final String[] normalizedKeywords;

        CompiledGroup(LocalAutoTrackRuleData.Group group) {
            this.group = group;
            this.keywords = LocalAutoTrackRuleData.split(group.keywordsCsv);
            this.normalizedKeywords = new String[keywords.length];
            for (int i = 0; i < keywords.length; i++) {
                normalizedKeywords[i] = normalizeKeyword(keywords[i]);
            }
        }
    }

    private static final class Hit {
        final CompiledGroup group;
        final String keyword;
        final String normalizedKeyword;
        final int length;

        Hit(CompiledGroup group, String keyword, String normalizedKeyword) {
            this.group = group;
            this.keyword = keyword;
            this.normalizedKeyword = normalizedKeyword;
            this.length = keyword.length();
        }
    }

    private static final List<CompiledGroup> ALL_GROUPS = new ArrayList<>();
    private static final Map<Integer, List<CompiledGroup>> LAYER_GROUPS = new HashMap<>();
    private static final ConcurrentHashMap<String, Pattern> ASCII_PATTERNS = new ConcurrentHashMap<>();
    /** 层 3 银行词组：启动时预编译一次，避免每条通知热路径重新 split CSV。 */
    private static final String[][] BANK_GROUP_WORDS = compileBankGroupWords();

    private static String[][] compileBankGroupWords() {
        String[] bankGroups = LocalAutoTrackRuleData.L3_BANK_GROUPS_CSV.split(" \\| ");
        String[][] out = new String[bankGroups.length][];
        for (int i = 0; i < bankGroups.length; i++) {
            out[i] = LocalAutoTrackRuleData.split(bankGroups[i]);
        }
        return out;
    }

    static {
        for (LocalAutoTrackRuleData.Group g : LocalAutoTrackRuleData.GROUPS) {
            CompiledGroup cg = new CompiledGroup(g);
            ALL_GROUPS.add(cg);
            List<CompiledGroup> list = LAYER_GROUPS.get(g.layer);
            if (list == null) {
                list = new ArrayList<>();
                LAYER_GROUPS.put(g.layer, list);
            }
            list.add(cg);
        }
    }

    private static String normalizeKeyword(String kw) {
        return normalize(kw);
    }

    private static boolean isPureAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 0x7F) return false;
        }
        return true;
    }

    private static Pattern asciiPattern(String normalizedKeyword) {
        Pattern p = ASCII_PATTERNS.get(normalizedKeyword);
        if (p != null) return p;
        String[] parts = normalizedKeyword.trim().split("\\s+");
        StringBuilder re = new StringBuilder("(?<![a-z0-9])");
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) re.append("\\s*");
            re.append(Pattern.quote(parts[i]));
        }
        re.append("(?![a-z0-9])");
        p = Pattern.compile(re.toString());
        ASCII_PATTERNS.put(normalizedKeyword, p);
        return p;
    }

    private static boolean keywordMatches(String variant, String normalizedKeyword) {
        if (variant.isEmpty() || normalizedKeyword.isEmpty()) return false;
        if (isPureAscii(normalizedKeyword)) {
            return asciiPattern(normalizedKeyword).matcher(variant).find();
        }
        return variant.contains(normalizedKeyword);
    }

    private static boolean anyVariantMatches(String[] variants, String normalizedKeyword) {
        for (String v : variants) {
            if (keywordMatches(v, normalizedKeyword)) return true;
        }
        return false;
    }

    /**
     * 在指定层收集所有命中候选并按关键词长度降序排序（同长度保持词库顺序）。
     * 层 9 约束：长度小于 2 的词条不作为独立匹配词（如单字品牌「播」）。
     */
    private static List<Hit> findHits(int layer, String[] variants) {
        List<CompiledGroup> groups = LAYER_GROUPS.get(layer);
        if (groups == null) return Collections.emptyList();
        List<Hit> hits = new ArrayList<>();
        for (CompiledGroup g : groups) {
            for (int i = 0; i < g.keywords.length; i++) {
                String kw = g.keywords[i];
                String nkw = g.normalizedKeywords[i];
                if (kw.length() < 2 || nkw.length() < 2) continue;
                if (anyVariantMatches(variants, nkw)) {
                    hits.add(new Hit(g, kw, nkw));
                }
            }
        }
        Collections.sort(hits, new Comparator<Hit>() {
            @Override
            public int compare(Hit a, Hit b) {
                return Integer.compare(b.length, a.length);
            }
        });
        return hits;
    }

    /** 应用横跨同类目的消歧（如「贴膜」：车身/汽车语境归 私家车/洗车美容，否则 数码家居/手机电脑）。 */
    private static String[] resolveTarget(CompiledGroup g, String keyword, String normalizedText) {
        String[] target = resolveTargetRaw(g, keyword, normalizedText);
        // 全局负向词/上下文校验：CategoryTaxonomy.OVERRIDES 以预设分类树命名，先映射后再校验；
        // 不通过时返回空目标，调用方跳过该命中，继续匹配更具体的规则。
        String[] taxonomyKey = CategoryTreeMapper.map(0, target[0], target[1], null);
        if (taxonomyKey != null && !CategoryTaxonomy.allowsText(0, taxonomyKey[0], taxonomyKey[1], normalizedText, keyword)) {
            return new String[]{"", ""};
        }
        return target;
    }

    private static String[] resolveTargetRaw(CompiledGroup g, String keyword, String normalizedText) {
        String category = g.group.category();
        String sub = g.group.subCategory();
        // 两轮电动车充换电 vs 私家车新能源充换电：同一充电品牌/充电桩，带两轮语境时归 城市交通/电动车充换电。
        if (CHARGING_KEYWORDS.contains(keyword) && containsAny(normalizedText, TWO_WHEEL_WORDS)) {
            return new String[]{"城市交通", "电动车充换电"};
        }
        // 哈啰出行/哈啰单车/美团骑行是泛两轮品牌词：带充换电/电池词直接归电动车充换电，带两轮语境归共享电单车。
        if ("哈啰出行".equals(keyword) || "哈啰单车".equals(keyword) || "美团骑行".equals(keyword)) {
            if (containsAny(normalizedText, new String[]{"换电", "充电", "电瓶", "电池"})) {
                return new String[]{"城市交通", "电动车充换电"};
            }
            if (containsAny(normalizedText, TWO_WHEEL_WORDS)) {
                return new String[]{"城市交通", "共享电单车"};
            }
        }
        // 充电宝：网购品牌/移动电源语境归数码配件，否则归共享充电宝。
        if ("充电宝".equals(keyword) && containsAny(normalizedText, PURCHASED_POWER_BANK_HINTS)) {
            return new String[]{"数码家居", "影音外设"};
        }
        if ("贴膜".equals(keyword)) {
            if (containsAny(normalizedText, CAR_CONTEXT_WORDS)) {
                return new String[]{"私家车", "洗车美容"};
            }
            return new String[]{"数码家居", "手机电脑"};
        }
        // 易捷便利店：挂在石化加油站内时随加油归燃油，独立易捷便利店归商超/便利店。
        if ("易捷".equals(keyword) || "中石化易捷".equals(keyword)) {
            if (containsAny(normalizedText, new String[]{"中国石化", "中石化", "中国石油", "中石油", "石化", "加油站"})) {
                return new String[]{"私家车", "燃油加油"};
            }
            return new String[]{"商超日用", "便利店"};
        }
        // 酒店咖啡归现制咖啡，避免落到餐饮/中式正餐。
        if ("酒店咖啡".equals(keyword)) {
            return new String[]{"餐饮", "现制咖啡"};
        }
        // 运营商名 + 宽带语境优先归宽带固话，避免被同层更长的「中国联通」吞掉。
        if (("中国移动".equals(keyword) || "中国联通".equals(keyword)
                || "中国电信".equals(keyword) || "中国广电".equals(keyword))
                && normalizedText.contains("宽带")) {
            return new String[]{"通讯物流", "宽带固话"};
        }
        // 乘车码：页面带地铁/轨道/轻轨语境归地铁轨交，否则默认公交通用。
        if ("乘车码".equals(keyword) || "微信乘车码".equals(keyword) || "腾讯乘车码".equals(keyword)
                || "支付宝乘车码".equals(keyword)) {
            if (containsAny(normalizedText, new String[]{"地铁", "轨道交通", "轻轨", "有轨电车", "磁悬浮"})) {
                return new String[]{"城市交通", "地铁轨交"};
            }
            return new String[]{"城市交通", "公交轮渡"};
        }
        // 微信生活缴费：按页面里的电/水/气二次分流，未写明才归物业杂费。
        if ("微信生活缴费".equals(keyword) || "微信城市服务缴费".equals(keyword)) {
            if (containsAny(normalizedText, new String[]{"电费", "缴电", "电力", "国家电网", "网上国网"})) {
                return new String[]{"居住生活", "电费"};
            }
            if (containsAny(normalizedText, new String[]{"水费", "缴水", "自来水", "水务"})) {
                return new String[]{"居住生活", "水费饮水"};
            }
            if (containsAny(normalizedText, new String[]{"燃气", "煤气", "天然气", "暖气", "供暖"})) {
                return new String[]{"居住生活", "燃气供暖"};
            }
            return new String[]{category, sub};
        }
        return new String[]{category, sub};
    }

    private static boolean containsAny(String text, String[] words) {
        if (text == null || text.isEmpty()) return false;
        for (String w : words) {
            if (w != null && !w.isEmpty() && text.contains(w)) return true;
        }
        return false;
    }

    private static String combinedText(String[] variants) {
        if (variants.length == 1) return variants[0];
        return variants[0] + " " + variants[1];
    }

    // ===================== 公共查询 API =====================

    /** 已成交事实词：出现这些词时，营销/物流/状态类软屏蔽词不得否决真实账单。 */
    private static final String[] STRONG_PAYMENT_FACT_WORDS = {
            "支付成功", "付款成功", "交易成功", "订单支付成功", "消费成功", "付款完成", "支付完成",
            "实付", "实付款", "实付金额", "已支付", "已付款", "已付金额", "付款金额",
            "扣款成功", "扣费成功", "已扣款", "代扣成功",
            "收款成功", "已收款", "已收钱", "收款到账", "到账金额", "已到账", "入账成功",
            "退款成功", "退款到账", "退款金额", "已退款"
    };

    /** 强屏蔽词中的「硬阻断」：验证码、失败、风控、冻结、未成交/待付款等，任何情况下都必须拦截。 */
    private static final Set<String> HARD_BLOCK_WORDS = new HashSet<>(java.util.Arrays.asList(
            "验证码", "校验码", "动态密码", "随机码", "扣款失败", "交易失败", "支付失败", "付款失败",
            "密码错误", "超过限额", "交易受限", "交易取消", "撤单", "冲正失败", "账单已出", "出账通知",
            "逾期提醒", "余额不足", "预授权", "资金冻结", "额度冻结", "冻结合计", "取消预授权",
            "预授权解冻", "押金冻结", "订单取消", "订单关闭", "交易关闭", "待付款", "提醒付款",
            "退款申请中", "租借成功", "开始计费", "请你代付", "代付请求", "向你发起收款",
            "好友转账待收款", "待确认收款", "邀请你参与AA", "亲属卡额度修改", "亲属卡解绑"
    ));

    /** 层 1 强屏蔽词：即使出现在较长正文行中也必须整笔拦截（验证码、失败交易、冻结、未成交等）。 */
    private static final Set<String> STRONG_BLOCK_WORDS = new HashSet<>(java.util.Arrays.asList(
            "验证码", "校验码", "动态密码", "随机码", "扣款失败", "交易失败", "支付失败", "付款失败",
            "密码错误", "超过限额", "交易受限", "交易取消", "撤单", "冲正失败", "账单已出", "出账通知",
            "逾期提醒", "免密开通", "免密签约", "代扣签约", "余额不足", "预授权", "资金冻结", "额度冻结",
            "冻结合计", "取消预授权", "预授权解冻", "押金冻结", "订单取消", "订单关闭", "交易关闭",
            "待付款", "提醒付款", "退款申请中", "租借成功", "开始计费", "请你代付",
            "代付请求", "向你发起收款", "好友转账待收款", "待确认收款", "邀请你参与AA",
            "亲属卡额度修改", "亲属卡解绑", "已发货", "派送中", "正在派件", "已签收", "待取件",
            "取件码", "驿站入库", "菜鸟入库", "物流更新", "已揽收", "到达网点"
    ));

    /** 层 1 判定：短行（≤20 紧凑字符，即标题/独立状态行）按全部屏蔽词判定；长行（商品说明/聊天正文）仅按强屏蔽词判定。 */
    private static final int BLOCK_LINE_MAX_COMPACT = 20;

    private static boolean hasStrongPaymentFact(String rawText) {
        if (rawText == null || rawText.isEmpty()) return false;
        for (String fact : STRONG_PAYMENT_FACT_WORDS) {
            if (rawText.contains(fact)) return true;
        }
        return false;
    }

    private static String cleanBlockLine(String rawLine) {
        if (rawLine == null) return "";
        String s = rawLine.replace('\u00A0', ' ')
                .replaceAll("[\\u200B-\\u200F\\u2028-\\u202F\\uFEFF]", "")
                .trim()
                .replaceFirst("^[·•\\-—>＞›»\\s]+", "")
                .replaceFirst("[\\s>＞›»。．.!！]+$", "");
        return s.trim();
    }

    private static final String[] PAYMENT_SWITCH_COMPLETED_PHRASES = {
            "已自动更换支付方式", "已更换支付方式", "已自动切换支付方式", "已切换支付方式",
            "已自动更换付款方式", "已更换付款方式", "已自动切换付款方式", "已切换付款方式",
            "更换支付方式完成支付", "切换支付方式完成支付", "更换付款方式完成支付", "切换付款方式完成支付"
    };

    private static final String[] REAL_PAYMENT_FAILURE_WORDS = {
            "支付失败", "付款失败", "扣款失败", "交易失败", "请更换支付方式", "请切换支付方式", "请重新支付", "请重新付款"
    };

    /**
     * 判断「余额不足」是否仅作为“因余额不足已自动更换/切换支付方式并完成支付”的历史说明出现，
     * 避免把已成交账单误判为失败交易。
     */
    public static boolean isBalanceSwitchCompletedContext(String text) {
        if (text == null || text.isEmpty()) return false;
        String compact = text.replaceAll("\\s+", "");
        if (!compact.contains("余额不足")) return false;
        for (String fail : REAL_PAYMENT_FAILURE_WORDS) {
            if (compact.contains(fail)) return false;
        }
        for (String phrase : PAYMENT_SWITCH_COMPLETED_PHRASES) {
            if (compact.contains(phrase)) return true;
        }
        return false;
    }

    private static Hit findBlockHit(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        boolean paidFact = hasStrongPaymentFact(text);
        String trimmed = text.trim();
        String[] lines = trimmed.split("\\r?\\n");
        String[] cleanedLines = new String[lines.length];
        for (int i = 0; i < lines.length; i++) {
            cleanedLines[i] = cleanBlockLine(lines[i]);
        }
        boolean refundFact = text.contains("退款成功") || text.contains("退款到账")
                || text.contains("已退款") || text.contains("撤单退款");
        for (int i = 0; i < cleanedLines.length; i++) {
            String cleaned = cleanedLines[i];
            if (cleaned.isEmpty()) continue;
            String compact = cleaned.replace(" ", "");
            boolean shortLine = compact.length() <= BLOCK_LINE_MAX_COMPACT;
            String pairedWithNext = (i + 1 < cleanedLines.length && !cleanedLines[i + 1].isEmpty())
                    ? cleaned + cleanedLines[i + 1]
                    : cleaned;
            List<Hit> hits = findHits(1, variants(cleaned));
            for (Hit h : hits) {
                if (h.keyword.length() < 2) continue;
                if (!(shortLine || STRONG_BLOCK_WORDS.contains(h.keyword))) continue;
                // 退款完成态页面常伴随「交易关闭/订单关闭/撤单」，不得拦截真实退款。
                if (refundFact && ("交易关闭".equals(h.keyword) || "订单关闭".equals(h.keyword) || "撤单".equals(h.keyword))) {
                    continue;
                }
                // 真实成交页上因「余额不足」已自动更换/切换支付方式完成支付的说明不拦截；兼容 OCR 两行折行。
                if (paidFact && "余额不足".equals(h.keyword)
                        && (isBalanceSwitchCompletedContext(cleaned) || isBalanceSwitchCompletedContext(pairedWithNext))) {
                    continue;
                }
                // 真实成交页上的营销/物流/签约状态词不再误杀；验证码/失败/冻结等硬阻断仍然生效。
                if (paidFact && !HARD_BLOCK_WORDS.contains(h.keyword)) continue;
                return h;
            }
            // 防 OCR 断字空格绕过硬屏蔽词（如「验 证 码」「支 付 失 败」）。
            if (!compact.equals(cleaned)) {
                List<Hit> compactHits = findHits(1, new String[]{compact});
                for (Hit h : compactHits) {
                    if (h.keyword.length() < 2 || !HARD_BLOCK_WORDS.contains(h.keyword)) continue;
                    if (refundFact && ("交易关闭".equals(h.keyword) || "订单关闭".equals(h.keyword) || "撤单".equals(h.keyword))) {
                        continue;
                    }
                    if (paidFact && "余额不足".equals(h.keyword)
                            && (isBalanceSwitchCompletedContext(cleaned) || isBalanceSwitchCompletedContext(pairedWithNext))) {
                        continue;
                    }
                    return h;
                }
            }
        }
        return null;
    }

    /** 判断关键词是否属于不可被用户分类规则覆盖的层 1 硬阻断词。 */
    public static boolean isHardBlockWord(String keyword) {
        return keyword != null && HARD_BLOCK_WORDS.contains(keyword);
    }

    /** 层 1：返回命中的绝对屏蔽词（最长优先），未命中返回 null。 */
    public static String matchBlockWord(String text) {
        Hit hit = findBlockHit(text);
        return hit == null ? null : hit.keyword;
    }

    /** 层 1：返回命中的屏蔽规则（含 groupId / 关键词），未命中返回 null。 */
    public static Match matchBlock(String text) {
        Hit hit = findBlockHit(text);
        if (hit == null) return null;
        return new Match(1, 0, "", "", hit.keyword, hit.group.group.id, hit.group.group.label);
    }

    /** 层 2 前置：活期收益先截胡（先于内部转账，防止「余额宝收益」被当成转入转出）。 */
    public static Match matchYield(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String normalized = normalize(text);
        if (!WALLET_YIELD_PATTERN.matcher(normalized).find()) return null;
        return new Match(2, 1, "理财收益", "基金理财收益", findWalletHintNormalized(normalized),
                "L2-YIELD", "活期收益先截胡");
    }

    /** 提取文本命中的宝类/钱包产品名（长度优先），未命中返回空串。 */
    public static String findWalletHint(String text) {
        if (text == null || text.isEmpty()) return "";
        return findWalletHintNormalized(normalize(text));
    }

    private static String findWalletHintNormalized(String normalized) {
        if (normalized == null || normalized.isEmpty()) return "";
        String best = "";
        for (String w : WALLET_PRODUCT_HINTS) {
            String nw = normalize(w);
            if (nw.length() >= 2 && normalized.contains(nw) && nw.length() > best.length()) {
                best = w;
            }
        }
        return best;
    }

    /** 提取文本命中的信用账户名（信用卡/花呗/白条…），未命中返回空串。 */
    public static String findCreditAccountHint(String text) {
        if (text == null || text.isEmpty()) return "";
        String normalized = normalize(text);
        String best = "";
        for (String w : CREDIT_ACCOUNT_HINTS) {
            String nw = normalize(w);
            if (nw.length() >= 2 && normalized.contains(nw) && nw.length() > best.length()) {
                best = w;
            }
        }
        return best;
    }

    /** 层 2：非消费资金流转与特殊往来判定；未命中返回 null。 */
    public static Result matchFlow(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String normalized = normalize(text);
        // 「已存入零钱/零钱通」与无内部划转前缀的「已转入零钱/零钱通」均视为收款到账，避免误判 L2-WALLET-IN。
        normalized = normalized.replace("已存入零钱通", "已到账").replace("已存入零钱", "已到账");
        normalized = EXTERNAL_WALLET_RECEIVED.matcher(normalized).replaceAll("已到账");
        String[] variants = variantsFromNormalized(normalized);
        String joined = combinedText(variants);

        // 收益词优先：收益类文本不当作内部转账/充值，交由 matchYield / 层 7 收口。
        if (WALLET_YIELD_PATTERN.matcher(normalized).find()) return null;

        // 宝类/钱包双向划转（忽略金额正负号，支持「余额宝-单次转入」「余额宝笔笔攒」等拼接写法）。
        boolean walletIn = WALLET_IN_PATTERN.matcher(normalized).find();
        boolean walletOut = WALLET_OUT_PATTERN.matcher(normalized).find();
        if (walletIn || walletOut) {
            String walletHint = findWalletHintNormalized(normalized);
            String keyword = walletHint.isEmpty() ? (walletIn ? "转入" : "转出") : walletHint;
            boolean genericWallet = "零钱".equals(walletHint) || walletHint.isEmpty();
            String sub = genericWallet ? "提现充值" : "余额宝零钱通";
            return new Result(Kind.TRANSFER, 2, 2, "内部转账", sub, keyword,
                    "L2-WALLET-" + (walletIn ? "IN" : "OUT"),
                    walletIn ? "银行卡→钱包/宝类转入" : "钱包/宝类→银行卡转出提现",
                    "", true, true, false, false,
                    "内部转账/投资流转，不计入收支");
        }

        // 信用账户还款（支持「信用卡-还款」「花呗 自动还款」等连字符/空格写法）。
        if (CREDIT_REPAY_PATTERN.matcher(normalized).find()) {
            String hint = findCreditAccountHint(normalized);
            boolean huabeiFamily = "花呗".equals(hint) || "借呗".equals(hint) || "京东白条".equals(hint)
                    || "白条".equals(hint) || "金条".equals(hint) || "抖音月付".equals(hint)
                    || "美团月付".equals(hint) || "微粒贷".equals(hint) || "招联金融".equals(hint)
                    || "马上消费".equals(hint);
            String sub = huabeiFamily ? "花呗白条月付" : "信用卡还款";
            return new Result(Kind.REPAYMENT, 2, 2, "信用还款", sub,
                    hint.isEmpty() ? "还款" : hint,
                    "L2-CREDIT-REPAY", "信用账单/贷款还款",
                    "还款", true, true, false, false,
                    "信用账单/贷款还款，不计入支出");
        }

        List<Hit> hits = findHits(2, variants);
        for (Hit h : hits) {
            String keyword = h.keyword;
            // 「提现手续费」是费用不是转账；「充值到账」不是充值到零钱。
            if ("提现".equals(keyword) && joined.contains("提现手续费")) continue;
            if ("充值到".equals(keyword) && joined.contains("充值到账")) continue;
            // 店铺/平台/商家保证金是经营成本，不是个人押金往来；放行给层 6 的「办公垫付经营」。
            if ("保证金".equals(keyword) && (joined.contains("店铺保证金") || joined.contains("平台保证金")
                    || joined.contains("商家保证金"))) continue;
            // 钱包名 + 收益词应归层 7 的收益分类，不当作内部转账。
            if (WALLET_YIELD_NAMES.contains(keyword) && containsAny(joined, new String[]{"收益", "分红", "派息", "结息", "利息"})) {
                continue;
            }
            LocalAutoTrackRuleData.Group g = h.group.group;
            String category = g.category();
            String sub = g.subCategory();
            if (g.kind == LocalAutoTrackRuleData.KIND_TRANSFER) {
                return new Result(Kind.TRANSFER, 2, 2, category, sub, keyword,
                        g.id, g.label, "", true, true, false, false,
                        "内部转账/投资流转，不计入收支");
            }
            if (g.kind == LocalAutoTrackRuleData.KIND_REPAYMENT) {
                return new Result(Kind.REPAYMENT, 2, 2, category, sub, keyword,
                        g.id, g.label, "还款", true, true, false, false,
                        "信用账单/贷款还款，不计入支出");
            }
            if (g.kind == LocalAutoTrackRuleData.KIND_REFUND) {
                return new Result(Kind.REFUND, 2, 0, category, sub, keyword,
                        g.id, g.label, "退款冲正", true, true, true, false,
                        "退款冲正：抵扣原支出，严禁记为收入");
            }
            if (g.kind == LocalAutoTrackRuleData.KIND_SPECIAL) {
                boolean familyCard = g.tag != null && g.tag.contains("亲属卡");
                return new Result(Kind.SPECIAL, 2, 0, category, sub, keyword,
                        g.id, g.label, g.tag, !familyCard, !familyCard, true, false,
                        g.tag == null || g.tag.isEmpty() ? "特殊往来，待核算" : g.tag);
            }
        }
        return null;
    }

    /**
     * 层 4：超级平台精准拆解（美团/京东/阿里/腾讯/字节/苹果华为小米/运营商积分商城）。
     * 必须排在普通商户规则之前。结果严格输出标准分类树「一级分类/二级分类」。
     *
     * @param expenseTree 兼容保留参数（规则包始终以标准分类树为准）
     */
    public static Match matchPriority4(String text, int type, Map<String, List<String>> expenseTree) {
        if (text == null || text.trim().isEmpty() || type == 1 || type == 2) return null;
        String[] variants = variants(text);
        String normalized = combinedText(variants);
        for (Hit h : findHits(4, variants)) {
            String[] target = resolveTarget(h.group, h.keyword, normalized);
            if (!validStandardTarget(STANDARD_EXPENSE_TREE, target[0], target[1])) continue;
            return new Match(4, 0, target[0], target[1],
                    h.keyword, h.group.group.id, h.group.group.label);
        }
        return null;
    }

    /**
     * 层 5：高频撞车与跨类目消歧铁律。必须排在层 6 以及旧版通用内置品牌规则之前。
     * 层 5 的「个税退税/汇算清缴退税」属于收入例外（type=1 返回）。
     *
     * @param expenseTree 兼容保留参数（规则包始终以标准分类树为准）
     * @param incomeTree  兼容保留参数（规则包始终以标准分类树为准）
     */
    public static Match matchLayer5(String text, int type,
                                    Map<String, List<String>> expenseTree,
                                    Map<String, List<String>> incomeTree) {
        if (text == null || text.trim().isEmpty() || type == 2) return null;
        String[] variants = variants(text);
        String normalized = combinedText(variants);
        for (Hit h : findHits(5, variants)) {
            LocalAutoTrackRuleData.Group g = h.group.group;
            // 易捷位于石化加油站内时随加油归类（交由后续燃油规则/旧品牌规则处理），只有独立易捷便利店才走商超。
            if ("易捷".equals(h.keyword)
                    && containsAny(normalized, new String[]{"中国石化", "中石化", "中国石油", "中石油", "加油站"})) {
                continue;
            }
            if (g.kind == LocalAutoTrackRuleData.KIND_INCOME) {
                if (!validStandardTarget(STANDARD_INCOME_TREE, g.category(), g.subCategory())) continue;
                // 支出方向页面出现「个税退税」等退税词时，应纠正为收入分类。
                return new Match(5, 1, g.category(), g.subCategory(), h.keyword, g.id, g.label);
            }
            if (type == 1) continue;
            String[] target = resolveTarget(h.group, h.keyword, normalized);
            if (!validStandardTarget(STANDARD_EXPENSE_TREE, target[0], target[1])) continue;
            return new Match(5, 0, target[0], target[1], h.keyword, g.id, g.label);
        }
        return null;
    }

    /**
     * 层 6（31 大生活场景支出）→ 层 8.1 综合平台兜底。
     * 在旧版 DefaultCategoryRules 未命中或未给出二级分类时使用；收入方向走层 7。
     *
     * @param expenseTree 兼容保留参数（规则包始终以标准分类树为准）
     * @param incomeTree  兼容保留参数（规则包始终以标准分类树为准）
     */
    public static Match matchLayer6OrFallback(String text, int type,
                                              Map<String, List<String>> expenseTree,
                                              Map<String, List<String>> incomeTree) {
        Match main = matchMainCategory(text, type, expenseTree, incomeTree);
        if (main != null) return main;
        return matchPlatformFallback(text, type, expenseTree, incomeTree);
    }

    /**
     * 主场景分类：支出走层 6（31 大生活场景），收入走层 7（收入与正向资金）。
     * 不含层 8 综合平台兜底，便于调用方在层 6 与层 8 之间插入旧版内置品牌规则作为补充。
     */
    public static Match matchMainCategory(String text, int type,
                                          Map<String, List<String>> expenseTree,
                                          Map<String, List<String>> incomeTree) {
        if (text == null || text.trim().isEmpty()) return null;
        String[] variants = variants(text);
        String normalized = combinedText(variants);

        if (type == 1) return matchIncomeLayer7(variants);
        if (type == 2) return null;

        // 层 6：31 大生活场景支出关键词
        for (Hit h : findHits(6, variants)) {
            String[] target = resolveTarget(h.group, h.keyword, normalized);
            if (!validStandardTarget(STANDARD_EXPENSE_TREE, target[0], target[1])) continue;
            return new Match(6, 0, target[0], target[1],
                    h.keyword, h.group.group.id, h.group.group.label);
        }
        return null;
    }

    /** 层 8.1：综合平台兜底（仅当 1-7 均未命中时）。 */
    public static Match matchPlatformFallback(String text, int type,
                                              Map<String, List<String>> expenseTree,
                                              Map<String, List<String>> incomeTree) {
        if (text == null || text.trim().isEmpty() || type != 0) return null;
        String[] variants = variants(text);
        String normalized = combinedText(variants);
        for (Hit h : findHits(8, variants)) {
            String[] target = resolveTarget(h.group, h.keyword, normalized);
            if (!validStandardTarget(STANDARD_EXPENSE_TREE, target[0], target[1])) continue;
            return new Match(8, 0, target[0], target[1],
                    h.keyword, h.group.group.id, h.group.group.label);
        }
        return null;
    }

    /** 层 5 → 层 6 → 层 8 兜底（支出）或层 7（收入）的连续匹配。 */
    public static Match matchLower(String text, int type,
                                   Map<String, List<String>> expenseTree,
                                   Map<String, List<String>> incomeTree) {
        Match layer5 = matchLayer5(text, type, expenseTree, incomeTree);
        if (layer5 != null) return layer5;
        return matchLayer6OrFallback(text, type, expenseTree, incomeTree);
    }

    private static Match matchIncomeLayer7(String[] variants) {
        for (Hit h : findHits(7, variants)) {
            LocalAutoTrackRuleData.Group g = h.group.group;
            if (!validStandardTarget(STANDARD_INCOME_TREE, g.category(), g.subCategory())) continue;
            return new Match(7, 1, g.category(), g.subCategory(),
                    h.keyword, g.id, g.label);
        }
        return null;
    }

    /**
     * 完整短路判定（层 0 → 层 8）。
     *
     * @param rawText    待判定文本
     * @param typeHint   解析出的收支方向：0 支出，1 收入，2 转账
     * @param amount     金额（用于层 8 启发式与静默策略）
     * @param timeMillis 交易时间戳（用于层 8 时段启发式）
     * @return 命中结果；收入方向且未命中任何收入词时返回 null（由调用方沿用「其他收入」兜底）
     */
    public static Result evaluate(String rawText, int typeHint, double amount, long timeMillis) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return typeHint == 0 ? heuristicFallback(amount, timeMillis, false) : null;
        }
        String normalized = normalize(rawText);
        String[] variants = variants(rawText);
        String joined = combinedText(variants);

        // 层 1：绝对屏蔽（与 matchBlockWord 共用成交事实词门控，避免真实支付页被营销/物流词误杀）
        Hit blockHit = findBlockHit(rawText);
        if (blockHit != null) {
            return new Result(Kind.BLOCK, 1, typeHint, "", "", blockHit.keyword,
                    blockHit.group.group.id, blockHit.group.group.label, "", false, false, false, false,
                    "命中绝对屏蔽词：" + blockHit.keyword);
        }

        // 优先级 1：活期收益先截胡（先于内部转账，且不受金额正负号影响）
        Match yield = matchYield(rawText);
        if (yield != null) {
            return new Result(Kind.INCOME, 2, 1, yield.category, yield.subCategory, yield.keyword,
                    yield.groupId, yield.groupLabel, "", false, false, true, false,
                    "活期收益优先归类：" + yield.keyword);
        }

        // 层 2：非消费资金流转与特殊往来
        Result flow = matchFlow(rawText);
        if (flow != null) return flow;

        boolean shellOnly = isShellOnly(normalized);
        if (shellOnly) {
            // 层 0：剥离壳子后主体为空，不得按壳子乱分类，直接移交层 8 启发式。
            return typeHint == 1 ? null : heuristicFallback(amount, timeMillis, false);
        }

        if (typeHint == 1) {
            Match income = matchIncomeLayer7(variants);
            return income == null ? null : toIncomeResult(income, amount);
        }
        if (typeHint == 2) return null;

        // 层 4
        for (Hit h : findHits(4, variants)) {
            String[] target = resolveTarget(h.group, h.keyword, joined);
            if (target[0] == null || target[0].isEmpty()) continue;
            return toCategoryResult(4, target[0], target[1], h, amount);
        }
        // 层 5
        for (Hit h : findHits(5, variants)) {
            LocalAutoTrackRuleData.Group g = h.group.group;
            if (g.kind == LocalAutoTrackRuleData.KIND_INCOME) {
                return new Result(Kind.INCOME, 5, 1, g.category(), g.subCategory(), h.keyword,
                        g.id, g.label, "", false, false, false, false, "收入关键词：" + h.keyword);
            }
            String[] target = resolveTarget(h.group, h.keyword, joined);
            if (target[0] == null || target[0].isEmpty()) continue;
            return toCategoryResult(5, target[0], target[1], h, amount);
        }
        // 层 6
        for (Hit h : findHits(6, variants)) {
            String[] target = resolveTarget(h.group, h.keyword, joined);
            if (target[0] == null || target[0].isEmpty()) continue;
            return toCategoryResult(6, target[0], target[1], h, amount);
        }
        // 层 8.1 平台兜底
        for (Hit h : findHits(8, variants)) {
            String[] target = resolveTarget(h.group, h.keyword, joined);
            if (target[0] == null || target[0].isEmpty()) continue;
            return new Result(Kind.PLATFORM_FALLBACK, 8, 0, target[0], target[1], h.keyword,
                    h.group.group.id, h.group.group.label, "", false, false, true, false,
                    "综合平台兜底，建议弹窗确认");
        }
        // 层 8.2 个人码启发式
        return heuristicFallback(amount, timeMillis, false);
    }

    private static Result toCategoryResult(int layer, String category, String sub, Hit h, double amount) {
        if (PENDING_CATEGORY.equals(category)) {
            return new Result(Kind.UNCONFIRMED, layer, 0, category, sub, h.keyword,
                    h.group.group.id, h.group.group.label, "", false, false, true, false,
                    "兜底待确认分类，必须弹窗确认：" + h.keyword);
        }
        boolean silent = isSilentEligible(layer, category, sub, amount);
        return new Result(Kind.CATEGORY, layer, 0, category, sub, h.keyword,
                h.group.group.id, h.group.group.label, "", false, false, !silent, silent,
                "命中：" + h.keyword);
    }

    private static Result toIncomeResult(Match m, double amount) {
        boolean silent = isSilentEligible(m.layer, m.category, m.subCategory, amount);
        return new Result(Kind.INCOME, m.layer, 1, m.category, m.subCategory, m.keyword,
                m.groupId, m.groupLabel, "", false, false, !silent, silent, "收入关键词：" + m.keyword);
    }

    /**
     * 层 8.3 静默入账 vs 弹窗确认分流策略。
     * 仅作为策略标记返回，不改变现有自动记账确认窗流程。
     */
    public static boolean isSilentEligible(int layer, String category, String subCategory, double amount) {
        if (amount >= LARGE_AMOUNT) return false;
        if (category == null || PENDING_CATEGORY.equals(category)) return false;
        if (layer == 4) return true;
        if ("城市交通".equals(category)) {
            return "地铁轨交".equals(subCategory) || "公交轮渡".equals(subCategory)
                    || "共享单车".equals(subCategory) || "共享电单车".equals(subCategory)
                    || "网约出租车".equals(subCategory);
        }
        if ("私家车".equals(category)) {
            return "燃油加油".equals(subCategory) || "新能源充换电".equals(subCategory)
                    || "停车费".equals(subCategory) || "高速ETC".equals(subCategory);
        }
        if ("居住生活".equals(category)) {
            return "电费".equals(subCategory) || "水费饮水".equals(subCategory) || "燃气供暖".equals(subCategory);
        }
        if ("通讯物流".equals(category)) {
            return "手机话费".equals(subCategory) || "宽带固话".equals(subCategory);
        }
        if ("数字游戏".equals(category)) {
            return "影音音乐会员".equals(subCategory) || "效率云盘软件".equals(subCategory)
                    || "AI与云服务".equals(subCategory);
        }
        if ("餐饮".equals(category)) {
            return "早餐早点".equals(subCategory) || "快餐食堂".equals(subCategory)
                    || "粉面饺子".equals(subCategory) || "洋快餐披萨".equals(subCategory)
                    || "现制咖啡".equals(subCategory) || "奶茶茶饮".equals(subCategory)
                    || "烘焙蛋糕".equals(subCategory);
        }
        if ("工资薪金".equals(category)) return true;
        if ("理财收益".equals(category)) {
            return "存款结息".equals(subCategory) || "基金理财收益".equals(subCategory)
                    || "股息分红".equals(subCategory);
        }
        return false;
    }

    // ===================== 层 8.2 个人收款码启发式 =====================

    /**
     * 层 8：无特征个人收款码 / 壳子商户的启发式兜底。
     *
     * @param monthlyRecurringTransfer 是否满足「金额&gt;=500 且每月固定日期转给同一自然人」
     */
    public static Result heuristicFallback(double amount, long timeMillis, boolean monthlyRecurringTransfer) {
        int minutes = minuteOfDay(timeMillis);
        boolean breakfastWindow = minutes >= 360 && minutes <= 570; // 06:00-09:30
        boolean lunchWindow = minutes >= 660 && minutes <= 840;     // 11:00-14:00
        boolean dinnerWindow = minutes >= 1020 && minutes <= 1230;  // 17:00-20:30

        if (amount > 0 && amount <= 15.0d && breakfastWindow) {
            return new Result(Kind.UNCONFIRMED, 8, 0, PENDING_CATEGORY, PENDING_SUB, "",
                    "L8-HEUR-1", "个人码早餐时段启发式", "", false, false, true, false,
                    "饭点小额，候选「餐饮/早餐早点」不再默认选中，归入「兜底待确认/待确认支出」，请手动确认");
        }
        if (amount > 0 && amount <= 40.0d && (lunchWindow || dinnerWindow)) {
            return new Result(Kind.UNCONFIRMED, 8, 0, PENDING_CATEGORY, PENDING_SUB, "",
                    "L8-HEUR-2", "个人码饭点启发式", "", false, false, true, false,
                    "饭点小额，候选「餐饮/中式正餐」不再默认选中，归入「兜底待确认/待确认支出」，请手动确认");
        }
        boolean mealTime = breakfastWindow || lunchWindow || dinnerWindow;
        if (amount > 0 && amount <= 12.0d && isWholeYuan(amount) && !mealTime) {
            return new Result(Kind.UNCONFIRMED, 8, 0, PENDING_CATEGORY, PENDING_SUB, "",
                    "L8-HEUR-3", "整元小额非饭点启发式", "", false, false, true, false,
                    "候选：城市交通/零食卤味/便利店，归入「兜底待确认/待确认支出」，请手动确认");
        }
        if (amount >= LARGE_AMOUNT && monthlyRecurringTransfer) {
            return new Result(Kind.UNCONFIRMED, 8, 0, PENDING_CATEGORY, PENDING_SUB, "",
                    "L8-HEUR-4", "每月固定大额转账启发式", "", false, false, true, false,
                    "大额每月固定转账，候选「居住生活/房租中介」但归入「兜底待确认/待确认支出」，请确认并建议加入个人精确规则");
        }
        return new Result(Kind.UNCONFIRMED, 8, 0, PENDING_CATEGORY, PENDING_SUB, "",
                "L8-HEUR-5", "纯个人收款码兜底", "", false, false, true, false,
                "未匹配到明确行业特征，归入「兜底待确认/待确认支出」，请手动确认一次以训练本地记忆");
    }

    private static boolean isWholeYuan(double amount) {
        return Math.abs(amount - Math.rint(amount)) < 0.0001d;
    }

    private static int minuteOfDay(long timeMillis) {
        if (timeMillis <= 0) return -1;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(timeMillis);
        return cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE);
    }

    // ===================== 层 3：账户与支付方式画像 =====================

    /** 层 3：识别文本中的信用卡/储蓄卡特征词、银行、第三方钱包与专项卡券账户。 */
    public static AccountProfile matchAccountProfile(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) return new AccountProfile("", "", "", "", "", "");
        String[] variants = new String[]{normalized};

        String credit = firstMatch(LocalAutoTrackRuleData.L3_CREDIT_FEATURES, variants);
        String debit = firstMatch(LocalAutoTrackRuleData.L3_DEBIT_FEATURES, variants);

        String bankKeyword = "";
        String bankCanonical = "";
        String[][] bankGroupWords = BANK_GROUP_WORDS;
        String bestBank = null;
        int bestLen = -1;
        String bestCanonical = "";
        for (String[] words : bankGroupWords) {
            if (words.length == 0) continue;
            String canonical = words[0];
            for (String w : words) {
                if (w.length() < 2) continue;
                if (containsKeywordInVariants(variants, normalizeKeyword(w)) && w.length() > bestLen) {
                    if ("平安".equals(w) && !normalized.contains("平安银行")
                            && containsAny(normalized, BANK_INSURANCE_GUARD)) {
                        continue;
                    }
                    bestBank = w;
                    bestLen = w.length();
                    bestCanonical = canonical;
                }
            }
        }
        if (bestBank != null) {
            bankKeyword = bestBank;
            bankCanonical = bestCanonical;
        }

        String wallet = firstMatch(LocalAutoTrackRuleData.L3_WALLETS, variants);
        String voucher = firstMatch(LocalAutoTrackRuleData.L3_VOUCHERS, variants);
        return new AccountProfile(credit, debit, bankKeyword, bankCanonical, wallet, voucher);
    }

    private static String firstMatch(String[] keywords, String[] variants) {
        String best = "";
        int bestLen = -1;
        for (String w : keywords) {
            if (w == null || w.length() < 2) continue;
            if (containsKeywordInVariants(variants, normalizeKeyword(w)) && w.length() > bestLen) {
                best = w;
                bestLen = w.length();
            }
        }
        return best;
    }

    private static boolean containsKeywordInVariants(String[] variants, String normalizedKeyword) {
        for (String v : variants) {
            if (keywordMatches(v, normalizedKeyword)) return true;
        }
        return false;
    }

    /** 是否为纯 ASCII 词条（供测试校验词边界策略）。 */
    static boolean hasAsciiKeyword(String keyword) {
        return keyword != null && !keyword.isEmpty() && isPureAscii(normalizeKeyword(keyword));
    }

    /** 规范化后的全部词条快照（测试用：验证词库完整性与单字约束）。 */
    static List<String> allKeywordsSnapshot() {
        List<String> list = new ArrayList<>();
        for (CompiledGroup g : ALL_GROUPS) {
            for (String kw : g.keywords) {
                if (!list.contains(kw)) list.add(kw);
            }
        }
        for (String[] arr : new String[][]{
                LocalAutoTrackRuleData.L3_CREDIT_FEATURES, LocalAutoTrackRuleData.L3_DEBIT_FEATURES,
                LocalAutoTrackRuleData.L3_STATE_BANKS, LocalAutoTrackRuleData.L3_JOINT_BANKS,
                LocalAutoTrackRuleData.L3_CITY_FOREIGN_BANKS, LocalAutoTrackRuleData.L3_WALLETS,
                LocalAutoTrackRuleData.L3_VOUCHERS}) {
            for (String kw : arr) {
                if (!list.contains(kw)) list.add(kw);
            }
        }
        return list;
    }

    /** 各组统计（测试用）。 */
    static int groupCountAtLayer(int layer) {
        List<CompiledGroup> list = LAYER_GROUPS.get(layer);
        return list == null ? 0 : list.size();
    }

    private LocalAutoTrackRulePack() {}
}