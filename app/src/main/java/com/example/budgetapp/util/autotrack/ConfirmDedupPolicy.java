package com.example.budgetapp.util.autotrack;

import java.util.Locale;

/**
 * 实时确认弹窗的稳定业务去重策略（纯 Java、零 Android 依赖，可纯 JVM 单测）。
 *
 * <p>设计目标：</p>
 * <ul>
 *   <li>队列/当前活动项去重键 {@code bizKey} 不含页面倒计时或易抖动的全页文本哈希，
 *       同一笔账单因页面重绘只弹一次，展示期间跨来源上报同订单号/同秒同额账单只保留一个弹窗；</li>
 *   <li>已展示抑制（用户取消/关闭后防原页面立即回弹）采用分级 TTL：
 *       有可靠订单号或秒级交易时间时可用较长窗口（10 分钟），
 *       只有分钟级时间或无可靠交易时间时只保留极短窗口（10 秒），避免误吞稍后真实同额交易；</li>
 *   <li>批次多笔（batchIndex &gt;= 0）与禁用指纹的草稿保留独立身份，绝不互相合并。</li>
 * </ul>
 */
public final class ConfirmDedupPolicy {

    /** 强身份（订单号或秒级交易时间）展示后抑制时长：10 分钟。 */
    public static final long STRONG_SUPPRESS_TTL_MS = 10L * 60L * 1000L;

    /** 弱身份（分钟级时间或无交易时间）展示后抑制时长：10 秒，仅防原页立即回弹。 */
    public static final long WEAK_SUPPRESS_TTL_MS = 10_000L;

    /** 与 TimeRules.PRECISION_MINUTE 保持一致（不直接引用以维持纯 JDK 可测）。 */
    public static final int TIME_PRECISION_MINUTE = 2;

    /** 与 TimeRules.PRECISION_SECOND 保持一致。 */
    public static final int TIME_PRECISION_SECOND = 3;

    /** 过短的订单号/交易号片段不作为可靠唯一身份（避免占位符或残片误合并）。 */
    private static final int MIN_RELIABLE_ORDER_ID_LEN = 4;
    private static final java.util.regex.Pattern DATE_LIKE_TOKEN = java.util.regex.Pattern.compile(
            "^(?:\\d{8}|\\d{14}|\\d{4}[-/.]\\d{2}[-/.]\\d{2})$");

    private ConfirmDedupPolicy() {
    }

    /** 去重判定输入（从 {@link AutoTrackConfirmItem} 提取纯数据字段）。 */
    public static final class Input {
        public String packageName = "";
        public double amount = 0d;
        public int type = 0;
        public String counterparty = "";
        public long transactionTime = 0L;
        public int timePrecision = 0;
        public String orderId = "";
        public String transactionId = "";
        public String visitTag = "";
        public String currencySymbol = "";
        public int batchIndex = -1;
        public boolean disableFingerprint = false;
        public String sourceText = "";
    }

    /** 去重决策结果。 */
    public static final class Decision {
        /** 当前活动确认项与待确认队列使用的稳定去重键。 */
        public final String bizKey;
        /** 弹窗展示后对该 bizKey 的防回弹抑制时长（毫秒）。 */
        public final long suppressTtlMs;
        /** 决策原因标识，便于日志与测试断言。 */
        public final String reasonCode;

        Decision(String bizKey, long suppressTtlMs, String reasonCode) {
            this.bizKey = bizKey;
            this.suppressTtlMs = suppressTtlMs;
            this.reasonCode = reasonCode;
        }
    }

    /**
     * 纯函数计算稳定业务键与展示后抑制 TTL（不读取系统时钟，相同输入必得相同结果）。
     */
    public static Decision evaluate(Input in) {
        if (in == null) {
            return new Decision("null-item", WEAK_SUPPRESS_TTL_MS, "null_input");
        }
        int type = in.type >= 0 ? in.type : 0;
        String pkg = clean(in.packageName);
        String visitTag = clean(in.visitTag);
        String currency = normalizeCurrency(in.currencySymbol);
        long amountCents = Math.round(in.amount * 100d);
        boolean invalidAmount = !(in.amount > 0d) || Double.isNaN(in.amount) || Double.isInfinite(in.amount);

        // 批次展开或显式禁用共享指纹的项目：保留原有逐项独立身份，绝不跨项合并。
        if (in.batchIndex >= 0 || in.disableFingerprint || invalidAmount) {
            long textHash = in.sourceText == null ? 0L : in.sourceText.trim().hashCode();
            String key = "b|" + pkg + "|" + visitTag + "|" + in.amount + "|" + type + "|" + textHash
                    + (in.batchIndex >= 0 ? "|batch:" + in.batchIndex : "")
                    + (in.disableFingerprint ? "|nofp" : "");
            return new Decision(key, STRONG_SUPPRESS_TTL_MS, "batch_or_nonmerge");
        }

        // 1) 最可靠：商户订单号 / 支付交易号（不含包名，跨渠道上报同一笔同额同向同币种合并）。
        String order = cleanOrderToken(in.orderId);
        if (!order.isEmpty()) {
            return new Decision("o|oid:" + order + "|" + type + "|" + amountCents + "|" + currency,
                    STRONG_SUPPRESS_TTL_MS, "order_id");
        }
        String txId = cleanOrderToken(in.transactionId);
        if (!txId.isEmpty()) {
            return new Decision("o|tid:" + txId + "|" + type + "|" + amountCents + "|" + currency,
                    STRONG_SUPPRESS_TTL_MS, "transaction_id");
        }

        // 2) 次可靠：页面印出的秒级交易时间戳。同一页面重复扫描 epoch 秒恒定，不受倒计时影响；
        //    不同秒发生的真实交易 key 不同。counterparty 非空时不带包名以支持跨源合并。
        String cp = normalizeCounterparty(in.counterparty);
        if (in.transactionTime > 0L && in.timePrecision >= TIME_PRECISION_SECOND) {
            long sec = in.transactionTime / 1000L;
            String key = cp.isEmpty()
                    ? ("s|" + pkg + "|" + type + "|" + amountCents + "|" + currency + "|" + sec)
                    : ("s|" + type + "|" + amountCents + "|" + currency + "|" + cp + "|" + sec);
            return new Decision(key, STRONG_SUPPRESS_TTL_MS, "second_time");
        }

        // 3) 仅分钟级时间：带上币种与交易对方，避免同分钟同金额不同商户互相压制；展示后只保留 10 秒短抑制。
        if (in.transactionTime > 0L && in.timePrecision == TIME_PRECISION_MINUTE) {
            long minute = in.transactionTime / 60_000L;
            return new Decision("m|" + pkg + "|" + type + "|" + amountCents + "|" + currency
                    + "|" + cp + "|" + minute,
                    WEAK_SUPPRESS_TTL_MS, "minute_time");
        }

        // 4) 无订单号且无可靠交易时间：仅在同一支付访问短窗口内去重，10 秒后一律放行新交易。
        return new Decision("f|" + pkg + "|" + visitTag + "|" + type + "|" + amountCents
                + "|" + currency + "|" + cp,
                WEAK_SUPPRESS_TTL_MS, "fallback_visit");
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static String cleanOrderToken(String s) {
        String t = clean(s);
        if (t.length() < MIN_RELIABLE_ORDER_ID_LEN) return "";
        if (DATE_LIKE_TOKEN.matcher(t).matches()) return "";
        return t.toLowerCase(Locale.ROOT);
    }

    private static String normalizeCurrency(String currencySymbol) {
        String c = clean(currencySymbol).toLowerCase(Locale.ROOT);
        if (c.isEmpty() || "¥".equals(c) || "￥".equals(c) || "元".equals(c)
                || "cny".equals(c) || "rmb".equals(c)) {
            return "cny";
        }
        return c;
    }

    /** 归一化交易对方空白与大小写，便于跨渠道相同文本合并（不做模糊语义改写）。 */
    private static String normalizeCounterparty(String s) {
        if (s == null) return "";
        return s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
