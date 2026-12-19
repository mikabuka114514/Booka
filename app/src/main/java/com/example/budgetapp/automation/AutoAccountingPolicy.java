package com.example.budgetapp.automation;

/**
 * 自动记账最终闸门（纯 Java，可单测）。
 *
 * <p>AI 自报置信度只作为输入之一：还会受到分类树校验、字段完整性、与本地强证据是否冲突、
 * 是否落入兜底桶、是否特殊流转等因素约束。只有通过全部硬条件且最终置信度达到阈值，
 * 才允许自动入账；其余一律进入待确认队列，绝不硬猜。</p>
 */
public final class AutoAccountingPolicy {
    public static final double AUTO_POST_THRESHOLD = 0.85d;
    public static final double LARGE_AUTO_POST_THRESHOLD = 0.92d;
    public static final double LARGE_AMOUNT = 500d;
    public static final double LOW_CONFIDENCE_THRESHOLD = 0.60d;

    public enum Action { AUTO_POST, PENDING, IGNORE }

    public static final class Input {
        public boolean blocked;
        public boolean duplicate;
        public boolean failedStatus;
        public boolean nonBill;
        public boolean aiUsed;
        public boolean aiSkipped;
        public double aiConfidence;
        public int aiType = -1;
        public String aiCategory = "";
        public String aiSubCategory = "";
        public boolean categoryValid;
        public boolean dateExplicit;
        public boolean dateInvalid;
        public boolean merchantPresent;
        public boolean summaryPresent;
        public boolean amountConflict;
        public boolean dateConflict;
        public boolean fallbackCategory;
        public boolean specialFlow;
        public boolean realtimeStale;
        public double amount;
        public double localConfidence;
        public int localType = -1;
        public String localCategory = "";
        public String localSubCategory = "";
        public String localSource = "";
    }

    public static final class Result {
        public final Action action;
        public final double confidence;
        public final String tier;
        public final String reason;
        Result(Action action, double confidence, String tier, String reason) {
            this.action = action;
            this.confidence = clamp(confidence);
            this.tier = tier == null ? "" : tier;
            this.reason = reason == null ? "" : reason;
        }
    }

    private AutoAccountingPolicy() {}

    public static Result evaluate(Input in) {
        if (in == null) return pending(0d, "缺少识别结果");
        if (in.blocked) return new Result(Action.IGNORE, 0d, "", "命中屏蔽规则");
        if (in.nonBill) return new Result(Action.IGNORE, 0d, "", "不是账单");
        if (in.failedStatus) return new Result(Action.IGNORE, 0d, "", "交易失败/已取消");
        if (in.duplicate) return new Result(Action.IGNORE, 0d, "", "重复账单");

        int type = in.aiUsed ? in.aiType : in.localType;
        if (!(in.amount > 0d)) return pending(0d, "金额缺失或无效");
        if (type != 0 && type != 1 && type != 2) return pending(0d, "收支方向未知");
        if (!in.categoryValid) return pending(0.30d, "科目不在当前启用分类树内");

        double c;
        String reason;
        if (in.aiUsed) {
            c = clamp(in.aiConfidence);
            reason = "AI 分类置信度";
            if (c <= 0d) {
                c = 0d;
                reason = "AI 未给出有效置信度";
            } else if (c < LOW_CONFIDENCE_THRESHOLD) {
                reason = "AI 置信度偏低";
            } else {
                reason = "AI 判定";
            }
            if (!in.dateExplicit) c = Math.min(c, 0.80d);
            if (!in.merchantPresent) c = Math.min(c, 0.74d);
            if (!in.summaryPresent) c = Math.min(c, 0.84d);
            if (in.amountConflict) c = Math.min(c, 0.79d);
            if (in.dateConflict) c = Math.min(c, 0.79d);
            if (in.dateInvalid) c = Math.min(c, 0.49d);

            // 与本地规则/历史记忆交叉校验：一致才小幅加分；强证据冲突直接压到待确认区间。
            if (in.localConfidence >= 0.90d && (in.localType == 0 || in.localType == 1)) {
                if (agrees(in)) {
                    if (c > 0d) c = Math.min(0.98d, c + 0.03d);
                } else {
                    c = Math.min(c, 0.79d);
                    reason = "AI 与用户规则/历史分类冲突";
                }
            } else if (in.localConfidence >= 0.75d && (in.localType == 0 || in.localType == 1)) {
                if (agrees(in)) {
                    if (c > 0d) c = Math.min(0.97d, c + 0.02d);
                } else {
                    c = Math.min(c, 0.79d);
                    reason = "AI 与本地解析方向/分类不一致";
                }
            }
        } else {
            // AI 未配置或调用失败：只允许用户规则/历史记忆/明确平台字段等强证据单独放行；
            // 普通内置规则最高 0.84，必须进待确认，不能把规则兜底伪装成 AI 高置信。
            boolean trusted = isTrustedLocalSource(in.localSource);
            c = trusted && in.localConfidence >= 0.90d
                    ? Math.min(0.96d, in.localConfidence)
                    : Math.min(0.84d, clamp(in.localConfidence));
            reason = in.aiSkipped ? "仅使用本地识别" : (trusted ? "本地强规则（AI 未参与）" : "AI 不可用，本地证据不足");
            if (!in.dateExplicit) c = Math.min(c, 0.80d);
            if (!in.merchantPresent) c = Math.min(c, 0.74d);
            if (!in.summaryPresent) c = Math.min(c, 0.84d);
            if (in.amountConflict || in.dateConflict) c = Math.min(c, 0.79d);
            if (in.dateInvalid) c = Math.min(c, 0.49d);
        }

        if (in.fallbackCategory) {
            c = Math.min(c, 0.49d);
            reason = "仅命中兜底分类，不能硬猜";
        }
        if (in.specialFlow) {
            c = Math.min(c, 0.84d);
            reason = "转账/退款/不计收支等特殊流转需确认";
        }
        if (in.realtimeStale) {
            c = Math.min(c, 0.84d);
            reason = "实时页面属于历史账单，需弹窗确认";
        }

        double threshold = in.amount >= LARGE_AMOUNT ? LARGE_AUTO_POST_THRESHOLD : AUTO_POST_THRESHOLD;
        boolean hardFlow = type == 2 || in.specialFlow;
        if (c >= threshold && !hardFlow && !in.realtimeStale) {
            return new Result(Action.AUTO_POST, c, "", reason);
        }
        if (in.amount >= LARGE_AMOUNT && c >= AUTO_POST_THRESHOLD && c < LARGE_AUTO_POST_THRESHOLD) {
            reason = "大额账单未达到更高置信度门槛";
        } else if (c >= LOW_CONFIDENCE_THRESHOLD && c < threshold && !in.specialFlow && !in.realtimeStale
                && !in.fallbackCategory && in.categoryValid && in.amount < LARGE_AMOUNT) {
            reason = "置信度未达到自动入账门槛";
        }
        return pending(c, reason);
    }

    private static boolean agrees(Input in) {
        if (in.aiType != in.localType) return false;
        String ac = trim(in.aiCategory);
        String lc = trim(in.localCategory);
        if (ac.isEmpty() || lc.isEmpty()) return false;
        if (!ac.equals(lc)) return false;
        String as = trim(in.aiSubCategory);
        String ls = trim(in.localSubCategory);
        // 同一一级且 AI 未给二级时仍视为方向一致；两边都给出不同二级则降低为不完全一致。
        return as.isEmpty() || ls.isEmpty() || as.equals(ls);
    }

    private static boolean isTrustedLocalSource(String source) {
        if (source == null) return false;
        String s = source.trim();
        return s.contains("用户") || s.contains("历史记忆") || s.contains("平台显式分类")
                || s.contains("活期收益");
    }

    private static Result pending(double confidence, String reason) {
        String tier = confidence < LOW_CONFIDENCE_THRESHOLD ? "LOW" : "MEDIUM";
        return new Result(Action.PENDING, confidence, tier, reason);
    }

    private static double clamp(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return 0d;
        return Math.max(0d, Math.min(1d, v));
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
}
