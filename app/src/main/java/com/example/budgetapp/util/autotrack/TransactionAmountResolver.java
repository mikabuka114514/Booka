package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves raw amount candidates into semantic amount roles.
 *
 * <p>This class is intentionally conservative: AMOUNT_DUE, ORIGINAL, DISCOUNT, COUPON,
 * PLATFORM_SUBSIDY, REFUND and FEE never populate actualPaid. Multiple distinct paid values
 * are reported as a conflict and leave actualPaid unset; the resolver never sums discounts.</p>
 */
public final class TransactionAmountResolver {

    private static final Pattern AMOUNT_TOKEN_PATTERN = Pattern.compile(
            "[+＋\\-－−]?\\s*[¥￥$]\\s*[+＋\\-－−]?\\s*(?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?(?![\\d.]|[,，]\\d)"
                    + "|[+＋\\-－−]?\\s*(?:\\d{1,3}(?:[,，]\\d{3})+|\\d+)(?:\\.\\d{1,2})?\\s*(?:元|块钱|块)");

    private static final String[] DUE_WORDS = {
            "应付", "待支付金额", "待付款金额", "需支付", "尚需支付", "还需支付"
    };
    private static final String[] ORIGINAL_WORDS = {
            "原价", "商品原价", "订单原价", "划线价"
    };
    private static final String[] ORDER_TOTAL_WORDS = {
            "订单金额", "商品金额", "商品总价", "订单总额"
    };
    private static final String[] COUPON_WORDS = {
            "优惠券", "立减券", "券抵扣", "优惠券抵扣", "平台券", "店铺券", "红包抵扣"
    };
    private static final String[] SUBSIDY_WORDS = {
            "平台补贴", "商家补贴", "政府补贴", "补贴金额"
    };
    private static final String[] DISCOUNT_WORDS = {
            "优惠", "已优惠", "立减", "满减", "减免", "折扣", "抵扣",
            "已省", "本单已省", "累计为你省", "累计节省", "累计已省",
            "为你省", "节省", "省下"
    };
    private static final String[] REFUND_WORDS = {
            "退款金额", "退款成功", "退款到账", "退回金额", "钱款已退回", "已退款"
    };
    private static final String[] EXPENSE_COUPON_WORDS = {
            "红包", "立减金", "随机减"
    };
    private static final String[] FEE_WORDS = {
            "服务费", "手续费", "运费", "附加费"
    };
    private static final String[] PAID_WORDS = {
            "实付款", "实付金额", "实际支付", "实际付款", "实付", "已支付", "已付款",
            "支付成功", "付款成功", "扣款成功", "已扣款", "消费成功", "付款完成",
            "支付金额", "交易金额", "消费金额", "扣款金额",
            "充值金额", "还款金额", "转账金额", "转出金额", "提现金额", "划转金额"
    };
    private static final String[] GENERIC_SETTLED_WORDS = {
            "交易成功", "交易完成", "已完成"
    };
    private static final String[] RECEIVED_WORDS = {
            "实收金额", "实收", "到账金额", "收款金额", "收入金额",
            "收款成功", "已收款", "收款到账", "到账成功", "已到账", "已存入零钱"
    };

    private TransactionAmountResolver() {
    }

    public static NormalizedTransaction.AmountBreakdown resolve(
            List<String> lines,
            NormalizedTransaction.Status status,
            NormalizedTransaction.Direction direction) {
        return resolve(lines, status, direction, "CNY", "shared_text_parser");
    }

    public static NormalizedTransaction.AmountBreakdown resolve(
            List<String> lines,
            NormalizedTransaction.Status status,
            NormalizedTransaction.Direction direction,
            String currencyCode,
            String source) {
        return resolveWithCandidates(lines, status, direction, currencyCode, source, null);
    }

    static NormalizedTransaction.AmountBreakdown resolveWithCandidates(
            List<String> lines,
            NormalizedTransaction.Status status,
            NormalizedTransaction.Direction direction,
            String currencyCode,
            String source,
            List<AmountRules.AmountCandidate> precomputedCandidates) {
        NormalizedTransaction.AmountBreakdown.Builder out =
                NormalizedTransaction.AmountBreakdown.builder();
        if (lines == null || lines.isEmpty()) {
            return out.resolutionReason("没有金额文本").build();
        }

        List<AmountRules.AmountCandidate> candidates = precomputedCandidates != null
                ? precomputedCandidates : AmountRules.findAmountCandidates(lines);
        if (candidates.isEmpty()) {
            return out.resolutionReason("没有有效金额候选").build();
        }

        List<NormalizedTransaction.Money> paid = new ArrayList<>();
        List<NormalizedTransaction.Money> received = new ArrayList<>();
        List<NormalizedTransaction.Money> due = new ArrayList<>();
        List<NormalizedTransaction.Money> original = new ArrayList<>();
        List<NormalizedTransaction.Money> discounts = new ArrayList<>();
        List<NormalizedTransaction.Money> coupons = new ArrayList<>();
        List<NormalizedTransaction.Money> subsidies = new ArrayList<>();
        List<NormalizedTransaction.Money> refunds = new ArrayList<>();
        List<NormalizedTransaction.Money> fees = new ArrayList<>();
        List<NormalizedTransaction.Money> unknown = new ArrayList<>();

        for (AmountRules.AmountCandidate candidate : candidates) {
            if (candidate == null || !(candidate.value > 0d)) continue;
            String context = contextFor(lines, candidate);
            NormalizedTransaction.AmountRole role = classify(candidate, context, status, direction);
            NormalizedTransaction.Money money;
            try {
                String majorText = java.math.BigDecimal.valueOf(candidate.value)
                        .stripTrailingZeros().toPlainString();
                money = NormalizedTransaction.Money.parseMajor(majorText, currencyCode);
            } catch (RuntimeException e) {
                out.addEvidence(new NormalizedTransaction.AmountEvidence(
                        null, NormalizedTransaction.AmountRole.UNKNOWN,
                        context, candidate.line, source, candidate.lineIndex, 0d,
                        "金额格式或币种精度无效"));
                continue;
            }

            String exclusion = isNonPaidRole(role)
                    ? "该金额语义不是本笔实际支付金额" : "";
            out.addEvidence(new NormalizedTransaction.AmountEvidence(
                    money, role, context, candidate.line, source, candidate.lineIndex,
                    candidate.priority <= 1 ? 0.90d : (candidate.priority <= 3 ? 0.78d : 0.55d),
                    exclusion));

            switch (role) {
                case ACTUAL_PAID: paid.add(money); break;
                case ACTUAL_RECEIVED: received.add(money); break;
                case AMOUNT_DUE: due.add(money); break;
                case ORIGINAL: original.add(money); break;
                case DISCOUNT: discounts.add(money); break;
                case COUPON: coupons.add(money); break;
                case PLATFORM_SUBSIDY: subsidies.add(money); break;
                case REFUND: refunds.add(money); break;
                case FEE: fees.add(money); break;
                case UNKNOWN: unknown.add(money); break;
                default: break;
            }
        }

        // Conservative legacy fallback: on a terminal-success page, a single distinct
        // currency amount may be used only when there are no labelled due/original/discount/
        // coupon/subsidy/refund/fee amounts competing with it. This preserves old partial
        // accessibility pages that expose only "支付成功 + ¥6.00", without guessing between
        // a payable amount and a discount or original price.
        if (status == NormalizedTransaction.Status.SUCCESS
                && direction == NormalizedTransaction.Direction.EXPENSE
                && paid.isEmpty() && !unknown.isEmpty()
                && due.isEmpty() && original.isEmpty() && discounts.isEmpty()
                && coupons.isEmpty() && subsidies.isEmpty() && refunds.isEmpty() && fees.isEmpty()
                && !hasMultipleValues(unknown)) {
            paid.add(singleValue(unknown));
        } else if (status == NormalizedTransaction.Status.SUCCESS
                && direction == NormalizedTransaction.Direction.INCOME
                && received.isEmpty() && !unknown.isEmpty()
                && due.isEmpty() && original.isEmpty() && discounts.isEmpty()
                && coupons.isEmpty() && subsidies.isEmpty() && refunds.isEmpty() && fees.isEmpty()
                && !hasMultipleValues(unknown)) {
            received.add(singleValue(unknown));
        }

        boolean conflict = hasMultipleValues(paid) || hasMultipleValues(received);
        out.actualPaid(singleValue(paid))
                .actualReceived(singleValue(received))
                .amountDue(singleValue(due))
                .originalAmount(singleValue(original))
                .discount(singleValue(discounts))
                .coupon(singleValue(coupons))
                .platformSubsidy(singleValue(subsidies))
                .refund(singleValue(refunds))
                .fee(singleValue(fees))
                .conflict(conflict)
                .resolutionReason(conflict
                        ? "存在多个不同的实付/实收候选，金额保持未知"
                        : (singleValue(paid) != null ? "找到明确实付金额"
                        : (singleValue(received) != null ? "找到明确实收金额"
                        : "未找到可确认的实付/实收金额")));
        return out.build();
    }

    private static NormalizedTransaction.AmountRole classify(
            AmountRules.AmountCandidate candidate,
            String context,
            NormalizedTransaction.Status status,
            NormalizedTransaction.Direction direction) {
        if (containsAny(context, DUE_WORDS)) return NormalizedTransaction.AmountRole.AMOUNT_DUE;
        if (containsAny(context, ORIGINAL_WORDS)) return NormalizedTransaction.AmountRole.ORIGINAL;
        if (containsAny(context, COUPON_WORDS)) return NormalizedTransaction.AmountRole.COUPON;
        if (containsAny(context, SUBSIDY_WORDS)) return NormalizedTransaction.AmountRole.PLATFORM_SUBSIDY;
        if (direction == NormalizedTransaction.Direction.EXPENSE
                && containsAny(context, EXPENSE_COUPON_WORDS)) {
            return NormalizedTransaction.AmountRole.COUPON;
        }
        if (context.contains("优惠后")) {
            return NormalizedTransaction.AmountRole.ACTUAL_PAID;
        }
        if (containsAny(context, DISCOUNT_WORDS)) return NormalizedTransaction.AmountRole.DISCOUNT;
        if (containsAny(context, FEE_WORDS)) return NormalizedTransaction.AmountRole.FEE;
        if (containsAny(context, REFUND_WORDS)) return NormalizedTransaction.AmountRole.REFUND;
        int orderTotalEnd = lastMatchEnd(context, ORDER_TOTAL_WORDS);
        int receivedEnd = lastMatchEnd(context, RECEIVED_WORDS);
        if (direction == NormalizedTransaction.Direction.INCOME) {
            receivedEnd = Math.max(receivedEnd, lastTermEnd(context, "收入"));
        }
        int paidEnd = lastMatchEnd(context, PAID_WORDS);
        if (direction == NormalizedTransaction.Direction.EXPENSE) {
            paidEnd = Math.max(paidEnd, lastTermEnd(context, "支出"));
        }
        // Order-total labels (e.g. "订单金额") must not inherit an earlier status line
        // such as "自动付款成功" as ACTUAL_PAID; keep them UNKNOWN so a single unlabelled
        // no-discount order can still fall back conservatively while discounted bills never
        // conflict with the real signed settlement amount.
        if (orderTotalEnd >= 0 && orderTotalEnd > receivedEnd && orderTotalEnd > paidEnd) {
            return NormalizedTransaction.AmountRole.UNKNOWN;
        }
        if (receivedEnd >= 0) {
            return NormalizedTransaction.AmountRole.ACTUAL_RECEIVED;
        }
        if (paidEnd >= 0) {
            return NormalizedTransaction.AmountRole.ACTUAL_PAID;
        }
        if (containsAny(context, GENERIC_SETTLED_WORDS)) {
            return direction == NormalizedTransaction.Direction.INCOME
                    ? NormalizedTransaction.AmountRole.ACTUAL_RECEIVED
                    : (direction == NormalizedTransaction.Direction.EXPENSE
                    ? NormalizedTransaction.AmountRole.ACTUAL_PAID
                    : NormalizedTransaction.AmountRole.UNKNOWN);
        }

        if (status == NormalizedTransaction.Status.SUCCESS
                && direction == NormalizedTransaction.Direction.EXPENSE
                && candidate.negativeSign) {
            return NormalizedTransaction.AmountRole.ACTUAL_PAID;
        }
        if (status == NormalizedTransaction.Status.SUCCESS
                && direction == NormalizedTransaction.Direction.INCOME
                && candidate.positiveSign) {
            return NormalizedTransaction.AmountRole.ACTUAL_RECEIVED;
        }
        return NormalizedTransaction.AmountRole.UNKNOWN;
    }

    private static String contextFor(List<String> lines, AmountRules.AmountCandidate candidate) {
        int index = candidate == null ? -1 : candidate.lineIndex;
        if (index < 0 || index >= lines.size()) return "";
        String line = lines.get(index) == null ? "" : lines.get(index);
        int targetStart = candidate.matchStart;
        int targetEnd = candidate.matchEnd;

        // Split a multi-amount row at amount-token boundaries, not midpoints. A label
        // appearing after the first amount (e.g. "立减券") belongs to the next amount.
        Matcher matcher = AMOUNT_TOKEN_PATTERN.matcher(line);
        int previousEnd = -1;
        while (matcher.find()) {
            if (matcher.start() <= targetEnd && matcher.end() >= targetStart) {
                targetStart = matcher.start();
                targetEnd = matcher.end();
                break;
            }
            if (matcher.end() <= targetStart) previousEnd = matcher.end();
        }

        // Only text before the current amount can describe its semantic role. Start after
        // the preceding amount on this row so previous labels do not leak across candidates.
        int left = previousEnd >= 0 ? previousEnd : Math.max(0, targetStart - 28);
        int right = Math.min(line.length(), targetEnd);
        String local = line.substring(Math.min(left, right), right);

        StringBuilder context = new StringBuilder(local);
        // Inherit at most two prior label-only rows; stop at any earlier numeric row.
        for (int i = index - 1, taken = 0; i >= 0 && taken < 2; i--) {
            String previous = lines.get(i) == null ? "" : lines.get(i).trim();
            if (previous.isEmpty()) continue;
            if (containsDigit(previous)) break;
            context.insert(0, previous + " ");
            taken++;
        }
        return context.toString();
    }

    private static boolean containsDigit(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') return true;
        }
        return false;
    }
    private static boolean containsAny(String text, String[] terms) {
        if (text == null || text.isEmpty()) return false;
        for (String term : terms) {
            if (term != null && !term.isEmpty() && text.contains(term)) return true;
        }
        return false;
    }

    private static int lastMatchEnd(String text, String[] terms) {
        if (text == null || text.isEmpty()) return -1;
        int best = -1;
        for (String term : terms) {
            int end = lastTermEnd(text, term);
            if (end > best) best = end;
        }
        return best;
    }

    private static int lastTermEnd(String text, String term) {
        if (text == null || text.isEmpty() || term == null || term.isEmpty()) return -1;
        int idx = text.lastIndexOf(term);
        return idx >= 0 ? idx + term.length() : -1;
    }

    private static boolean isNonPaidRole(NormalizedTransaction.AmountRole role) {
        return role == NormalizedTransaction.AmountRole.AMOUNT_DUE
                || role == NormalizedTransaction.AmountRole.ORIGINAL
                || role == NormalizedTransaction.AmountRole.DISCOUNT
                || role == NormalizedTransaction.AmountRole.COUPON
                || role == NormalizedTransaction.AmountRole.PLATFORM_SUBSIDY
                || role == NormalizedTransaction.AmountRole.REFUND
                || role == NormalizedTransaction.AmountRole.FEE
                || role == NormalizedTransaction.AmountRole.UNKNOWN;
    }

    private static NormalizedTransaction.Money singleValue(List<NormalizedTransaction.Money> values) {
        if (values == null || values.isEmpty()) return null;
        NormalizedTransaction.Money first = values.get(0);
        for (int i = 1; i < values.size(); i++) {
            NormalizedTransaction.Money v = values.get(i);
            if (first == null ? v != null : !first.equals(v)) return null;
        }
        return first;
    }

    private static boolean hasMultipleValues(List<NormalizedTransaction.Money> values) {
        if (values == null || values.size() < 2) return false;
        NormalizedTransaction.Money first = values.get(0);
        for (int i = 1; i < values.size(); i++) {
            NormalizedTransaction.Money v = values.get(i);
            if (first == null ? v != null : !first.equals(v)) return true;
        }
        return false;
    }
}
