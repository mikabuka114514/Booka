package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Calendar;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 时间识别规则。
 *
 * <p>正则逐字抄录自反编译报告中标「已确认」的原文。出处见各常量注释。</p>
 *
 * <p>除固定模式外，还支持加载附件4 {@code assets/TimeExp.m} 中的全量中文时间正则
 * （7327 字符，原为 Java 序列化的 {@code java.util.regex.Pattern}，
 * 已提取为纯正则文本放入 {@code assets/time_exp_pattern.txt}）。</p>
 */
public final class TimeRules {

    private static final String TAG = "TimeRules";

    /** TimeExp 全量正则的资源路径。出处：附件4 base4_report.md B4-0d。 */
    private static final String ASSET_TIME_EXP = "time_exp_pattern.txt";

    /** 已加载的 TimeExp 全量正则，null 表示未加载或加载失败。 */
    private static volatile Pattern timeExpPattern = null;
    /** 是否已尝试加载，避免重复 IO。 */
    private static volatile boolean timeExpLoadAttempted = false;

    /** 年月日 + 时分（可带秒），中文冒号/点/分。出处：附件1 R10，{@code vh/n} {@code <clinit>}。 */
    public static final Pattern CN_DATE_TIME = Pattern.compile(
            "(\\d{4})年(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2})[:点點](\\d{2})(?:[:分](\\d{2}))?");

    /** 年月日 + 时分秒，中文冒号。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern CN_DATE_TIME_SEC = Pattern.compile(
            "(\\d{4})年(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2}):(\\d{2}):(\\d{2})");

    /** 年月日 + 时分。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern CN_DATE_TIME_MIN = Pattern.compile(
            "(\\d{4})年(\\d{1,2})月(\\d{1,2})日\\s*(\\d{1,2}):(\\d{2})");

    /** 仅年月日。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern CN_DATE = Pattern.compile("(\\d{4})年(\\d{1,2})月(\\d{1,2})日");

    /**
     * 月日（无年份），年份按当前年补齐。
     * 出处：附件4 TimeExp 正则 {@code (\d+)月(\d+)日}，见 assets/time_exp_pattern.txt。
     */
    public static final Pattern CN_MONTH_DAY = Pattern.compile("(\\d{1,2})月(\\d{1,2})日?");

    /** 月日 + 时分（无年份）。出处：附件4 TimeExp 与银行短信常见格式。 */
    public static final Pattern CN_MONTH_DAY_TIME = Pattern.compile(
            "(\\d{1,2})月(\\d{1,2})日?\\s*(\\d{1,2})[:：点](\\d{2})");

    /** 数字日期 + 时分秒。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern NUM_DATE_TIME_SEC = Pattern.compile(
            "(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})\\s*(\\d{1,2}):(\\d{2}):(\\d{2})");

    /** 数字日期 + 时分。出处：附件1 R15，{@code Lyh/c} {@code <clinit>}。 */
    public static final Pattern NUM_DATE_TIME_MIN = Pattern.compile(
            "(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})\\s*(\\d{1,2}):(\\d{2})");

    /** 数字日期（支持 . 分隔）+ 时分秒。出处：附件1 R10，{@code vh/n} {@code <clinit>}。 */
    public static final Pattern NUM_DATE_TIME_DOT = Pattern.compile(
            "(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s*(\\d{1,2}):(\\d{2})(?::(\\d{2}))?");

    /** 月日 + 时分（无年份）。出处：附件1 R10，{@code vh/n} {@code <clinit>}。 */
    public static final Pattern MONTH_DAY_TIME = Pattern.compile(
            "(\\d{1,2})[-/.](\\d{1,2})\\s*(\\d{1,2}):(\\d{2})(?::(\\d{2}))?");

    /** 标准 ISO 时间行。出处：附件1 R15，{@code r3/a} {@code <clinit>}。 */
    public static final Pattern ISO_DATE_TIME = Pattern.compile(
            "^(\\d{4})-(\\d{2})-(\\d{2})\\s(\\d{2}):(\\d{2}):(\\d{2})$");

    /** 标签 + 时间。出处：附件1 R14，{@code zh/n} {@code <clinit>}。 */
    public static final Pattern LABEL_TIME = Pattern.compile(
            "(?:订单时间|交易时间)[:：]?((?:\\d{4}[年\\-/]\\d{1,2}[月\\-/]\\d{1,2}日?)?\\d{1,2}:\\d{2}(?::\\d{2})?)");

    /** 时间行尾（如「· 12:30」）。出处：附件1 R15，{@code vh/p} {@code <clinit>}。 */
    public static final Pattern TAIL_TIME = Pattern.compile("·\\s*\\d{1,2}:\\d{2}$");

    /** 日期+时间（OCR 清洗用）。出处：附件4 base4_report.md B4-W7，{@code auto/ocr/l}。 */
    public static final Pattern OCR_DATE_TIME = Pattern.compile(
            "(\\d{4}年\\d{1,2}月\\d{1,2}日)\\s*(\\d{1,2}:\\d{2})");

    private TimeRules() {
    }

    private static final int MAX_TIME_INPUT_LEN = 256;
    private static final int MAX_TIME_EXP_STEPS = 50_000;
    private static final long MAX_TIME_EXP_NANOS = 20_000_000L;

    /**
     * 加载 TimeExp 全量中文时间正则（附件4 {@code assets/TimeExp.m}）。
     * 仅在成功或确认资产不存在时置位完成标志，瞬态 IO 失败允许下次重试。
     */
    public static boolean ensureTimeExpLoaded(Context ctx) {
        if (timeExpLoadAttempted) return timeExpPattern != null;
        if (ctx == null) return false;
        synchronized (TimeRules.class) {
            if (timeExpLoadAttempted) return timeExpPattern != null;
            try (InputStream is = ctx.getAssets().open(ASSET_TIME_EXP);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(is, "UTF-8"))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                String regex = sb.toString().trim();
                if (!regex.isEmpty()) {
                    timeExpPattern = Pattern.compile(regex);
                    Log.d(TAG, "TimeExp 全量正则已加载，长度 " + regex.length());
                }
                timeExpLoadAttempted = true;
            } catch (java.io.FileNotFoundException e) {
                timeExpLoadAttempted = true;
                Log.w(TAG, "TimeExp 全量正则资源不存在，回退到内置常用模式", e);
            } catch (Exception e) {
                Log.w(TAG, "TimeExp 全量正则加载失败（允许重试），回退到内置常用模式", e);
            }
            return timeExpPattern != null;
        }
    }

    /**
     * 判断文本中是否含 TimeExp 可识别的时间表达（带长度与匹配步数/耗时上限保护）。
     *
     * @return 命中的时间片段，未命中、超限或未加载返回空串
     */
    public static String findTimeExpMatch(String text) {
        Pattern p = timeExpPattern;
        if (p == null || text == null || text.isEmpty()) return "";
        String bounded = text.length() > MAX_TIME_INPUT_LEN
                ? text.substring(0, MAX_TIME_INPUT_LEN)
                : text;
        try {
            Matcher m = p.matcher(new BoundedCharSequence(bounded, MAX_TIME_EXP_STEPS, MAX_TIME_EXP_NANOS));
            if (m.find()) {
                String g = m.group();
                return g != null ? g : "";
            }
        } catch (Exception e) {
            Log.w(TAG, "TimeExp 匹配异常或超出预算", e);
        }
        return "";
    }

    private static final class BoundedCharSequence implements CharSequence {
        private final CharSequence delegate;
        private final int maxSteps;
        private final long deadlineNanos;
        private int steps;

        BoundedCharSequence(CharSequence delegate, int maxSteps, long timeoutNanos) {
            this.delegate = delegate;
            this.maxSteps = maxSteps;
            this.deadlineNanos = System.nanoTime() + timeoutNanos;
        }

        private void checkBudget() {
            if (++steps > maxSteps || (steps & 1023) == 0 && System.nanoTime() > deadlineNanos) {
                throw new IllegalStateException("TimeExp match budget exceeded");
            }
        }

        @Override
        public int length() {
            return delegate.length();
        }

        @Override
        public char charAt(int index) {
            checkBudget();
            return delegate.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            checkBudget();
            return new BoundedCharSequence(delegate.subSequence(start, end),
                    Math.max(1, maxSteps - steps), Math.max(1L, deadlineNanos - System.nanoTime()));
        }

        @Override
        public String toString() {
            return delegate.toString();
        }
    }

    // ==================== 账单时间提取（带上下文的收紧版） ====================

    /** 账单页常见的时间字段标签（按优先级）。 */
    private static final String[] BILL_TIME_LABELS = {
            "支付时间", "交易时间", "付款时间", "收款时间", "创建时间", "下单时间",
            "订单时间", "扣款时间", "到账时间", "入账时间", "退款时间", "退款受理时间",
            "转账时间", "充值时间", "消费时间", "付款成功时间", "申请时间"
    };

    /** 无标签兜底：只认「完整日期 + 时分」的行内时间，避免把页面上的促销日期/预约日期当交易时间。 */
    private static final Pattern FULL_DATE_TIME = Pattern.compile(
            "(\\d{4}\\s*[-/.年]\\s*\\d{1,2}\\s*[-/.月]\\s*\\d{1,2}\\s*日?\\s*\\d{1,2}[:：点]\\d{2}(?:[:：分]\\d{2})?)");

    /** 纯数字日期（带年份，无时间），仅用于带时间标签的值。 */
    private static final Pattern NUM_DATE_ONLY = Pattern.compile(
            "(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})");

    /** 允许的交易时间下限：2000-01-01。 */
    private static final long MIN_TXN_TIME_MS = 946656000000L;

    /**
     * 从账单页行列表中提取交易时间（毫秒），未识别返回 -1。
     *
     * <p>收紧规则：</p>
     * <ol>
     *   <li>优先只认带时间标签（支付时间/交易时间/创建时间…）的值（同行或下一行）；</li>
     *   <li>无标签时只接受「完整日期+时分」格式，不接受页面上的裸「12月18日」等日期；</li>
     *   <li>解析结果必须不在未来（允许 5 分钟内设备时钟偏差），且不早于 2000 年。</li>
     * </ol>
     */
    public static long parseBillTime(List<String> lines, long nowMs) {
        return parseBillTimeWithPrecision(lines, nowMs)[0];
    }

    /** 时间精度：未识别。 */
    public static final int PRECISION_NONE = 0;
    /** 时间精度：仅日期（时/分/秒用 0 填充）。 */
    public static final int PRECISION_DATE = 1;
    /** 时间精度：分钟级（秒用 0 填充）。 */
    public static final int PRECISION_MINUTE = 2;
    /** 时间精度：秒级。 */
    public static final int PRECISION_SECOND = 3;

    /**
     * 带时间精度的账单时间提取：返回 {时间戳毫秒, 精度}。
     * 仅日期/仅分钟的 0 填充时间不得用于精确去重指纹或“过旧账单”熔断。
     */
    public static long[] parseBillTimeWithPrecision(List<String> lines, long nowMs) {
        if (lines == null || lines.isEmpty()) return new long[]{-1L, PRECISION_NONE};

        // 1. 带标签的时间
        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty()) continue;
            for (String label : BILL_TIME_LABELS) {
                if (!line.startsWith(label)) continue;
                String rest = line.substring(label.length()).trim();
                if (!rest.isEmpty()) {
                    char first = rest.charAt(0);
                    if (first != '：' && first != ':' && first != ' ' && first != '\u3000'
                            && first != '\t' && !Character.isDigit(first)) {
                        continue; // 「支付时间说明」之类的标签词，不是字段
                    }
                }
                String value = rest;
                if (value.isEmpty()) {
                    for (int j = i + 1; j < lines.size() && j <= i + 2; j++) {
                        String next = lines.get(j);
                        if (next != null && !next.trim().isEmpty()) {
                            value = next.trim();
                            break;
                        }
                    }
                }
                if (value.isEmpty()) continue;
                long[] parsed = parseTimeValueWithPrecision(value, nowMs);
                if (isPlausibleTxnTime(parsed[0], nowMs)) return parsed;
            }
        }

        // 1.5 行内标签兜底：如「金额 12.00 交易时间 2026-12-18 12:30」（LABEL_TIME 不要求位于行首）
        for (String raw : lines) {
            if (raw == null || raw.length() > MAX_TIME_INPUT_LEN) continue;
            Matcher lm = LABEL_TIME.matcher(raw);
            if (lm.find()) {
                long[] parsed = parseTimeWithPrecision(lm.group(1), nowMs);
                if (isPlausibleTxnTime(parsed[0], nowMs)) return parsed;
            }
        }

        // 2. 无标签兜底：只认完整日期+时分（必须带年份与具体时间）
        for (String raw : lines) {
            if (raw == null || raw.length() > MAX_TIME_INPUT_LEN) continue;
            Matcher m = FULL_DATE_TIME.matcher(raw.trim());
            if (m.find()) {
                long[] parsed = parseTimeWithPrecision(m.group(1), nowMs);
                if (isPlausibleTxnTime(parsed[0], nowMs)) return parsed;
            }
        }
        return new long[]{-1L, PRECISION_NONE};
    }

    public static long parseBillTime(List<String> lines) {
        return parseBillTime(lines, System.currentTimeMillis());
    }

    /** 解析一个时间字段值：先走 parseTime，失败再补数字日期（如 2026-12-09）。 */
    private static long[] parseTimeValueWithPrecision(String value, long nowMs) {
        long[] r = parseTimeWithPrecision(value, nowMs);
        if (r[0] > 0) return r;
        Matcher m = NUM_DATE_ONLY.matcher(value);
        if (m.find()) {
            return new long[]{build(m.group(1), m.group(2), m.group(3), "0", "0", null), PRECISION_DATE};
        }
        return new long[]{-1L, PRECISION_NONE};
    }

    /**
     * 交易时间是否可信：拒绝未来时间（如页面上「12月18日」的预告日期）与 2000 年之前的值。
     */
    public static boolean isPlausibleTxnTime(long ts, long nowMs) {
        if (ts <= 0) return false;
        if (ts < MIN_TXN_TIME_MS) return false;
        // 允许几分钟的设备时钟误差；超过当前时间（如页面上「12月18日」的预告日期）一律视为非交易日期
        return ts <= nowMs + 5L * 60L * 1000L;
    }

    /**
     * 从文本中解析时间戳（毫秒）。按优先级依次尝试各模式，均失败返回 -1。
     *
     * <p>年份缺失时按当前年份补齐；月/日非法时返回 -1。</p>
     */
    public static long parseTime(String text) {
        return parseTimeWithPrecision(text)[0];
    }

    /**
     * 从文本中解析时间戳（毫秒）并返回精度：{时间戳, PRECISION_*}。
     * 按优先级依次尝试各模式，均失败返回 {-1, PRECISION_NONE}。
     */
    public static long[] parseTimeWithPrecision(String text) {
        return parseTimeWithPrecision(text, System.currentTimeMillis());
    }

    static long[] parseTimeWithPrecision(String text, long referenceNowMs) {
        if (text == null || text.isEmpty()) return new long[]{-1L, PRECISION_NONE};
        if (text.length() > MAX_TIME_INPUT_LEN) {
            text = text.substring(0, MAX_TIME_INPUT_LEN);
        }

        Matcher m = CN_DATE_TIME_SEC.matcher(text);
        if (m.find()) {
            return new long[]{build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), m.group(6)),
                    PRECISION_SECOND};
        }
        m = CN_DATE_TIME.matcher(text);
        if (m.find()) {
            return new long[]{build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), m.group(6)),
                    m.group(6) != null ? PRECISION_SECOND : PRECISION_MINUTE};
        }
        m = NUM_DATE_TIME_SEC.matcher(text);
        if (m.find()) {
            return new long[]{build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), m.group(6)),
                    PRECISION_SECOND};
        }
        m = NUM_DATE_TIME_DOT.matcher(text);
        if (m.find()) {
            String sec = m.groupCount() >= 6 ? m.group(6) : null;
            return new long[]{build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), sec),
                    sec != null ? PRECISION_SECOND : PRECISION_MINUTE};
        }
        m = NUM_DATE_TIME_MIN.matcher(text);
        if (m.find()) {
            return new long[]{build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), null),
                    PRECISION_MINUTE};
        }
        m = CN_DATE_TIME_MIN.matcher(text);
        if (m.find()) {
            return new long[]{build(m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), null),
                    PRECISION_MINUTE};
        }
        m = MONTH_DAY_TIME.matcher(text);
        if (m.find()) {
            String sec = m.groupCount() >= 5 ? m.group(5) : null;
            return new long[]{buildWithInferredYear(m.group(1), m.group(2), m.group(3), m.group(4), sec, referenceNowMs),
                    sec != null ? PRECISION_SECOND : PRECISION_MINUTE};
        }
        // 中文「M月D日 HH:mm」/「M月D日」（无年份）
        m = CN_MONTH_DAY_TIME.matcher(text);
        if (m.find()) {
            return new long[]{buildWithInferredYear(m.group(1), m.group(2), m.group(3), m.group(4), null, referenceNowMs),
                    PRECISION_MINUTE};
        }
        m = CN_DATE.matcher(text);
        if (m.find()) {
            return new long[]{build(m.group(1), m.group(2), m.group(3), "0", "0", null), PRECISION_DATE};
        }
        m = CN_MONTH_DAY.matcher(text);
        if (m.find()) {
            return new long[]{buildWithInferredYear(m.group(1), m.group(2), "0", "0", null, referenceNowMs), PRECISION_DATE};
        }
        return new long[]{-1L, PRECISION_NONE};
    }

    private static long buildWithInferredYear(String mo, String d, String h, String mi, String s,
                                              long referenceNowMs) {
        Calendar nowCal = Calendar.getInstance();
        if (referenceNowMs > 0L) nowCal.setTimeInMillis(referenceNowMs);
        int year = nowCal.get(Calendar.YEAR);
        long ts = build(String.valueOf(year), mo, d, h, mi, s);
        if (ts > 0L && referenceNowMs > 0L && ts > referenceNowMs + 24L * 3600L * 1000L) {
            long prevYearTs = build(String.valueOf(year - 1), mo, d, h, mi, s);
            if (prevYearTs > 0L) return prevYearTs;
        }
        return ts;
    }

    private static long build(String y, String mo, String d, String h, String mi, String s) {
        try {
            int year = Integer.parseInt(y);
            int month = Integer.parseInt(mo);
            int day = Integer.parseInt(d);
            int hour = Integer.parseInt(h);
            int minute = Integer.parseInt(mi);
            int second = s != null ? Integer.parseInt(s) : 0;
            if (year < 2000 || year > 2100) return -1L;
            if (month < 1 || month > 12 || day < 1 || day > 31) return -1L;
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59 || second < 0 || second > 59) {
                return -1L;
            }
            Calendar c = Calendar.getInstance();
            c.setLenient(false);
            c.set(year, month - 1, day, hour, minute, second);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis();
        } catch (IllegalArgumentException e) {
            return -1L;
        }
    }

    /**
     * 判断文本中是否含可识别时间。
     */
    public static boolean hasTime(String text) {
        return parseTime(text) > 0;
    }
}
