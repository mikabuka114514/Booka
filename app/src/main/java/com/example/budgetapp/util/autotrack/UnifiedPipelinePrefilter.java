package com.example.budgetapp.util.autotrack;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 统一管道提交后台 {@code ParsedBill.Parser.parse} 前的轻量信号预筛与回退重解析判断（纯 Java，可纯 JVM 单测）。
 *
 * <p>预筛采用宽松并集策略：渠道自身 {@link ChannelRule#hasBillSignal}、常见账单标题/字段词、
 * 金额+交易上下文词、银行详情线索任一满足即放行，只在页面完全不含账单线索（如视频流、地图、新闻、
 * 商家列表）时跳过整页正则解析，避免误杀正常账单页。</p>
 */
public final class UnifiedPipelinePrefilter {

    private static final Pattern MONEY_AMOUNT_PATTERN = Pattern.compile("(?:[¥￥]\\s*\\d+|\\d+\\.\\d{1,2})");
    private static final Pattern DELTA_VALUE_PATTERN =
            Pattern.compile("[\\d¥￥元]|金额|订单号|单号|时间|支出|收入|付款|收款|消费|实付|入账|退款");
    private static final String[] STRONG_BILL_HINTS = {
            "账单详情", "交易详情", "支付详情", "订单详情", "消费详情", "转账详情", "收款详情",
            "退款详情", "收支详情", "支付成功", "付款成功", "交易成功", "收款成功", "转账成功",
            "已收款", "支付时间", "交易时间", "创建时间", "付款方式", "支付方式", "交易单号", "订单号"
    };
    private static final String[] BILL_CONTEXT_WORDS = {
            "账单", "交易", "支付", "付款", "收款", "转账", "退款", "消费", "充值", "提现",
            "红包", "金额", "实付", "实收"
    };

    private UnifiedPipelinePrefilter() {
    }

    /** 判断该页文本是否值得提交后台统一正则解析（true=放行，false=直接交给后续规则兜底）。 */
    public static boolean shouldSubmitParse(ChannelRule channel, String text,
                                            List<String> valueLines, List<String> rawLines) {
        if (text == null || text.trim().isEmpty()) return false;
        if (channel != null && channel.hasBillSignal(text)) return true;

        for (String hint : STRONG_BILL_HINTS) {
            if (text.contains(hint)) return true;
        }
        if (MONEY_AMOUNT_PATTERN.matcher(text).find()) {
            for (String word : BILL_CONTEXT_WORDS) {
                if (text.contains(word)) return true;
            }
        }
        List<String> hintLines = (valueLines != null && !valueLines.isEmpty()) ? valueLines : rawLines;
        if (hintLines != null && !hintLines.isEmpty()) {
            BankDetailRules.Evidence hint = BankDetailRules.detect(hintLines);
            if (BankDetailRules.hasOcrFallbackHint(hint)) return true;
        }
        return false;
    }

    /**
     * 当首轮基于仅 text 的 valueLines 解析失败时，判断是否需要回退用含 contentDescription 的 rawLines 重解析。
     * 只有 rawLines 中存在「valueLines 完全没有出现、且携带金额/数字/时间/单号线索」的差集行时才值得重跑，
     * 避免非账单页因几个图标 desc 差异而白跑一次完整正则解析。
     */
    public static boolean shouldRetryWithRawLines(List<String> valueLines, List<String> rawLines) {
        if (valueLines == null || valueLines.isEmpty() || rawLines == null || rawLines.isEmpty()) return false;
        if (rawLines.size() <= valueLines.size()) return false;
        Set<String> valueSet = new HashSet<>(valueLines);
        for (String line : rawLines) {
            if (line == null || line.trim().isEmpty()) continue;
            String trimmed = line.trim();
            if (!valueSet.contains(trimmed) && DELTA_VALUE_PATTERN.matcher(trimmed).find()) return true;
        }
        return false;
    }

    /** 与 SelectToSpeakService.isCompatibleOcrResultClass 同签名的类名兼容判定接口（避免包反向依赖）。 */
    @FunctionalInterface
    public interface ClassCompat {
        boolean isCompatible(String packageName, String capturedClassName, String currentClassName);
    }

    /**
     * 判断异步解析完成时页面是否仍停留在原页面（与统一管道 OCR 分支 1565–1575 行判定规则一致）：
     * 当前包名等于原包名（或本应用确认弹窗遮挡在上方），且 Activity 类名与捕获时兼容。
     */
    public static boolean isSamePageForResult(String capturedPackage, String currentPackage,
                                              String capturedClassName, String currentClassName,
                                              boolean confirmOverlayOnTop, ClassCompat classCompat) {
        String curPkg = currentPackage == null ? "" : currentPackage;
        if (!capturedPackage.equals(curPkg) && !confirmOverlayOnTop) return false;
        if (confirmOverlayOnTop) return true;
        return classCompat == null || classCompat.isCompatible(capturedPackage, capturedClassName, currentClassName);
    }
}
