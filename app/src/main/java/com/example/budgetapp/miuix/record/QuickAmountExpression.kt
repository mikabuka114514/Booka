package com.example.budgetapp.miuix.record

/**
 * 「记一笔」金额输入表达式：支持 + − × ÷ 四则运算（先 × ÷ 后 + −）。
 *
 * 只负责键盘输入规则与最终金额求值，不触碰任何业务数据；
 * 展示与保存时由 [evaluate] 得到最终金额（四舍五入到分）。
 */
internal object QuickAmountExpression {
    const val PLUS = '+'
    const val MINUS = '-'
    const val TIMES = '×'
    const val DIVIDE = '÷'

    /** 整个表达式的最大长度 */
    private const val MAX_EXPRESSION_LENGTH = 24

    /** 单个数字的最大位数（与旧版金额输入上限一致） */
    private const val MAX_INTEGER_DIGITS = 9

    /** 最多保留两位小数 */
    private const val MAX_DECIMALS = 2

    fun isOperator(c: Char): Boolean = c == PLUS || c == MINUS || c == TIMES || c == DIVIDE

    /** 表达式里最后一个数字片段（不含运算符） */
    private fun lastNumberToken(expr: String): String {
        var i = expr.length - 1
        while (i >= 0 && !isOperator(expr[i])) i--
        return expr.substring(i + 1)
    }

    fun appendDigit(expr: String, digit: String): String {
        if (digit.isEmpty() || digit.any { !it.isDigit() }) return expr
        if (expr.length >= MAX_EXPRESSION_LENGTH) return expr
        val token = lastNumberToken(expr)
        if (token.contains('.')) {
            val decimals = token.length - token.indexOf('.') - 1
            if (decimals >= MAX_DECIMALS) return expr
        } else if (token.length >= MAX_INTEGER_DIGITS) {
            return expr
        }
        return when {
            // 不允许出现 "05" 这类前导零
            token == "0" -> expr.dropLast(1) + digit
            else -> expr + digit
        }
    }

    fun appendDot(expr: String): String {
        if (expr.length >= MAX_EXPRESSION_LENGTH) return expr
        val token = lastNumberToken(expr)
        if (token.contains('.')) return expr
        return when {
            expr.isEmpty() -> "0."
            isOperator(expr.last()) -> "$expr" + "0."
            else -> "$expr."
        }
    }

    fun appendOperator(expr: String, op: Char): String {
        if (!isOperator(op)) return expr
        // 输入到一半的小数点先收尾：12. + 3 → 12+3
        val trimmed = expr.trimEnd('.')
        if (trimmed.isEmpty()) return expr
        val last = trimmed.last()
        return when {
            isOperator(last) -> trimmed.dropLast(1) + op
            else -> trimmed + op
        }
    }

    fun backspace(expr: String): String = if (expr.isEmpty()) expr else expr.dropLast(1)

    /**
     * 对表达式求值。
     *
     * - 末尾未完成的小数点 / 运算符会被忽略（"12+" 视为 "12"，"12." 视为 "12"）；
     * - 表达式为空、含非法片段或除以 0 时返回 null；
     * - 结果四舍五入到 2 位小数，避免 0.1+0.2 这类浮点误差写进账单。
     */
    fun evaluate(expr: String): Double? {
        val s = expr.trimEnd('.', PLUS, MINUS, TIMES, DIVIDE)
        if (s.isEmpty()) return null

        val numbers = ArrayList<Double>()
        val ops = ArrayList<Char>()
        var start = 0
        for (i in s.indices) {
            val c = s[i]
            if (isOperator(c)) {
                if (i == start) return null
                val value = s.substring(start, i).toDoubleOrNull() ?: return null
                numbers.add(value)
                ops.add(c)
                start = i + 1
            }
        }
        if (start >= s.length) return null
        val tail = s.substring(start).toDoubleOrNull() ?: return null
        numbers.add(tail)

        // 第一轮：先算 × ÷
        val reducedNumbers = ArrayList<Double>()
        val reducedOps = ArrayList<Char>()
        reducedNumbers.add(numbers[0])
        for (i in ops.indices) {
            val op = ops[i]
            val rhs = numbers[i + 1]
            when (op) {
                TIMES -> reducedNumbers[reducedNumbers.lastIndex] = reducedNumbers.last() * rhs
                DIVIDE -> {
                    if (rhs == 0.0) return null
                    reducedNumbers[reducedNumbers.lastIndex] = reducedNumbers.last() / rhs
                }
                else -> {
                    reducedOps.add(op)
                    reducedNumbers.add(rhs)
                }
            }
        }

        // 第二轮：再算 + −
        var acc = reducedNumbers[0]
        for (i in reducedOps.indices) {
            val rhs = reducedNumbers[i + 1]
            acc = if (reducedOps[i] == PLUS) acc + rhs else acc - rhs
        }
        if (acc.isNaN() || acc.isInfinite()) return null
        return Math.round(acc * 100.0) / 100.0
    }

    /**
     * 把 [evaluate] 的结果格式化为实时预览文案：
     * 整数不带小数（14.0 → "14"），有小数时最多保留两位并去掉末尾 0（7.50 → "7.5"，3.33 → "3.33"）。
     */
    fun formatPreview(value: Double): String {
        val cents = Math.round(value * 100.0)
        if (cents % 100L == 0L) return (cents / 100L).toString()
        val text = String.format(java.util.Locale.US, "%.2f", cents / 100.0)
        return text.trimEnd('0').trimEnd('.')
    }
}