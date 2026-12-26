package com.example.budgetapp.refund;

import com.example.budgetapp.database.Transaction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 退款 / 押金退回与原单的「候选匹配」纯逻辑。
 *
 * 只负责给出「这笔退款最可能冲抵哪一张历史支出」的候选列表，不做任何入账、
 * 不改动 reimbursedAmount —— 真正的抵扣必须由用户在界面上手动确认后，
 * 走 {@code FinanceViewModel.offsetRefundToOriginal} 的单事务路径。
 *
 * 匹配口径（宁可漏报，不可误报）：
 * 1. 只比较退款时间之前 90 天内的已生效支出；
 * 2. 金额必须在 5%（且至少 0.05）容差内，完全一致给最高权重；
 * 3. 商户 / 备注文本高度重合加分（包含关系或二元组相似度）；
 * 4. 距离退款越近权重越高；
 * 5. 总分低于 {@link #MIN_SCORE} 的不返回，截断到 {@link #MAX_CANDIDATES} 条。
 */
public final class RefundMatchEngine {

    /** 向前回溯的候选窗口：90 天。 */
    public static final long WINDOW_MS = 90L * 24L * 60L * 60L * 1000L;

    /** 退款流水时间允许略早于原单（跨天记账），但不接受退款晚于「原单 + 1 天」。 */
    public static final long FORWARD_TOLERANCE_MS = 24L * 60L * 60L * 1000L;

    /** 金额完全一致的判定容差。 */
    public static final double EXACT_AMOUNT_TOLERANCE = 0.01;

    /** 金额接近的判定：绝对 0.05 或相对 5% 取大值。 */
    public static final double AMOUNT_TOLERANCE_RATIO = 0.05;
    public static final double AMOUNT_TOLERANCE_MIN = 0.05;

    /** 低于该分数不展示，避免噪声提示。 */
    public static final double MIN_SCORE = 45.0;

    public static final int MAX_CANDIDATES = 5;

    private RefundMatchEngine() {
    }

    /** 一条候选原单。 */
    public static final class Candidate {
        public final Transaction expense;
        public final double score;
        public final String reason;

        Candidate(Transaction expense, double score, String reason) {
            this.expense = expense;
            this.score = score;
            this.reason = reason;
        }
    }

    /**
     * 查找退款候选原单。
     *
     * @param refundAmount 退款金额（正数）
     * @param refundNote   退款账单的商户 / 摘要
     * @param refundRemark 退款账单备注
     * @param refundTimeMs 退款到账时间
     * @param expenses     调用方按时间窗口查出的历史账单（建议 type=0），本方法会再做一次严格过滤
     */
    public static List<Candidate> findCandidates(double refundAmount,
                                                 String refundNote,
                                                 String refundRemark,
                                                 long refundTimeMs,
                                                 List<Transaction> expenses) {
        List<Candidate> result = new ArrayList<>();
        if (refundAmount <= 0.0 || expenses == null || expenses.isEmpty()) {
            return result;
        }
        long now = refundTimeMs > 0L ? refundTimeMs : System.currentTimeMillis();
        long earliest = now - WINDOW_MS;
        long latest = now + FORWARD_TOLERANCE_MS;
        String refundText = normalize(refundNote) + normalize(refundRemark);
        double tolerance = Math.max(AMOUNT_TOLERANCE_MIN, refundAmount * AMOUNT_TOLERANCE_RATIO);

        for (Transaction expense : expenses) {
            if (expense == null) continue;
            if (expense.type != 0 || !expense.isSettled) continue;
            if (expense.category != null && expense.category.contains("资产互转")) continue;
            if (expense.date < earliest || expense.date > latest) continue;
            double remaining = expense.getRemainingReimbursableAmount();
            if (remaining <= EXACT_AMOUNT_TOLERANCE) continue;
            // 与「仍可抵扣的剩余金额」比较：支持部分退款，也避免对已部分报销的原单重复提示
            double diff = Math.abs(remaining - refundAmount);
            if (diff > tolerance) continue;

            double score = 0.0;
            boolean exactAmount = diff <= EXACT_AMOUNT_TOLERANCE;
            if (exactAmount) {
                score += 40.0;
            } else if (diff <= refundAmount * 0.01) {
                score += 32.0;
            } else {
                score += 22.0;
            }

            String expenseText = normalize(expense.note) + normalize(expense.remark);
            double textScore = textSimilarity(refundText, expenseText);
            score += textScore * 30.0;

            long gapMs = Math.abs(now - expense.date);
            long gapDays = gapMs / (24L * 60L * 60L * 1000L);
            if (gapDays <= 1) {
                score += 24.0;
            } else if (gapDays <= 7) {
                score += 18.0;
            } else if (gapDays <= 30) {
                score += 12.0;
            } else {
                score += 6.0;
            }

            if (score < MIN_SCORE) continue;

            StringBuilder reason = new StringBuilder();
            reason.append(exactAmount ? "金额一致" : "金额接近");
            if (textScore >= 0.999) {
                reason.append(" · 商户相同");
            } else if (textScore >= 0.5) {
                reason.append(" · 商户相似");
            }
            if (gapDays <= 0) {
                reason.append(" · 当天");
            } else {
                reason.append(" · ").append(gapDays).append(" 天前");
            }
            result.add(new Candidate(expense, score, reason.toString()));
        }

        Collections.sort(result, new Comparator<Candidate>() {
            @Override
            public int compare(Candidate a, Candidate b) {
                int byScore = Double.compare(b.score, a.score);
                if (byScore != 0) return byScore;
                return Long.compare(b.expense.date, a.expense.date);
            }
        });
        if (result.size() > MAX_CANDIDATES) {
            return new ArrayList<>(result.subList(0, MAX_CANDIDATES));
        }
        return result;
    }

    /** 统一小写并去掉标点、空格等噪声，只保留文字与数字。 */
    static String normalize(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        String lower = raw.toLowerCase(Locale.ROOT);
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * 文本相似度：包含关系直接判 1.0，否则取二元组 Jaccard 系数。
     * 任一侧为空时返回 0，避免「没有商户名」被当成匹配。
     */
    static double textSimilarity(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        if (a.length() >= 2 && b.contains(a)) return 1.0;
        if (b.length() >= 2 && a.contains(b)) return 1.0;
        Set<String> gramsA = bigrams(a);
        Set<String> gramsB = bigrams(b);
        if (gramsA.isEmpty() || gramsB.isEmpty()) return 0.0;
        int common = 0;
        for (String gram : gramsA) {
            if (gramsB.contains(gram)) common++;
        }
        return (double) common / (double) (gramsA.size() + gramsB.size() - common);
    }

    private static Set<String> bigrams(String text) {
        Set<String> grams = new HashSet<>();
        if (text.length() < 2) {
            if (!text.isEmpty()) grams.add(text);
            return grams;
        }
        for (int i = 0; i + 1 < text.length(); i++) {
            grams.add(text.substring(i, i + 2));
        }
        return grams;
    }
}
