package com.example.budgetapp.util.autotrack;

/**
 * Conservative terminal-status resolver shared by channel parsers.
 *
 * <p>Pre-payment, pending, failed and refund-pending evidence takes precedence over generic
 * success text. Unknown text stays UNKNOWN; a number on an unknown-status page is not proof of
 * a completed transaction.</p>
 */
public final class TransactionStatusResolver {

    private static final String[] FAILED = {
            "支付失败", "付款失败", "交易失败", "扣款失败",
            "支付已取消", "订单已取消", "已取消", "交易撤销", "已撤销", "扣款撤销",
            "交易关闭", "订单关闭", "已关闭"
    };

    private static final String[] REFUND_PENDING = {
            "退款申请中", "退款处理中", "退款待处理", "退款中", "等待退款"
    };

    private static final String[] REFUND_SUCCESS = {
            "退款成功", "退款到账", "已全额退款", "已退款", "钱款已退回", "退货退款成功"
    };

    private static final String[] PRE_PAYMENT_OR_PENDING = {
            "待付款", "待支付", "未付款", "未支付", "立即支付", "确认支付",
            "确认付款", "去支付", "等待支付", "请完成支付", "支付中", "付款中",
            "待对方收款", "等待对方收款", "待扣款", "等待扣款", "扣款处理中",
            "交易处理中", "银行处理中", "请输入支付密码",
            "请输入多多钱包密码", "多多钱包密码", "密码输入框", "使用密码", "指纹支付"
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
        for (String item : evidence) {
            if (item == null || item.trim().isEmpty()) continue;
            if (text.length() > 0) text.append('\n');
            text.append(item.trim());
        }
        String all = text.toString();
        if (all.isEmpty()) return NormalizedTransaction.Status.UNKNOWN;

        // A terminal outcome wins over stale/intermediate labels that may remain in a
        // detail page or group-collection list. Explicit failures and refund-in-progress
        // still veto normal settlement; a final success resolves earlier "processing",
        // "waiting for payment" or other participants' pending labels.
        if (containsAny(all, FAILED)) return NormalizedTransaction.Status.FAILED;
        if (containsAny(all, REFUND_PENDING)) return NormalizedTransaction.Status.REFUND_PENDING;
        if (containsAny(all, REFUND_SUCCESS)) return NormalizedTransaction.Status.REFUND_SUCCESS;
        if (containsAny(all, SUCCESS)) return NormalizedTransaction.Status.SUCCESS;
        if (containsAny(all, PRE_PAYMENT_OR_PENDING)) return NormalizedTransaction.Status.PENDING;
        return NormalizedTransaction.Status.UNKNOWN;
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
