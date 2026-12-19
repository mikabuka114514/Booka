package com.example.budgetapp.util.statement;

/**
 * 微信 / 支付宝账单导出的单行标准化结果（纯 Java，便于 JVM 单测与复用）。
 *
 * <p>只负责“读取与清洗”：编码、表头、状态、方向、金额与交易单号。
 * 账务类型（第零层）与分类解析由导入层 / {@code DecisionEngine} 继续完成。</p>
 */
public final class StatementRow {

    /** 交易时间（毫秒），未识别为 -1。 */
    public long dateMillis = -1L;
    /** 金额（正数，已扣除可识别的部分退款金额）。 */
    public double amount = 0d;
    /** 收支方向：0 支出，1 收入，2 中性（收/支为 "/" 或 "不计收支"），-1 未知。 */
    public int direction = -1;
    /** 平台交易类型 / 交易分类（如「商户消费」「零钱通转入」「餐饮美食」）。 */
    public String platformType = "";
    /** 交易对方 / 商户。 */
    public String counterparty = "";
    /** 商品 / 商品说明。 */
    public String goods = "";
    /** 支付方式 / 收付款方式。 */
    public String paymentMethod = "";
    /** 当前状态 / 交易状态。 */
    public String status = "";
    /** 交易单号 / 交易订单号。 */
    public String orderId = "";
    /** 商户单号 / 商家订单号。 */
    public String merchantOrderId = "";
    /** 备注。 */
    public String remark = "";
    /** 来源："wechat" 或 "alipay"。 */
    public String source = "";
    /** 该行是否应跳过（已关闭、失败、已全额退款等）。 */
    public boolean skip = false;
    /** 跳过原因（用于导入摘要，不写库）。 */
    public String skipReason = "";
    /** 是否为退款类记录；退款不能记为收入。 */
    public boolean refund = false;

    /** 组装用于分类规则匹配的文本：交易对方 + 商品 + 平台交易类型 + 备注。 */
    public String subjectText() {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, counterparty);
        appendPart(sb, goods);
        appendPart(sb, platformType);
        appendPart(sb, remark);
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String value) {
        if (value == null) return;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return;
        if (sb.length() > 0) sb.append(' ');
        sb.append(trimmed);
    }

    @Override
    public String toString() {
        return "StatementRow{source=" + source
                + ", date=" + dateMillis
                + ", amount=" + amount
                + ", direction=" + direction
                + ", type='" + platformType + '\''
                + ", counter='" + counterparty + '\''
                + ", status='" + status + '\''
                + ", orderId='" + orderId + '\''
                + ", skip=" + skip + (skip ? "(" + skipReason + ")" : "")
                + '}';
    }
}