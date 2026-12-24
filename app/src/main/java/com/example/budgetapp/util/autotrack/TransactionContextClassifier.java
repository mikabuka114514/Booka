package com.example.budgetapp.util.autotrack;

import java.util.List;

/**
 * Classifies the semantic context of a captured payment/order page so realtime settlement
 * events, historical bill details, pre-payment confirmations, pending collections,
 * post-order pages and promotion screens are never conflated.
 */
public final class TransactionContextClassifier {

    /** Default window within which a timestamped terminal receipt counts as realtime. */
    public static final long DEFAULT_REALTIME_WINDOW_MILLIS = 10L * 60L * 1000L;

    public enum ContextType {
        REALTIME_TRANSACTION,
        HISTORICAL_BILL,
        PRE_PAYMENT_CONFIRM,
        PENDING_COLLECTION,
        POST_ORDER_PAGE,
        PROMOTION_PAGE,
        UNKNOWN
    }

    public static final class Classification {
        public final ContextType type;
        public final boolean isHistorical;
        public final boolean allowsConfirmation;
        /** 是否允许自动弹确认窗（仅实时交易终态为 true；历史详情页仅支持主动手动确认）。 */
        public final boolean allowsAutoPopup;
        public final String reason;

        Classification(ContextType type, boolean isHistorical, boolean allowsConfirmation, String reason) {
            this(type, isHistorical, allowsConfirmation, allowsConfirmation && !isHistorical, reason);
        }

        Classification(ContextType type, boolean isHistorical, boolean allowsConfirmation,
                       boolean allowsAutoPopup, String reason) {
            this.type = type;
            this.isHistorical = isHistorical;
            this.allowsConfirmation = allowsConfirmation;
            this.allowsAutoPopup = allowsAutoPopup;
            this.reason = reason == null ? "" : reason;
        }
    }

    private static final String[] PRE_PAYMENT_PHRASES = {
            "确认付款", "确认支付", "立即支付", "去支付", "待付款", "待支付",
            "未付款", "未支付", "等待支付", "请完成支付", "请输入支付密码",
            "请输入多多钱包密码", "多多钱包密码", "密码输入框", "指纹支付"
    };

    private static final String[] PENDING_COLLECTION_PHRASES = {
            "待收款", "待对方收款", "等待对方收款", "等待收款", "待确认收款",
            "待确认收货", "对方未收款", "点击收款"
    };

    private static final String[] BILL_LIST_MARKERS = {
            "全部账单", "账单列表"
    };

    private static final String[] HISTORICAL_MARKERS = {
            "账单详情", "历史账单", "交易明细", "收支明细",
            "月账单", "交易详情"
    };

    private static final String[] POST_ORDER_MARKERS = {
            "订单详情", "查看订单", "交易快照", "物流信息", "查看物流",
            "已发货", "配送中", "待发货", "申请售后", "再次购买"
    };

    private static final String[] PROMOTION_MARKERS = {
            "累计为你省", "本单已省", "领券中心", "立即领取", "抢券",
            "限时优惠", "砍一刀", "满减活动", "优惠活动", "去逛逛"
    };

    private static final String[] TERMINAL_RECEIPT_MARKERS = {
            "支付成功", "付款成功", "交易成功", "消费成功", "扣款成功",
            "收款成功", "收款到账", "到账成功", "已到账", "转账成功",
            "退款成功", "退款到账", "已全额退款", "支付完成", "付款完成"
    };

    private TransactionContextClassifier() {
    }

    public static Classification classify(List<String> lines, long transactionTimeMillis, long nowMillis) {
        return classify(joinLines(lines), transactionTimeMillis, nowMillis, DEFAULT_REALTIME_WINDOW_MILLIS);
    }

    public static Classification classify(String text, long transactionTimeMillis, long nowMillis) {
        return classify(text, transactionTimeMillis, nowMillis, DEFAULT_REALTIME_WINDOW_MILLIS);
    }

    public static Classification classify(
            String text,
            long transactionTimeMillis,
            long nowMillis,
            long realtimeWindowMillis) {
        String normalized = text == null ? "" : text.trim();
        if (normalized.isEmpty()) {
            return new Classification(ContextType.UNKNOWN, false, false, "页面文本为空");
        }

        NormalizedTransaction.Status status = TransactionStatusResolver.resolve(normalized);
        boolean terminalSuccess = TransactionStatusResolver.isTerminalSuccess(status);

        // Pre-payment / pending collection must never be treated as completed transactions.
        if (containsAny(normalized, PENDING_COLLECTION_PHRASES) && !terminalSuccess) {
            return new Classification(ContextType.PENDING_COLLECTION, false, false, "待收款/待确认页面");
        }
        if (containsAny(normalized, PRE_PAYMENT_PHRASES) && !terminalSuccess) {
            return new Classification(ContextType.PRE_PAYMENT_CONFIRM, false, false, "支付确认/待付款页面");
        }

        // Promotion-only screens without a terminal receipt must not trigger bookkeeping.
        if (containsAny(normalized, PROMOTION_MARKERS) && !containsAny(normalized, TERMINAL_RECEIPT_MARKERS)) {
            return new Classification(ContextType.PROMOTION_PAGE, false, false, "优惠/活动页面");
        }

        boolean explicitTimeOld = transactionTimeMillis > 0L
                && nowMillis > 0L
                && realtimeWindowMillis > 0L
                && (nowMillis - transactionTimeMillis) > realtimeWindowMillis;

        // Post-order logistics/after-sales pages without explicit detail receipt stay ignored.
        if (containsAny(normalized, POST_ORDER_MARKERS)
                && !containsAny(normalized, HISTORICAL_MARKERS)
                && !containsAny(normalized, TERMINAL_RECEIPT_MARKERS)) {
            return new Classification(ContextType.POST_ORDER_PAGE, false, false, "订单/物流页面");
        }

        // Bill list screens ("全部账单") are never single-transaction confirmations or auto-popups.
        if (containsAny(normalized, BILL_LIST_MARKERS) && !containsAny(normalized, HISTORICAL_MARKERS)) {
            return new Classification(ContextType.HISTORICAL_BILL, true, false, false, "账单列表页");
        }

        // Historical bill details (explicit bill-detail label or terminal receipt older than window).
        if (terminalSuccess && (explicitTimeOld || containsAny(normalized, HISTORICAL_MARKERS))) {
            String reason = explicitTimeOld ? "历史账单（交易时间早于当前实时窗口）" : "账单/交易详情页";
            return new Classification(ContextType.HISTORICAL_BILL, true, true, false, reason);
        }

        if (terminalSuccess) {
            return new Classification(ContextType.REALTIME_TRANSACTION, false, true, true, "实时交易终态页");
        }

        if (containsAny(normalized, POST_ORDER_MARKERS)) {
            return new Classification(ContextType.POST_ORDER_PAGE, false, false, "订单/物流页面");
        }

        if (containsAny(normalized, HISTORICAL_MARKERS)) {
            return new Classification(ContextType.HISTORICAL_BILL, true, false, "历史账单页（未确认终态）");
        }

        return new Classification(ContextType.UNKNOWN, false, false, "无法确定页面上下文");
    }

    private static String joinLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            if (line == null) continue;
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(trimmed);
        }
        return sb.toString();
    }

    private static boolean containsAny(String text, String[] phrases) {
        for (String phrase : phrases) {
            if (phrase != null && !phrase.isEmpty() && text.contains(phrase)) {
                return true;
            }
        }
        return false;
    }
}
