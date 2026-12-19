package com.example.budgetapp.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 账单备注（remark）文本处理。
 *
 * <p>微信/支付宝流水导入时，早期版本会把「交易单号」拼进备注用于去重，导致明细列表里每行都跟着
 * 一长串 {@code · 单号 202612150200700115...}。单号只在导入去重时有用，展示层不应该出现，
 * 因此统一在这里做剥离：</p>
 *
 * <ul>
 *   <li>以 {@code · } 分段，整段是「单号 123456」的段直接丢弃；</li>
 *   <li>段内夹带「单号 123456」的（如「转账红包 单号 123」）只删编号，保留其余文字；</li>
 *   <li>没有单号时原样返回，不会影响手写备注。</li>
 * </ul>
 */
public final class RemarkText {

    /** 单号段：可带「交易/商户/商家/付款/收款/转账/支付/退款」前缀，编号至少 6 位字母数字。 */
    private static final Pattern ORDER_NO_SEGMENT = Pattern.compile(
            "^(?:交易|商户|商家|付款|收款|转账|支付|退款|商家)?单号\\s*[:：]?\\s*[A-Za-z0-9\\-]{6,}$");

    private static final Pattern ORDER_NO_INLINE = Pattern.compile(
            "\\s*(?:交易|商户|商家|付款|收款|转账|支付|退款)?单号\\s*[:：]?\\s*[A-Za-z0-9\\-]{6,}");

    private static final String SEPARATOR = " · ";

    private RemarkText() {
    }

    /** 去掉备注里的交易单号，返回可直接展示的文本；无变化时返回原串。 */
    public static String stripOrderNo(String remark) {
        if (remark == null) return null;
        String text = remark.trim();
        if (text.isEmpty() || !text.contains("单号")) return remark;

        String[] parts = text.split("\\s*·\\s*");
        List<String> kept = new ArrayList<>(parts.length);
        boolean changed = false;
        for (String part : parts) {
            String p = part.trim();
            if (p.isEmpty()) {
                changed = true;
                continue;
            }
            if (ORDER_NO_SEGMENT.matcher(p).matches()) {
                changed = true;
                continue;
            }
            String stripped = ORDER_NO_INLINE.matcher(p).replaceAll("").trim();
            if (!stripped.equals(p)) changed = true;
            if (!stripped.isEmpty()) kept.add(stripped);
        }
        if (!changed) return remark;
        if (kept.isEmpty()) return "";
        return String.join(SEPARATOR, kept);
    }

    /** 判断备注里是否带交易单号。 */
    public static boolean hasOrderNo(String remark) {
        if (remark == null || !remark.contains("单号")) return false;
        return ORDER_NO_INLINE.matcher(remark).find();
    }
}