package com.example.budgetapp.util.autotrack;

import java.util.Arrays;
import java.util.Collections;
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
 *
 * <p>回退门控（{@link #shouldRetryWithRawLines}）只在「仅 text 行首轮解析失败」后的失败路径上调用：
 * 不猜增量行的内容（不再用金额/数字关键词白名单，方向词等语义 desc 会被漏掉），只要 rawLines 相对
 * valueLines 有非图标/按钮噪声的新增行就值得用含 contentDescription 的完整行重解析一次。</p>
 */
public final class UnifiedPipelinePrefilter {

    private static final Pattern MONEY_AMOUNT_PATTERN = Pattern.compile("(?:[¥￥]\\s*\\d+|\\d+\\.\\d{1,2})");
/** 纯 UI 图标/按钮类 contentDescription 噪声词：新增行仅命中这些时不触发回退重解析。 */
    private static final Set<String> ICON_NOISE_LINES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "返回", "关闭", "更多", "搜索", "分享", "菜单", "头像", "设置", "刷新", "收藏",
            "复制", "展开", "收起", "上一页", "下一页", "首页", "末页",
            "已勾选", "未勾选", "已选中", "未选中", "全选", "重试"
    )));

    /** 以这些后缀结尾的行视为纯图标/按钮描述（如「返回图标」「关闭按钮」「xxx图标」）。 */
    private static final String[] ICON_NOISE_SUFFIXES = {"图标", "按钮"};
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
     *
     * <p>调用方只在首轮解析失败（{@code !(isValid() && hasBillEvidence())}）后调用本方法，因此这里不再
     * 用「金额/数字/单号」关键词白名单猜增量行有没有价值（方向词如「D:【支出】」不含数字，会被白名单漏掉，
     * 详见 {@link BillVocabulary}），只排除空白与有限的图标/按钮噪声：只要 rawLines 比 valueLines 多了
     * 任何有效新行，就值得用一次纯文本重解析换掉更贵且看不到 contentDescription 的截屏 OCR。</p>
     */
    public static boolean shouldRetryWithRawLines(List<String> valueLines, List<String> rawLines) {
        if (valueLines == null || valueLines.isEmpty() || rawLines == null || rawLines.isEmpty()) return false;
        if (rawLines.size() <= valueLines.size()) return false;
        Set<String> valueSet = new HashSet<>(valueLines);
        for (String line : rawLines) {
            if (line == null || line.trim().isEmpty()) continue;
            String trimmed = line.trim();
            if (valueSet.contains(trimmed)) continue;
            if (isIconNoiseLine(trimmed)) continue;
            return true;
        }
        return false;
    }

    /** 是否为纯图标/按钮类 contentDescription 噪声行（如「返回」「关闭图标」「提交按钮」）。 */
    public static boolean isIconNoiseLine(String line) {
        if (line == null) return true;
        String trimmed = line.trim();
        if (trimmed.isEmpty()) return true;
        if (ICON_NOISE_LINES.contains(trimmed)) return true;
        for (String suffix : ICON_NOISE_SUFFIXES) {
            if (trimmed.endsWith(suffix)) return true;
        }
        return false;
    }

    /** 统计 rawLines 相对 valueLines 多出的非空去重行数（含噪声行，仅供日志诊断）。 */
    public static int countExtraRawLines(List<String> valueLines, List<String> rawLines) {
        if (rawLines == null || rawLines.isEmpty()) return 0;
        Set<String> valueSet = valueLines == null ? Collections.<String>emptySet() : new HashSet<>(valueLines);
        Set<String> seen = new HashSet<>();
        int count = 0;
        for (String line : rawLines) {
            if (line == null) continue;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || valueSet.contains(trimmed)) continue;
            if (seen.add(trimmed)) count++;
        }
        return count;
    }

    /** 返回前几条有效（非噪声）增量行拼成的日志片段（如 {@code " first=[D:【支出】, ...]"}），无则返回空串。 */
    public static String describeExtraRawLines(List<String> valueLines, List<String> rawLines) {
        if (rawLines == null || rawLines.isEmpty()) return "";
        Set<String> valueSet = valueLines == null ? Collections.<String>emptySet() : new HashSet<>(valueLines);
        StringBuilder sb = new StringBuilder();
        int added = 0;
        for (String line : rawLines) {
            if (line == null) continue;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || valueSet.contains(trimmed) || isIconNoiseLine(trimmed)) continue;
            if (added == 0) sb.append(" first=[");
            else sb.append(", ");
            sb.append(trimmed.length() > 32 ? trimmed.substring(0, 32) + "…" : trimmed);
            if (++added >= 3) break;
        }
        if (added > 0) sb.append("]");
        return sb.toString();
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
