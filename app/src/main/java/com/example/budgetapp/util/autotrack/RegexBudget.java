package com.example.budgetapp.util.autotrack;

/**
 * 用户自定义正则的轻量匹配预算护栏（纯 Java、零 Android 依赖，可纯 JVM 单测）。
 *
 * <p>利用正则引擎匹配时必然回调 {@link CharSequence#charAt(int)} 的特性：
 * 包装输入文本，统计 charAt 步数并按固定步频检查纳秒截止时间；一旦超过预算即抛出
 * {@link BudgetExceededException} 立即中断正则回溯引擎（无需额外线程或 interrupt）。</p>
 *
 * <p>关键安全点：所有由 {@link #subSequence(int, int)} 产生的子视图共享同一个步数计数器
 * 和同一个绝对截止时间，绝不会因正则引擎内部切片而重置预算。</p>
 */
public final class RegexBudget {

    /** 预算耗尽异常（供 Matcher.find 外层捕获后走不匹配/兜底分支）。 */
    public static final class BudgetExceededException extends RuntimeException {
        public BudgetExceededException(String message) {
            super(message);
        }
    }

    private static final class SharedBudget {
        final int maxSteps;
        final long deadlineNanos;
        int steps;

        SharedBudget(int maxSteps, long timeoutNanos) {
            this.maxSteps = Math.max(1, maxSteps);
            long now = System.nanoTime();
            long t = Math.max(1L, timeoutNanos);
            long deadline = now + t;
            // 防止 nanoTime + timeout 溢出回绕
            this.deadlineNanos = deadline < 0L && now >= 0L ? Long.MAX_VALUE : deadline;
        }

        void check() {
            int s = ++steps;
            if (s > maxSteps) {
                throw new BudgetExceededException("regex match exceeded max steps: " + maxSteps);
            }
            if ((s & 0xFF) == 0 && System.nanoTime() > deadlineNanos) {
                throw new BudgetExceededException("regex match exceeded time budget");
            }
        }
    }

    private static final class BoundedView implements CharSequence {
        private final CharSequence delegate;
        private final SharedBudget budget;

        BoundedView(CharSequence delegate, SharedBudget budget) {
            this.delegate = delegate;
            this.budget = budget;
        }

        @Override
        public int length() {
            return delegate.length();
        }

        @Override
        public char charAt(int index) {
            budget.check();
            return delegate.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            budget.check();
            // 子视图共享同一 budget 对象（同一步数计数、同一截止时间）。
            return new BoundedView(delegate.subSequence(start, end), budget);
        }

        @Override
        public String toString() {
            // Matcher.group() 对 subSequence 结果调用 toString() 时必须得到纯捕获文本。
            return delegate.toString();
        }
    }

    private RegexBudget() {
    }

    /**
     * 将文本限制到最大长度后包装为带预算的 CharSequence。
     * 调用方在外层捕获 Throwable（含 BudgetExceededException）按不匹配/原兜底返回即可。
     */
    public static CharSequence boundedInput(CharSequence text, int maxLength, int maxSteps, long timeoutNanos) {
        if (text == null) {
            text = "";
        }
        CharSequence slice = text;
        if (maxLength > 0 && text.length() > maxLength) {
            slice = text.subSequence(0, maxLength);
        }
        return new BoundedView(slice, new SharedBudget(maxSteps, timeoutNanos));
    }

    /** 便捷方法：带默认预算执行 Matcher 回调（超预算返回 fallback）。 */
    public interface MatchAction<R> {
        R run(java.util.regex.Matcher matcher);
    }

    public static <R> R runWithBudget(java.util.regex.Pattern pattern, CharSequence text,
                                      int maxLength, int maxSteps, long timeoutNanos,
                                      R fallback, MatchAction<R> action) {
        if (pattern == null || action == null) return fallback;
        try {
            java.util.regex.Matcher m = pattern.matcher(
                    boundedInput(text, maxLength, maxSteps, timeoutNanos));
            return action.run(m);
        } catch (Throwable t) {
            return fallback;
        }
    }
}
