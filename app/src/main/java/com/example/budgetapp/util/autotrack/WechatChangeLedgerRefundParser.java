package com.example.budgetapp.util.autotrack;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 微信零钱明细「退款详情」页面解析器（纯 JVM 可测）。
 * 只匹配退款详情页强特征，并返回带 〔退款原流水:ID〕 弱关联标记的解析结果。
 */
public final class WechatChangeLedgerRefundParser {

    public static final String ORIGIN_TAG_PREFIX = "〔退款原流水:";
    public static final String ORIGIN_TAG_SUFFIX = "〕";

    private static final Pattern ORIGIN_ORDER_PATTERN = Pattern.compile(
            "(?:原交易单号|商户单号|交易单号|原订单号|原流水号)\\s*[:：]?\\s*([0-9A-Za-z_-]{8,})");

    private static final String[] REFUND_PAGE_TOKENS = {
            "微信退款", "退款详情", "退款金额", "已退款", "退回零钱", "退款到账"
    };

    /** 退款详情页强特征：防止账单列表/聊天页里偶然出现「微信退款」「已退款」就误抓顶部汇总金额。 */
    private static final String[] REFUND_DETAIL_EVIDENCE_TOKENS = {
            "退款详情", "退款金额", "退回零钱", "退款到账", "退款时间", "到账时间",
            "原交易单号", "原订单号", "原流水号", "交易单号", "商户单号", "当前状态"
    };

    private static final String[] NON_REFUND_GUARD_TOKENS = {
            "确认付款", "输入支付密码", "请输入密码", "指纹支付", "面容支付",
            "退款中", "退款处理中", "处理中", "退款失败", "待退款", "申请退款"
    };

    private WechatChangeLedgerRefundParser() {
    }

    public static final class Result {
        public final double amount;
        public final String merchant;
        public final String originTransactionId;
        public final String note;
        public final double confidence;

        public Result(double amount, String merchant, String originTransactionId, String note, double confidence) {
            this.amount = amount;
            this.merchant = merchant;
            this.originTransactionId = originTransactionId;
            this.note = note;
            this.confidence = confidence;
        }
    }

    public static Result parse(List<String> lines) {
        if (lines == null || lines.isEmpty()) return null;

        boolean hasRefundToken = false;
        boolean hasDetailEvidence = false;
        StringBuilder joined = new StringBuilder();
        String originId = "";
        String merchant = "";

        for (String raw : lines) {
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty()) continue;

            for (String guard : NON_REFUND_GUARD_TOKENS) {
                if (line.contains(guard)) {
                    return null;
                }
            }
            for (String token : REFUND_PAGE_TOKENS) {
                if (line.contains(token)) {
                    hasRefundToken = true;
                    break;
                }
            }
            if (!hasDetailEvidence) {
                for (String token : REFUND_DETAIL_EVIDENCE_TOKENS) {
                    if (line.contains(token)) {
                        hasDetailEvidence = true;
                        break;
                    }
                }
            }
            if (originId.isEmpty()) {
                Matcher m = ORIGIN_ORDER_PATTERN.matcher(line);
                if (m.find()) {
                    originId = m.group(1);
                }
            }
            if (merchant.isEmpty() && (line.startsWith("退款-") || line.startsWith("退款"))) {
                String cleaned = line.replaceFirst("^退款[-—:：\\s]*", "").trim();
                if (!cleaned.isEmpty() && !cleaned.equals("详情") && !cleaned.equals("金额")
                        && !cleaned.equals("到账") && !cleaned.equals("成功")) {
                    merchant = cleaned;
                }
            }
            if (joined.length() > 0) joined.append('\n');
            joined.append(line);
        }

        if (!hasRefundToken) return null;
        if (ParsedBill.isBillListPage(joined.toString())) return null;
        if (!hasDetailEvidence && originId.isEmpty()) return null;

        AmountRules.AmountCandidate candidate = AmountRules.findPrimaryAmount(lines);
        if (candidate == null || candidate.value <= 0d) return null;
        double amount = candidate.value;

        String note = merchant.isEmpty() ? "微信退款" : ("微信退款 · " + merchant);
        if (!originId.isEmpty()) {
            note = note + " " + ORIGIN_TAG_PREFIX + originId + ORIGIN_TAG_SUFFIX;
        }
        // 退款详情页一律走确认窗核对，置信度保持低于自动入账阈值 0.85
        return new Result(amount, merchant, originId, note, 0.78d);
    }

    public static String extractOriginTransactionId(String note) {
        if (note == null || note.isEmpty()) return "";
        int start = note.indexOf(ORIGIN_TAG_PREFIX);
        if (start < 0) return "";
        int idStart = start + ORIGIN_TAG_PREFIX.length();
        int end = note.indexOf(ORIGIN_TAG_SUFFIX, idStart);
        if (end <= idStart) return "";
        return note.substring(idStart, end).trim();
    }
}
