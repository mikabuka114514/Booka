package com.example.budgetapp.util.autotrack;

/**
 * Conservative terminal-status resolver shared by channel parsers.
 *
 * <p>Precedence:
 * <ol>
 *   <li>Password/biometric verification prompts veto any success phrase and return PENDING;</li>
 *   <li>Explicit failure / closed states return FAILED; cancelled / revoked states return CANCELLED;</li>
 *   <li>Refund-pending returns REFUND_PENDING before terminal REFUND_SUCCESS;</li>
 *   <li>Standalone pre-payment state lines (excluding other participants' pending rows) veto generic
 *       SUCCESS and return PENDING;</li>
 *   <li>Terminal SUCCESS wins over stale intermediate processing labels;</li>
 *   <li>Otherwise pending payment returns PENDING, processing returns PROCESSING, and unknown text
 *       stays UNKNOWN.</li>
 * </ol></p>
 */
public final class TransactionStatusResolver {

    /** 密码/生物验证/安全键盘提示：最高优先级否决终态，保守返回 PENDING（禁止自动入账或确认）。 */
    private static final String[] SECURITY_OR_AUTH_VETO = {
            "请输入支付密码", "输入支付密码", "请输入多多钱包密码", "多多钱包密码",
            "密码输入框", "使用密码", "指纹支付", "面容支付",
            "指纹验证", "面容验证", "人脸验证", "安全键盘", "密码键盘"
    };

    private static final String[] FAILED = {
            "支付失败", "付款失败", "交易失败", "扣款失败", "还款失败",
            "交易关闭", "订单关闭", "已关闭"
    };

    private static final String[] CANCELLED = {
            "支付已取消", "订单已取消", "已取消", "交易撤销", "已撤销", "扣款撤销", "已解冻"
    };

    private static final String[] REFUND_PENDING = {
            "退款申请中", "退款处理中", "退款待处理", "退款中", "等待退款"
    };

    private static final String[] REFUND_SUCCESS = {
            "退款成功", "退款到账", "已全额退款", "已退款", "钱款已退回", "退货退款成功"
    };

    /** 独立行级待支付状态词（用于拦截“待付款 + 历史支付成功”共存页，同时避开“其他成员待支付”）。 */
    private static final String[] STANDALONE_PRE_PAYMENT = {
            "待付款", "待支付", "未付款", "未支付", "立即支付", "确认支付",
            "确认付款", "去支付", "等待支付", "请完成支付"
    };

    private static final String[] OTHER_PARTY_PREFIXES = {
            "其他成员", "其他参与", "他人", "对方", "好友"
    };

    private static final String[] PRE_PAYMENT_OR_PENDING = {
            "待付款", "待支付", "未付款", "未支付", "立即支付", "确认支付",
            "确认付款", "去支付", "等待支付", "请完成支付",
            "等待付款", "等待对方付款", "收款中", "冻结成功",
            "待对方收款", "等待对方收款", "待扣款", "等待扣款"
    };

    private static final String[] PROCESSING = {
            "支付中", "付款中", "扣款处理中", "交易处理中", "银行处理中"
    };

    private static final String[] SUCCESS = {
            "支付成功", "付款成功", "交易成功", "消费成功", "扣款成功",
            "收款成功", "已收款", "收款到账", "到账成功", "已到账",
            "已支付", "已付款", "扣款已成功", "已扣款",
            "已存入零钱", "已转入零钱", "支付完成", "付款完成", "交易完成", "入账成功",
            "转账成功", "转出成功", "提现成功", "充值成功", "还款成功",
            "资金划转成功", "账户互转成功"
    };

    private TransactionStatusResolver() {
    }

    public static NormalizedTransaction.Status resolve(String... evidence) {
        if (evidence == null || evidence.length == 0) {
            return NormalizedTransaction.Status.UNKNOWN;
        }
        StringBuilder text = new StringBuilder();
        boolean hasStandalonePrePayment = false;
        for (String item : evidence) {
            if (item == null) continue;
            String trimmed = item.trim();
            if (trimmed.isEmpty()) continue;
            if (text.length() > 0) text.append('\n');
            text.append(trimmed);
            if (!hasStandalonePrePayment && isStandalonePrePaymentEvidence(trimmed)) {
                hasStandalonePrePayment = true;
            }
        }
        String all = text.toString();
        if (all.isEmpty()) return NormalizedTransaction.Status.UNKNOWN;

        if (containsAny(all, SECURITY_OR_AUTH_VETO)) return NormalizedTransaction.Status.PENDING;
        if (containsAny(all, REFUND_PENDING)) return NormalizedTransaction.Status.REFUND_PENDING;
        // 退款完成页常同时带有「交易关闭」（如淘宝/拼多多/支付宝），需优先判 REFUND_SUCCESS
        if (containsAny(all, REFUND_SUCCESS)) return NormalizedTransaction.Status.REFUND_SUCCESS;
        if (containsAny(all, FAILED)) return NormalizedTransaction.Status.FAILED;
        if (containsAny(all, CANCELLED)) return NormalizedTransaction.Status.CANCELLED;
        if (hasStandalonePrePayment) return NormalizedTransaction.Status.PENDING;
        if (containsAny(all, SUCCESS)) return NormalizedTransaction.Status.SUCCESS;
        if (containsAny(all, PRE_PAYMENT_OR_PENDING)) return NormalizedTransaction.Status.PENDING;
        if (containsAny(all, PROCESSING)) return NormalizedTransaction.Status.PROCESSING;
        return NormalizedTransaction.Status.UNKNOWN;
    }

    private static boolean isStandalonePrePaymentEvidence(String text) {
        int start = 0;
        int len = text.length();
        while (start < len) {
            int end = text.indexOf('\n', start);
            if (end < 0) end = len;
            String line = text.substring(start, end).trim();
            start = end + 1;
            if (line.isEmpty() || line.length() > 16) continue;
            if (containsAny(line, OTHER_PARTY_PREFIXES)) continue;
            for (String phrase : STANDALONE_PRE_PAYMENT) {
                if (line.equals(phrase) || line.startsWith(phrase + ":") || line.startsWith(phrase + "：")
                        || line.endsWith(phrase)) {
                    return true;
                }
                if (line.startsWith(phrase + " ") && !containsAmountToken(line)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsAmountToken(String line) {
        return line.indexOf('¥') >= 0 || line.indexOf('￥') >= 0 || line.indexOf('元') >= 0;
    }

    public static boolean isTerminalSuccess(NormalizedTransaction.Status status) {
        return status == NormalizedTransaction.Status.SUCCESS
                || status == NormalizedTransaction.Status.REFUND_SUCCESS;
    }

    private static boolean containsAny(String text, String[] phrases) {
        for (String phrase : phrases) {
            if (phrase != null && !phrase.isEmpty() && text.contains(phrase)) return true;
        }
        return false;
    }
}
