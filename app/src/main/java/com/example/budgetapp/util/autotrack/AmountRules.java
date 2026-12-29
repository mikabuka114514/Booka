package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 金额识别规则。
 *
 * <p>所有正则均逐字抄录自反编译报告中标「已确认」的原文，不改写。出处见各常量的注释。</p>
 *
 * <p>金额字符串统一经 {@link #clean(String)} 清洗，对应附件4
 * {@code com.wangc.bill.auto.action.c.a(Ljava/lang/String;)Ljava/lang/String;} 的链式 replace
 * （字节码已核对：依次剥离 ￥、¥、半角逗号、全角逗号、元）。</p>
 */
public final class AmountRules {

    // ==================== 金额正则（原文抄录） ====================

    /**
     * 带正负号/货币符号的金额。
     * 出处：附件1 base1_report.md R1，classes3.dex {@code Lyh/c} {@code <clinit>}。
     */
    public static final Pattern SYMBOL_AMOUNT =
            Pattern.compile("(?<!\\d)[\\-+一长¥￥$][\\s长¥￥$]*(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)");

    /**
     * 「数字+元」形式。
     * 出处：附件1 R1，{@code Lyh/c} {@code <clinit>}。
     */
    public static final Pattern YUAN_AMOUNT =
            Pattern.compile("(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)\\s*元");

    /**
     * 仅货币符号前缀的金额（{@code Lyh/c.A}）。
     * 出处：附件1 R1，{@code Lyh/c.A(Ljava/lang/String;)Ljava/lang/String;}。
     */
    public static final Pattern CURRENCY_AMOUNT =
            Pattern.compile("(?<!\\d)[¥￥$]\\s*(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)");

    /**
     * 标签级金额：标签词后 0-12 个字符内出现数字。
     * 出处：附件1 R14，{@code AutoBookkeepingAccessibilityService.y4(Ljava/lang/String;)Z}。
     */
    public static final Pattern LABEL_AMOUNT =
            Pattern.compile("(?:实付款|实际支付|合计|总计|应付|实付|付款金额|支付金额|消费金额|订单金额|金额)[^\\n]{0,12}\\d{1,7}(?:[,，]\\d{3})*(?:\\.\\d{1,2})?");

    /**
     * 行级金额：整行只有正负号+金额（可带货币符号与「元」）。
     * 出处：附件1 R14，{@code AutoBookkeepingAccessibilityService.y4}。
     */
    public static final Pattern LINE_AMOUNT =
            Pattern.compile("(?m)^\\s*[-−+]\\s*(?:[¥￥]\\s*)?\\d{1,7}(?:[,，]\\d{3})*(?:\\.\\d{1,2})?\\s*(?:元)?\\s*$");

    /**
     * 带正负号与可选货币符号与「元」的宽松金额。
     * 出处：附件1 R11，{@code vh/n} {@code <clinit>}。
     */
    public static final Pattern LOOSE_AMOUNT =
            Pattern.compile("[+＋\\-－−]?\\s*[¥￥]?\\s*(\\d{1,7}(?:,\\d{3})*(?:\\.\\d{1,2})?)\\s*(?:元)?");

    /**
     * 中文数字金额（含 元/块/圆/￥/¥、角/毛、分、万/千）。
     * 出处：附件4 base4_report.md B4-0e，{@code com.wangc.bill.recognize.a} {@code <clinit>}。
     */
    public static final Pattern CN_AMOUNT_WITH_UNIT = Pattern.compile(
            "(?<![.。0-9])([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)[元块圆￥¥]"
                    + "(([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)[角毛])?"
                    + "(([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)分(?!钟))?");

    /**
     * 中文点号金额（如「三点五元」）。
     * 出处：附件4 B4-0e，{@code recognize/a}。
     */
    public static final Pattern CN_AMOUNT_DOT = Pattern.compile(
            "(?<![.。0-9])([0-9零一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+)点"
                    + "([0-9零一二三四五六七八九壹贰叁肆伍陆柒捌玖]+)(万|千(?![克米瓦卡]))?[元块圆￥¥]");

    /** 出处：附件4 B4-0e，{@code recognize/a}。 */
    public static final Pattern DIGIT_DOT_AMOUNT =
            Pattern.compile("([0-9]+)[点.。]([0-9]+)(万|千(?![克米瓦卡]))?[元块圆￥¥]");

    /** 千分位金额。出处：附件4 B4-0e，{@code recognize/a}。 */
    public static final Pattern THOUSANDS_AMOUNT =
            Pattern.compile("[￥¥$]?([0-9]{1,3}(?:,[0-9]{3})+(?:[.。][0-9]+)?)[元块圆]?(?![0-9])");

    /** 纯数字金额。出处：附件1 R6，{@code Lyh/c.h}。 */
    public static final Pattern PLAIN_NUMBER = Pattern.compile("(\\d{1,7}(?:\\.\\d{1,2})?)");

    /** 数字前置于「元」。出处：附件1 R6，{@code Lyh/c.h}。 */
    public static final Pattern NUMBER_BEFORE_YUAN = Pattern.compile("(\\d{1,7}(?:\\.\\d{1,2})?)(?=元)");

    /** 整行纯金额。出处：附件1 R6，{@code Lyh/c.h}。 */
    public static final Pattern WHOLE_LINE_AMOUNT =
            Pattern.compile("^(\\d{1,7}(?:[,]\\d{3})*(?:\\.\\d{1,2})?)$");

    // ==================== 行级金额候选（防误识别收紧） ====================

    /**
     * 日期/时间片段：扫描金额前先遮蔽，避免把「12月18日」「2026-12-17 19:46」「21:04」里的数字当成金额。
     */
    private static final Pattern TIME_FRAGMENT = Pattern.compile(
            "(?:\\d{4}\\s*[-/年.]\\s*\\d{1,2}\\s*[-/月.]\\s*\\d{1,2}\\s*日?"
                    + "(?:\\s*\\d{1,2}[:：点]\\d{2}(?:[:：分]\\d{2})?)?"
                    + "|\\d{1,2}[:：]\\d{2}(?::\\d{2})?"
                    + "|\\d{1,2}月\\d{1,2}日)");

    /** 12 位以上连续数字（订单号、流水号、卡号等）才遮蔽，避免误伤 7-9 位大额金额；手机号由 PHONE 规则单独处理。 */
    private static final Pattern LONG_DIGIT_TOKEN = Pattern.compile("\\d{12,}");

    private static final Pattern TRAILING_COLONS = Pattern.compile("[:：]+$");

    /** 用空格等长遮蔽，保留候选金额在原始行中的字符偏移（无命中零分配）。 */
    private static String maskMatchesWithSpaces(Pattern pattern, String input) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.find()) return input;
        StringBuilder masked = new StringBuilder(input);
        do {
            for (int i = matcher.start(); i < matcher.end(); i++) masked.setCharAt(i, ' ');
        } while (matcher.find());
        return masked.toString();
    }

    /** 带货币符号的金额：¥28.50 / -¥28.50 / ￥-28.50 / +¥100.00。 */
    private static final Pattern MONETARY_SYMBOL =
            Pattern.compile("[+＋\\-－−]?\\s*[¥￥$]\\s*[+＋\\-－−]?\\s*((?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?)(?![\\d.]|[,，]\\d)");

    /** 数字 + 元/块：28.50元 / -28.50元（保留正负号）。 */
    private static final Pattern MONETARY_YUAN =
            Pattern.compile("(?<![\\d.])([+＋\\-－−]?)\\s*((?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?)\\s*(?:元|块钱|块)(?![\\d.])");

    /** 行首金额标签 + 数字：实付款 ¥28.50 / 金额 66.00 / 合计：35.50。 */
    private static final Pattern MONETARY_LABELED = Pattern.compile(
            "^\\s*[·•\\-—]?\\s*(?:实付款|实际支付|实付金额|实付|付款金额|支付金额|消费金额|订单金额"
                    + "|到账金额|收款金额|收入金额|支出金额|实收金额|退款金额|转账金额|充值金额"
                    + "|本次还款金额|金额|合计|总计|应付)[^\\d\\n+＋\\-－−]{0,10}"
                    + "([+＋\\-－−]?)\\s*[¥￥$]?\\s*((?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?)(?![\\d.]|[,，]\\d)");

    /** 整行独立金额：-88.00 / +0.01 / +¥1,234.00 / 46.0。 */
    private static final Pattern MONETARY_STANDALONE = Pattern.compile(
            "^\\s*([+＋\\-－−])?\\s*[¥￥$]?\\s*((?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?)\\s*(元)?\\s*$");

    private static final Pattern INLINE_AMOUNT_BOUNDARY = Pattern.compile(
            "[+＋\\-－−]?\\s*[¥￥$]\\s*[+＋\\-－−]?\\s*(?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?"
                    + "|[+＋\\-－−]?\\s*(?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?\\s*(?:元|块钱|块)");

    private static final Pattern STRICT_GROUPED_DECIMAL = Pattern.compile(
            "^-?(?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d+)?$");

    /**
     * 明确代表「最终实付/实收」的金额标签。
     *
     * <p>OCR 会把同一行的标签和值拆成上下两行（如「原价」/「¥7.00」、「优惠」/「¥5.00」），
     * 只看单行会让「原价 ¥7.00」的货币符号优先级压过页面顶部带负号的实付金额 -2.00。
     * 这里用「标签语义」重新排序：实付/合计 > 带符号独立金额 > 普通带符号金额 > 订单金额等中间值，
     * 「原价/优惠/服务费」等干扰项只作最后兜底。</p>
     */
    private static final String[] FINAL_AMOUNT_WORDS = {
            "实付款", "实付金额", "实际支付", "实际付款", "实付", "已支付", "已付款", "已付金额", "已付",
            "付款金额", "支付金额", "每份金额",
            "实收金额", "实收", "到账金额", "收款金额", "退款金额", "转账金额", "提现金额",
            "充值金额", "消费金额", "本次还款金额", "合计", "总计", "共计",
            "优惠后"
    };

    /** 原价/优惠/服务费等非实付金额语义（只应作为最后兜底）。 */
    private static final String[] DISCOUNT_AMOUNT_WORDS = {
            "原价", "优惠", "已优惠", "优惠金额", "立减", "减免", "折扣", "满减",
            "应付金额", "应付", "待支付金额", "待付款金额", "需支付", "尚需支付", "还需支付",
            "累计为你省", "累计节省", "累计已省", "为你省", "已省", "节省", "共减", "优惠解析",
            "抵扣", "红包", "服务费", "手续费", "运费险", "运费"
    };

    private static final int MAX_LINE_LEN = 256;
    private static final int MAX_CANDIDATE_LINES = 200;
    private static final Pattern STRICT_DECIMAL = Pattern.compile("^-?\\d+(?:\\.\\d+)?$");

    /** 判断金额行是否明确表示最终实付/实收。 */
    private static boolean hasFinalAmountWord(String line) {
        if (line == null) return false;
        for (String w : FINAL_AMOUNT_WORDS) {
            if (line.contains(w)) return true;
        }
        return false;
    }

    /** 单独成行的干扰标签（复用 DISCOUNT_AMOUNT_WORDS）。 */
    private static boolean isDiscountContext(List<String> lines, int index, String line) {
        // 同一行的其他金额可能属于不同语义；当前候选的同一行上下文已在
        // candidatePriority 中按 matchStart/matchEnd 截取，这里只继承上一条独立标签行。
        if (lines == null || index <= 0) return false;
        for (int j = index - 1; j >= Math.max(0, index - 2); j--) {
            String prev = lines.get(j);
            if (prev == null) continue;
            String bare = TRAILING_COLONS.matcher(prev.trim()).replaceFirst("").trim();
            if (bare.isEmpty()) continue;
            // 若上一行自身已包含完整金额 token（如「实付后优惠¥5.00」），不再把该行优惠标签泄漏给下一行的独立金额
            if (INLINE_AMOUNT_BOUNDARY.matcher(bare).find()) break;
            for (String label : DISCOUNT_AMOUNT_WORDS) {
                // 上一行不必整行等于标签：OCR 常把「到店支付立减券」等带前缀的优惠行
                // 与右侧负号金额拆成上下两行，也要按优惠上下文降权。
                if (bare.equals(label) || bare.contains(label)) return true;
            }
            break; // 只看紧邻的上一行，避免把更靠上的「优惠说明」误套到主金额上
        }
        return false;
    }

    private static int lastMatchEnd(String text, String[] words) {
        int best = -1;
        for (String w : words) {
            int idx = text.lastIndexOf(w);
            if (idx >= 0) {
                int end = idx + w.length();
                if (end > best) best = end;
            }
        }
        return best;
    }

    /** 计算某金额候选的语义优先级：数值越小越优先。按候选附近上下文判定，而非整行。 */
    private static int candidatePriority(List<String> lines, int index, String line, int normalPriority,
                                         int matchStart, int matchEnd) {
        if (line == null) return normalPriority;
        int prevTokenEnd = -1;
        Matcher tm = INLINE_AMOUNT_BOUNDARY.matcher(line);
        while (tm.find()) {
            if (tm.end() <= matchStart) prevTokenEnd = tm.end();
            else break;
        }
        int from = prevTokenEnd >= 0 ? Math.max(prevTokenEnd, matchStart - 16) : Math.max(0, matchStart - 10);
        // 不向后越过当前金额 token，避免下一个金额的前置标签（如「实付¥9.9 原价¥50.00」里的「原价」）反向污染当前金额
        int to = Math.min(line.length(), matchEnd);
        String ctx = from < to ? line.substring(from, to) : "";
        int finalEnd = lastMatchEnd(ctx, FINAL_AMOUNT_WORDS);
        int discountEnd = lastMatchEnd(ctx, DISCOUNT_AMOUNT_WORDS);
        if (finalEnd >= 0 && (discountEnd < 0 || finalEnd >= discountEnd || ctx.contains("优惠后"))) {
            return 0;
        }
        if (discountEnd >= 0) {
            return 6;
        }
        if (isDiscountContext(lines, index, line)) return 6;
        return normalPriority;
    }

    /**
     * 单个金额候选：值 + 所在行号 + 命中来源。
     * 来源优先级：0 货币符号 → 1 数字+元 → 2 金额标签 → 3 整行独立金额。
     */
    public static final class AmountCandidate {
        public final double value;
        public final int lineIndex;
        public final String line;
        public final int priority;
        public final boolean positiveSign;
        public final boolean negativeSign;
        /** 是否带明确金额标记（货币符号 / 元 / 金额标签）。整行无符号小数不算。 */
        public final boolean currencyMarked;
        /** 金额 token 在原始行中的区间，用于避免相邻金额的标签互相污染。 */
        public final int matchStart;
        public final int matchEnd;

        AmountCandidate(double value, int lineIndex, String line, int priority,
                        boolean positiveSign, boolean negativeSign, boolean currencyMarked,
                        int matchStart, int matchEnd) {
            this.value = value;
            this.lineIndex = lineIndex;
            this.line = line;
            this.priority = priority;
            this.positiveSign = positiveSign;
            this.negativeSign = negativeSign;
            this.currencyMarked = currencyMarked;
            this.matchStart = matchStart;
            this.matchEnd = matchEnd;
        }
    }

    // ==================== 收支方向关键词（原文抄录） ====================

    /** 支出方向词。出处：附件1 R13 {@code zh/n}、R14 {@code vh/q}。 */
    public static final Pattern EXPENSE_WORD =
            Pattern.compile("(?:支出|收入)[¥￥]?(\\d+(?:\\.\\d{1,2})?)元");

    /** 收入/支出前缀 + 金额。出处：附件1 R14，{@code vh/q} {@code <clinit>}。 */
    public static final Pattern DIRECTION_AMOUNT =
            Pattern.compile("(?:收入|支出)\\s*[¥￥]?\\s*\\d{1,7}(?:,\\d{3})*(?:\\.\\d{1,2})?");

    /** 行首正号（收入）。出处：附件1 R15，{@code rh/c0}、{@code vh/b} {@code <clinit>}。 */
    public static final Pattern LINE_PLUS = Pattern.compile("(^|\\n)\\s*[+＋]\\s*[¥￥]?\\s*\\d");

    /** 行首负号（支出）。出处：附件1 R15，{@code rh/c0}、{@code vh/b} {@code <clinit>}。 */
    public static final Pattern LINE_MINUS = Pattern.compile("(^|\\n)\\s*[-－−]\\s*[¥￥]?\\s*\\d");

    // ==================== 金额清洗 ====================

    private static final String[] STRIP_TOKENS = {"￥", "¥", ",", "，", "元"};

    private AmountRules() {
    }

    /**
     * 金额字符串清洗。
     *
     * <p>出处：附件4 base4_report.md B4-0a，{@code com.wangc.bill.auto.action.c.a(String)}，
     * 字节码确认为链式 {@code String.replace}，依次以空串替换 ￥、¥、,、、元。</p>
     */
    public static String clean(String raw) {
        if (raw == null) return "";
        String s = raw;
        for (String token : STRIP_TOKENS) {
            s = s.replace(token, "");
        }
        return s.trim();
    }

    /**
     * 清洗并严格按十进制格式解析为 double，失败返回 -1。
     *
     * <p>拒绝科学计数法、混杂文字（如「2026年12月」）、尾小数点与非有限值。</p>
     */
    public static double parseAmount(String raw) {
        if (raw == null) return -1d;
        String withCommas = raw.replace("￥", "").replace("¥", "").replace("元", "").trim();
        if (withCommas.isEmpty() || withCommas.length() > 32) return -1d;
        if (!STRICT_GROUPED_DECIMAL.matcher(withCommas).matches()) return -1d;
        String s = withCommas.replace(",", "").replace("，", "");
        if (!STRICT_DECIMAL.matcher(s).matches()) return -1d;
        try {
            double v = Double.parseDouble(s);
            return Double.isFinite(v) ? v : -1d;
        } catch (NumberFormatException e) {
            return -1d;
        }
    }

    /**
     * 从多行文本中提取金额候选（按 货币符号 → 数字+元 → 金额标签 → 整行独立金额 的优先级排序）。
     *
     * <p>只接受带明确金额特征的数字：货币符号、元/块、金额标签、或整行独立小数/带符号数字。
     * 不再用 LOOSE_AMOUNT / PLAIN_NUMBER 在整页文本里抓第一个数字——那会把「24色」「6.18大促」
     * 「507位」之类的页面噪声误当成金额。</p>
     */
    public static List<AmountCandidate> findAmountCandidates(List<String> lines) {
        List<AmountCandidate> out = new ArrayList<>();
        if (lines == null || lines.isEmpty()) return out;

        int scanned = 0;
        for (int i = 0; i < lines.size() && scanned < MAX_CANDIDATE_LINES; i++) {
            String line = lines.get(i);
            if (line == null) continue;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.length() > MAX_LINE_LEN) continue;
            scanned++;
            // 长订单号/流水号（16+ hex 或 20+ 字母数字且含数字）不参与金额候选
            if (OcrLineCleaner.isNoiseId(trimmed)) continue;

            // 先遮蔽日期/时间与长数字串，避免其中的数字参与金额匹配
            String masked = maskMatchesWithSpaces(TIME_FRAGMENT, trimmed);
            masked = maskMatchesWithSpaces(LONG_DIGIT_TOKEN, masked);

            // 0. 货币符号金额（实付标签最高，原价/优惠等干扰项降到最低）
            Matcher m = MONETARY_SYMBOL.matcher(masked);
            while (m.find()) {
                String whole = m.group();
                double v = parseAmount(m.group(1));
                addCandidate(out, v, i, trimmed, candidatePriority(lines, i, trimmed, 2, m.start(), m.end()),
                        whole.contains("+") || whole.contains("＋"),
                        whole.contains("-") || whole.contains("－") || whole.contains("−"),
                        true, m.start(), m.end());
            }
            // 1. 数字 + 元
            m = MONETARY_YUAN.matcher(masked);
            while (m.find()) {
                String sign = m.group(1) == null ? "" : m.group(1);
                double v = parseAmount(m.group(2));
                addCandidate(out, v, i, trimmed, candidatePriority(lines, i, trimmed, 3, m.start(), m.end()),
                        sign.contains("+") || sign.contains("＋"),
                        sign.contains("-") || sign.contains("－") || sign.contains("−"),
                        true, m.start(), m.end());
            }
            // 2. 行首金额标签（订单金额等中间金额排在实付之后）
            m = MONETARY_LABELED.matcher(masked);
            while (m.find()) {
                String sign = m.group(1) == null ? "" : m.group(1);
                double v = parseAmount(m.group(2));
                addCandidate(out, v, i, trimmed, candidatePriority(lines, i, trimmed, 4, m.start(), m.end()),
                        sign.contains("+") || sign.contains("＋"),
                        sign.contains("-") || sign.contains("－") || sign.contains("−"),
                        true, m.start(), m.end());
            }
            // 3. 整行独立金额：必须带小数点或正负号，避免把纯整数计数/年份当金额
            if (!masked.trim().isEmpty()) {
                m = MONETARY_STANDALONE.matcher(masked);
                if (m.matches()) {
                    String sign = m.group(1) == null ? "" : m.group(1);
                    String num = m.group(2);
                    String yuan = m.group(3);
                    boolean hasDecimal = num.contains(".");
                    boolean hasSign = !sign.isEmpty();
                    boolean hasYuan = yuan != null && !yuan.isEmpty();
                    if (hasDecimal || hasSign || hasYuan) {
                        double v = parseAmount(num);
                        // 页面顶部带正负号的独立金额（-2.00 / +0.01）就是账单主金额，优先级仅次于实付标签。
                        int p = candidatePriority(lines, i, trimmed, hasSign ? 1 : 4, m.start(), m.end());
                        addCandidate(out, v, i, trimmed, p,
                                sign.contains("+") || sign.contains("＋"),
                                sign.contains("-") || sign.contains("－") || sign.contains("−"),
                                hasYuan, m.start(), m.end());
                    }
                }
            }
        }

        // 排序：来源优先级 → 行号；同一行同一金额只保留优先级最高的一条
        out.sort((a, b) -> {
            if (a.priority != b.priority) return Integer.compare(a.priority, b.priority);
            return Integer.compare(a.lineIndex, b.lineIndex);
        });
        List<AmountCandidate> deduped = new ArrayList<>();
        java.util.HashSet<String> seen = new java.util.HashSet<>();
        for (AmountCandidate c : out) {
            String key = c.lineIndex + "|" + c.value;
            if (seen.add(key)) deduped.add(c);
        }
        return deduped;
    }

    private static void addCandidate(List<AmountCandidate> out, double v, int lineIndex, String line,
                                     int priority, boolean plus, boolean minus, boolean currencyMarked,
                                     int matchStart, int matchEnd) {
        if (!Double.isFinite(v) || v <= 0 || v >= 10_000_000d) return;
        out.add(new AmountCandidate(v, lineIndex, line, priority, plus, minus,
                currencyMarked, matchStart, matchEnd));
    }

    /** 明确带货币符号或「元」的零元金额（排除负号优惠行，如 -¥0.00）。 */
    private static final Pattern ZERO_PAYMENT_AMOUNT = Pattern.compile(
            "(?<![\\-－−+＋\\d.])(?:[¥￥$]\\s*0(?:\\.0{1,2})?|0(?:\\.0{1,2})?\\s*元)(?![\\d.])");

    /** 紧邻零元金额时可确认其为「实付 0 元」的状态/实付词。 */
    private static final String[] ZERO_PAYMENT_ANCHORS = {
            "支付成功", "付款成功", "交易成功", "已支付", "已付款",
            "实付款", "实付金额", "实际支付", "实际付款", "实付"
    };

    /**
     * 页面是否存在明确的「实付 ¥0.00」锚点（如支付宝碰一下全额立减后的「支付成功\n¥0.00」）。
     *
     * <p>不放开普通 0 元候选，仅在状态词/实付词同行或紧邻下方 1–2 行出现带货币符号/「元」的零元时返回 true。</p>
     */
    public static boolean hasZeroPaymentAnchor(List<String> lines) {
        if (lines == null || lines.isEmpty()) return false;
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (!ZERO_PAYMENT_AMOUNT.matcher(line).find()) continue;
            // 同行带「优惠/立减/红包」等干扰词时不当作实付 0 元锚点
            boolean isDiscountLine = false;
            for (String w : DISCOUNT_AMOUNT_WORDS) {
                if (line.contains(w)) {
                    isDiscountLine = true;
                    break;
                }
            }
            if (isDiscountLine) continue;
            if (containsZeroPaymentAnchorWord(line)) return true;
            for (int j = i - 1; j >= Math.max(0, i - 2); j--) {
                String prev = lines.get(j);
                if (prev == null) continue;
                String prevTrim = prev.trim();
                if (prevTrim.isEmpty()) continue;
                if (containsZeroPaymentAnchorWord(prevTrim)) return true;
            }
        }
        return false;
    }

    private static boolean containsZeroPaymentAnchorWord(String text) {
        if (text == null || text.isEmpty()) return false;
        for (String w : ZERO_PAYMENT_ANCHORS) {
            if (text.contains(w)) return true;
        }
        return false;
    }

    /**
     * 找到页面主金额候选（优先级最高、同优先级取阅读顺序靠前者），未命中返回 null。
     */
    public static AmountCandidate findPrimaryAmount(List<String> lines) {
        return selectPrimaryAmount(findAmountCandidates(lines));
    }

    /** 从已提取的候选列表中选取主金额（避免调用方重复扫描文本）。 */
    static AmountCandidate selectPrimaryAmount(List<AmountCandidate> list) {
        if (list == null || list.isEmpty()) return null;
        // 候选集合中如果只剩原价/优惠/立减/累计节省等干扰金额，
        // 不得把“最后兜底候选”冒充实付；上层应保留金额未知并等待更可靠来源。
        AmountCandidate best = list.get(0);
        return best.priority >= 6 ? null : best;
    }

    /** 按行拆分文本（保留顺序、去掉空行）。 */
    private static List<String> splitToLines(String text) {
        List<String> lines = new ArrayList<>();
        if (text == null) return lines;
        for (String part : text.split("\\r?\\n")) {
            if (part != null && !part.trim().isEmpty()) lines.add(part);
        }
        return lines;
    }

    /**
     * 从一段文本中提取所有候选金额（按优先级与出现顺序）。
     */
    public static List<Double> extractAmounts(String text) {
        List<Double> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        List<AmountCandidate> cands = findAmountCandidates(splitToLines(text));
        java.util.HashSet<Double> seen = new java.util.HashSet<>();
        for (AmountCandidate c : cands) {
            if (seen.add(c.value)) out.add(c.value);
        }
        return out;
    }

    /**
     * 从文本中提取首个有效金额，失败返回 -1。
     */
    public static double firstAmount(String text) {
        AmountCandidate candidate = findPrimaryAmount(splitToLines(text));
        return candidate == null ? -1d : candidate.value;
    }

    /**
     * 判断文本是否为支出（依据行首负号或「支出」前缀）。
     * 出处：附件1 R14/R15。
     */
    public static boolean looksExpense(String text) {
        if (text == null) return false;
        return LINE_MINUS.matcher(text).find()
                || text.contains("支出")
                || text.contains("-￥")
                || text.contains("-¥");
    }

    /**
     * 判断文本是否为收入（依据行首正号或「收入」前缀）。
     * 出处：附件1 R14/R15。
     */
    public static boolean looksIncome(String text) {
        if (text == null) return false;
        return LINE_PLUS.matcher(text).find()
                || text.contains("收入")
                || text.contains("+￥")
                || text.contains("+¥");
    }
}
