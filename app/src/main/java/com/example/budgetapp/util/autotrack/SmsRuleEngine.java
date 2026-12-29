package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 银行短信规则引擎。
 *
 * <p><b>数据来源</b>：附件2 base(2).apk 的 {@code assets/s} 经动态脱壳与 AES 解密后得到的规则表，
 * 已随应用打包为 {@code assets/sms_rules.json}。共 <b>918</b> 条规则
 * （877 条解析规则 + 41 条营销过滤规则），覆盖 204 家银行/机构。</p>
 *
 * <p><b>规则格式</b>（逐字沿用原数据结构）：</p>
 * <ul>
 *   <li>{@code s}：匹配模板，用 {@code #x;} 作为占位分隔符，
 *       例如 {@code 您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]}</li>
 *   <li>{@code r}：字段码序列，与模板分段一一对应，取值：
 *       {@code a}=金额、{@code 1}=账户/卡尾号、{@code 2}=次账户/对手卡尾号、{@code d}=时间、
 *       {@code b}=商户、{@code i}=附言（仅定位不入库）；空串表示过滤规则</li>
 *   <li>{@code d}：方向，{@code 0}=支出、{@code 1}=收入、{@code 2}=转账/还款、{@code 3}=其他</li>
 *   <li>{@code b}：默认账户名</li>
 * </ul>
 *
 * <p><b>匹配算法</b>（沿用原 {@code parser.a.u}）：把模板按 {@code #x;} 切段，
 * 跳过空段与末尾的 {@code 【}/{@code [}，逐段在（已预处理的）短信文本中
 * {@code indexOf} 顺序推进，全部段走完才算命中。</p>
 *
 * <p><b>预处理</b>（沿用原 {@code parser.a.v}）：</p>
 * <ol>
 *   <li>数字间的半角逗号 {@code ,} 转为全角 {@code ，}（避免 1,234.56 被拆开）</li>
 *   <li>{@code [} {@code ]} 统一为 {@code 【} {@code 】}</li>
 *   <li>{@code 信合】/农信】/信用卡】/农商行】/农金】/农商】} 统一为 {@code 银行】}</li>
 * </ol>
 *
 * <p><b>金额校验</b>（沿用原 {@code La4.e.t}）：正则
 * {@code ^-?([1-9]\d*\.\d*|0\.\d*[1-9]\d*|0?\.0+|0)$} 或 {@code ^(-?[1-9]\d*)|0$}，
 * 且 {@code abs(amount) <= 9999999.0}。</p>
 */
public final class SmsRuleEngine {

    private static final String TAG = "SmsRuleEngine";
    private static final String ASSET_RULES = "sms_rules.json";

    /** 金额上限。出处：附件2 base2_report.md 3.1「abs(amount) <= 9999999.0」。 */
    public static final double MAX_AMOUNT = 9999999.0d;
    private static final BigDecimal MAX_AMOUNT_BD = BigDecimal.valueOf(9999999L);
    private static final int MAX_SMS_LENGTH = 2000;
    private static final int MAX_AMOUNT_CHARS = 32;
    private static final Pattern STRICT_SMS_AMOUNT = Pattern.compile("^-?(?:0|[1-9]\\d*)(?:\\.\\d+)?$");

    /** 模板占位分隔符。出处：附件2 规则格式。 */
    private static final String SEG = "#x;";

    private static volatile List<Rule> rules = null;
    private static volatile boolean loadAttempted = false;

    private SmsRuleEngine() {
    }

    /** 单条规则。 */
    public static final class Rule {
        public String bank = "";       // b
        /** 方向：0 支出、1 收入、2 转账、3 其他；缺失记为 -1（未知），不再默认当支出。 */
        public int direction = -1;     // d
        public String fieldCodes = ""; // r
        public String template = "";   // s

        private volatile List<String> cachedSegments;
        private volatile String[] cachedFieldCodes;

        /** 是否为过滤规则（r 为空）。 */
        public boolean isFilter() {
            return fieldCodes == null || fieldCodes.trim().isEmpty();
        }

        /** 预编译模板分段（按规则缓存，避免每次匹配热路径重新 split）。 */
        List<String> segments() {
            List<String> segs = cachedSegments;
            if (segs == null) {
                segs = splitTemplate(template);
                cachedSegments = segs;
            }
            return segs;
        }

        /** 预编译字段码数组（按规则缓存）。 */
        String[] fieldCodeArray() {
            String[] codes = cachedFieldCodes;
            if (codes == null) {
                codes = fieldCodes == null ? new String[0] : fieldCodes.split(";");
                cachedFieldCodes = codes;
            }
            return codes;
        }
    }

    /** 匹配结果。 */
    public static final class Match {
        public Rule rule;
        public double amount = -1d;
        public long time = -1L;
        /** 短信时间精度（TimeRules.PRECISION_*）。 */
        public int timePrecision = TimeRules.PRECISION_NONE;
        public String account = "";
        public String merchant = "";
        public int direction = -1;
        public boolean isFilter = false;
    }

    /**
     * 加载规则表（只加载一次）。
     */
    public static boolean ensureLoaded(Context ctx) {
        if (loadAttempted) return rules != null && !rules.isEmpty();
        if (ctx == null) return false;
        synchronized (SmsRuleEngine.class) {
            if (loadAttempted) return rules != null && !rules.isEmpty();
            List<Rule> list = new ArrayList<>();
            try (InputStream is = ctx.getAssets().open(ASSET_RULES);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                JSONObject root = new JSONObject(sb.toString());
                JSONArray arr = root.optJSONArray("d");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        Rule r = new Rule();
                        r.bank = o.optString("b", "");
                        r.direction = o.optInt("d", -1);
                        r.fieldCodes = o.optString("r", "");
                        r.template = o.optString("s", "");
                        if (!r.template.isEmpty()) list.add(r);
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "短信规则加载失败", e);
            }
            rules = list;
            loadAttempted = true;
            Log.d(TAG, "短信规则已加载：" + list.size() + " 条");
            return !list.isEmpty();
        }
    }

    /** 已加载规则数。 */
    public static int ruleCount() {
        List<Rule> l = rules;
        return l == null ? 0 : l.size();
    }

    /**
     * 短信预处理。出处：附件2 base2_report.md 3.1（parser.a.v）。
     */
    public static String preprocess(String sms) {
        if (sms == null) return "";
        String s = sms;
        // 1. 数字间半角逗号 → 全角
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ',' && i > 0 && i + 1 < s.length()
                    && Character.isDigit(s.charAt(i - 1))
                    && Character.isDigit(s.charAt(i + 1))) {
                sb.append('，');
            } else {
                sb.append(c);
            }
        }
        s = sb.toString();
        // 2. [] → 【】
        s = s.replace('[', '【').replace(']', '】');
        // 3. 机构名归一（与 splitTemplate 对称，避免规则模板里的后缀失配）
        return normalizeBankSuffix(s);
    }

    /** 银行/机构名后缀归一，供短信正文与模板分段对称调用。 */
    private static String normalizeBankSuffix(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.replace("信合】", "银行】")
                .replace("农信】", "银行】")
                .replace("信用卡】", "银行】")
                .replace("农商行】", "银行】")
                .replace("农金】", "银行】")
                .replace("农商】", "银行】");
    }

    /**
     * 匹配短信。
     *
     * <p>按规则表顺序逐条尝试，命中解析规则即返回；
     * 命中过滤规则返回 {@code Match.isFilter = true}（调用方应丢弃该短信）。</p>
     *
     * @param rawSms 原始短信正文
     * @return 匹配结果，未命中返回 null
     */
    public static Match match(Context ctx, String rawSms) {
        if (!ensureLoaded(ctx) || rawSms == null || rawSms.isEmpty()) return null;
        return matchWithRules(rules, rawSms);
    }

    /**
     * 用给定的规则列表匹配短信（不依赖 Context，便于单元测试）。
     *
     * @param ruleList 规则列表
     * @param rawSms   原始短信正文
     * @return 匹配结果，未命中返回 null
     */
    static Match matchWithRules(List<Rule> ruleList, String rawSms) {
        if (ruleList == null || ruleList.isEmpty() || rawSms == null || rawSms.isEmpty()
                || rawSms.length() > MAX_SMS_LENGTH) {
            return null;
        }
        String sms = preprocess(rawSms);

        // 先执行全部过滤规则，避免营销短信被更靠前的解析规则抢先命中
        for (Rule r : ruleList) {
            if (r == null || !r.isFilter()) continue;
            if (!matchesTemplate(sms, r.segments())) continue;
            Match m = new Match();
            m.rule = r;
            m.direction = r.direction;
            m.isFilter = true;
            return m;
        }

        for (Rule r : ruleList) {
            if (r == null || r.isFilter()) continue;
            List<String> segments = r.segments();
            if (!matchesTemplate(sms, segments)) continue;

            Match m = new Match();
            m.rule = r;
            m.direction = r.direction;
            m.isFilter = false;
            extractFields(sms, segments, r, m);
            return m;
        }
        return null;
    }

    /**
     * 模板切段。出处：附件2「按 #x; split 模板，跳过空段和末尾的 【/[」。
     *
     * <p>注意：原实现（{@code parser.a.u}）只对<b>短信</b>做 {@code [}→{@code 【} 归一化，
     * 模板保持原样。但规则表里 80 条模板用的是半角 {@code [建设银行]}，
     * 787 条用全角 {@code 【交通银行】}，若只归一化短信，半角模板永远匹配不上。
     * 因此这里对模板分段也做同样的括号归一化，保证两侧同一标准。</p>
     */
    private static List<String> splitTemplate(String template) {
        List<String> out = new ArrayList<>();
        for (String seg : template.split(java.util.regex.Pattern.quote(SEG))) {
            String t = seg.trim();
            if (t.isEmpty()) continue;
            out.add(normalizeBankSuffix(normalizeBrackets(t)));
        }
        // 仅跳过末尾孤立的【（保留开头【，否则 149 条【#x;...规则的字段码会全部左移错位）
        while (!out.isEmpty() && out.get(out.size() - 1).equals("【")) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    /** 括号归一化：半角 → 全角。与 {@link #preprocess} 对短信的处理保持一致。 */
    private static String normalizeBrackets(String s) {
        if (s == null) return "";
        return s.replace('[', '【').replace(']', '】');
    }

    /**
     * 模板匹配：逐段在短信中 indexOf 顺序推进。出处：附件2「parser.a.u」。
     */
    private static boolean matchesTemplate(String sms, List<String> segments) {
        if (segments.isEmpty()) return false;
        int pos = 0;
        for (String seg : segments) {
            int idx = sms.indexOf(seg, pos);
            if (idx < 0) return false;
            pos = idx + seg.length();
        }
        return true;
    }

    /**
     * 按字段码提取各段的值。
     *
     * <p>字段码与分段一一对应：第 i 个字段码对应第 i 个分段之后的文本（直到下一个分段）。</p>
     */
    private static void extractFields(String sms, List<String> segments, Rule rule, Match m) {
        String[] codes = rule.fieldCodeArray();

        // 计算每个分段的结束位置
        int pos = 0;
        int[] segEnd = new int[segments.size()];
        for (int i = 0; i < segments.size(); i++) {
            int idx = sms.indexOf(segments.get(i), pos);
            if (idx < 0) return;
            pos = idx + segments.get(i).length();
            segEnd[i] = pos;
        }

        for (int i = 0; i < codes.length && i < segments.size(); i++) {
            String code = codes[i].trim();
            if (code.isEmpty()) continue;
            // 该段之后到下个段之前的文本即为该字段的值
            int start = segEnd[i];
            int end = (i + 1 < segments.size())
                    ? sms.indexOf(segments.get(i + 1), start)
                    : sms.length();
            if (end < 0) end = sms.length();
            String value = sms.substring(start, Math.min(end, sms.length())).trim();

            switch (code) {
                case "a":
                    if (m.amount < 0) {
                        double v = parseAmountSafe(value);
                        if (v >= 0) m.amount = v;
                    }
                    break;
                case "1":
                case "2":
                    // 规则表中 1 为主账户/卡尾号，2 为次账户/对手卡尾号（主账户为空时兜底）
                    if (m.account.isEmpty()) m.account = value;
                    break;
                case "d":
                    if (m.time < 0) {
                        long[] tp = TimeRules.parseTimeWithPrecision(value);
                        if (tp[0] > 0) {
                            m.time = tp[0];
                            m.timePrecision = (int) tp[1];
                        }
                    }
                    break;
                case "b":
                    if (m.merchant.isEmpty()) m.merchant = value;
                    break;
                case "i":
                default:
                    // 附言：仅参与定位，不入库（沿用原实现）
                    break;
            }
        }

        // 账户兜底用规则里的默认账户
        if (m.account.isEmpty()) m.account = rule.bank;
    }

    /**
     * 金额解析与校验：无回溯线性正则 + 长度上限 + BigDecimal 精确范围校验（拒绝尾小数点与科学计数法）。
     */
    private static double parseAmountSafe(String raw) {
        if (raw == null) return -1d;
        String s = raw.replace(",", "").replace("，", "")
                .replace("元", "").replace("¥", "").replace("￥", "").trim();
        if (s.isEmpty() || s.length() > MAX_AMOUNT_CHARS) return -1d;
        if (!STRICT_SMS_AMOUNT.matcher(s).matches()) {
            return -1d;
        }
        try {
            BigDecimal abs = new BigDecimal(s).abs();
            if (abs.compareTo(MAX_AMOUNT_BD) > 0) return -1d;
            double v = abs.doubleValue();
            return Double.isFinite(v) ? v : -1d;
        } catch (NumberFormatException e) {
            return -1d;
        }
    }
}
