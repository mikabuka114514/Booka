package com.example.budgetapp.ai;

import com.example.budgetapp.recognition.RecognitionRulePack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 账单页面模板识别与 ROI 二次识别决策。
 *
 * <p>PP-OCRv6 small 全页识别之后，根据页面模板只挑出金额、时间、商户、账户等关键行，
 * 从原图按 ROI 裁出（带少量上下文并放大小字）再跑一次识别，用更高置信度的结果覆盖首轮结果。
 * 这样既能把首轮误识别的关键字段拉回来，又避免整页二次识别拖慢速度。</p>
 */
public final class OcrTemplateRefiner {
    public enum Template {
        BANK_DETAIL,
        ALIPAY_BILL,
        WECHAT_BILL,
        WECHAT_GROUP_PAY,
        UTILITY_BILL,
        GENERIC
    }

    private static final int MAX_REFINE_LINES = 12;
    private static final int MAX_UPSCALED_HEIGHT = 64;
    private static final Pattern DIGIT = Pattern.compile("\\d");
    private static final Pattern DATE_TIME_LIKE = Pattern.compile(
            "\\d{4}[-/.年]\\d{1,2}[-/.月]\\d{1,2}|\\d{1,2}[-/月]\\d{1,2}日?\\s*\\d{1,2}:\\d{2}");

    private static final String[] CRITICAL_KEYWORDS = {
            "金额", "时间", "商户", "收款", "付款", "支付", "账户", "余额", "附言", "备注",
            "利息", "提现", "原价", "优惠", "汇率", "群收款", "待支付", "已支付", "扣费",
            "房间", "用电", "交易单号", "订单号", "商品", "学校", "银行"
    };

    private OcrTemplateRefiner() {
    }

    /** 根据整页文本识别页面模板。仅用于决定是否走 ROI 二次识别，不改变解析规则。 */
    public static Template detectTemplate(String text) {
        if (text == null || text.isEmpty()) return Template.GENERIC;
        String t = text.replace(" ", "");
        if (t.contains("群收款")
                || (t.contains("已支付") && t.contains("未支付") && (t.contains("均摊") || t.contains("每份金额")))) {
            return Template.WECHAT_GROUP_PAY;
        }
        if (t.contains("扣费金额") || t.contains("扣费执行时间") || t.contains("用电量") || t.contains("预付费扣费")) {
            return Template.UTILITY_BILL;
        }
        if (t.contains("明细详情")
                || (t.contains("交易账户") && t.contains("交易时间") && (t.contains("记账日") || t.contains("账户余额")))) {
            return Template.BANK_DETAIL;
        }
        // 支付宝账单页里也可能出现内嵌的「交易详情」区块，因此「账单详情」模板优先于微信交易详情。
        if (t.contains("账单详情")
                || (t.contains("全部账单") && (t.contains("创建时间") || t.contains("支付时间")))
                || (t.contains("转账备注") && t.contains("对方账户"))) {
            return Template.ALIPAY_BILL;
        }
        if (t.contains("零钱提现") || (t.contains("微信支付") && t.contains("提现金额"))) {
            return Template.WECHAT_BILL;
        }
        if (t.contains("交易详情")
                && (t.contains("交易单号") || t.contains("支付时间") || t.contains("商户全称") || t.contains("当前状态"))) {
            return Template.WECHAT_BILL;
        }
        return Template.GENERIC;
    }

    /**
     * 挑选需要二次识别的行索引；按优先级取前 {@value #MAX_REFINE_LINES} 行，返回升序索引。
     */
    public static List<Integer> selectRefinementIndices(String previewText, List<OcrLineBox> boxes) {
        if (boxes == null || boxes.isEmpty()) return Collections.emptyList();
        if (detectTemplate(previewText) == Template.GENERIC) return Collections.emptyList();

        List<int[]> candidates = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            OcrLineBox box = boxes.get(i);
            if (box == null) continue;
            String text = box.text == null ? "" : box.text.trim();
            if (text.isEmpty() || RecognitionRulePack.isOcrUiNoise(text)) continue;
            int priority = -1;
            if (box.confidence < 0.80f) {
                priority = 0;
            } else if (text.indexOf('¥') >= 0 || text.indexOf('￥') >= 0
                    || DATE_TIME_LIKE.matcher(text).find()) {
                // 金额行与日期时间行最关键，优先于普通含数字/关键字的字段行。
                priority = 1;
            } else if (containsCriticalKeyword(text)) {
                priority = 2;
            } else if (DIGIT.matcher(text).find()) {
                priority = 3;
            } else if (box.confidence < 0.93f) {
                priority = 4;
            }
            if (priority >= 0) candidates.add(new int[]{priority, i});
        }
        if (candidates.isEmpty()) return Collections.emptyList();

        Collections.sort(candidates, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                int byPriority = Integer.compare(a[0], b[0]);
                return byPriority != 0 ? byPriority : Integer.compare(a[1], b[1]);
            }
        });
        List<Integer> selected = new ArrayList<>();
        int limit = Math.min(MAX_REFINE_LINES, candidates.size());
        for (int i = 0; i < limit; i++) selected.add(candidates.get(i)[1]);
        Collections.sort(selected);
        return selected;
    }

    private static boolean containsCriticalKeyword(String text) {
        for (String keyword : CRITICAL_KEYWORDS) {
            if (text.contains(keyword)) return true;
        }
        return false;
    }

    /**
     * 在原图上为一行扩展 ROI（带少量上下文）；返回 {left, top, right, bottom}，已裁剪到图内。
     */
    public static int[] expandRoi(OcrLineBox box, int bitmapWidth, int bitmapHeight) {
        int w = Math.max(1, box.right - box.left);
        int h = Math.max(1, box.bottom - box.top);
        int padX = Math.max(6, Math.min(24, Math.round(w * 0.06f)));
        int padY = Math.max(3, Math.min(10, Math.round(h * 0.10f)));
        int left = Math.max(0, box.left - padX);
        int top = Math.max(0, box.top - padY);
        int right = Math.min(bitmapWidth, box.right + padX);
        int bottom = Math.min(bitmapHeight, box.bottom + padY);
        if (right - left < 4) right = Math.min(bitmapWidth, left + 4);
        if (bottom - top < 4) bottom = Math.min(bitmapHeight, top + 4);
        return new int[]{left, top, right, bottom};
    }

    /** 小字 ROI 先放大到 64px 高，再交给识别模型缩放到 48px，减少直接插值造成的笔画糊化。 */
    public static int upscaledHeightFor(int cropHeight) {
        if (cropHeight <= 0) return MAX_UPSCALED_HEIGHT;
        return cropHeight < MAX_UPSCALED_HEIGHT ? MAX_UPSCALED_HEIGHT : cropHeight;
    }

    /**
     * 是否采用 ROI 二次识别结果覆盖首轮。
     * 保守原则：新结果非空、置信度不明显变差，并且只在文本更长、置信度明显更高或补回日期分隔空格时替换。
     */
    public static boolean shouldAcceptRefinement(String oldText, float oldConf,
                                                 String newText, float newConf) {
        if (newText == null || newText.trim().isEmpty()) return false;
        String oldT = oldText == null ? "" : oldText.trim();
        String newT = newText.trim();
        if (newT.equals(oldT)) return newConf > oldConf + 0.01f;
        if (newConf < 0.45f) return false;

        // 补回日期与时间之间漏掉的空格：数字完全一致，新结果不再粘连，更符合规范。
        if (sameDigits(oldT, newT) && OcrFieldPostProcessor.hasCompactDateTime(oldT)
                && !OcrFieldPostProcessor.hasCompactDateTime(newT)) {
            return newConf >= oldConf - 0.08f;
        }
        if (newConf >= oldConf + 0.06f && newT.length() >= oldT.length()) {
            return true;
        }
        if (newConf >= oldConf - 0.03f && newT.length() >= oldT.length() + 2) {
            return true;
        }
        return oldConf < 0.80f && newConf >= oldConf + 0.03f && newT.length() >= oldT.length();
    }

    private static boolean sameDigits(String a, String b) {
        int i = 0, j = 0;
        while (true) {
            while (i < a.length() && !Character.isDigit(a.charAt(i))) i++;
            while (j < b.length() && !Character.isDigit(b.charAt(j))) j++;
            if (i >= a.length() || j >= b.length()) return i >= a.length() && j >= b.length();
            if (a.charAt(i) != b.charAt(j)) return false;
            i++;
            j++;
        }
    }
}