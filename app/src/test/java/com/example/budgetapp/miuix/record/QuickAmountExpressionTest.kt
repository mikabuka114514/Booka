package com.example.budgetapp.miuix.record

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAmountExpressionTest {

    @Test
    fun appendDigit_supportsMultipleNumbersAfterOperator() {
        var expr = ""
        expr = QuickAmountExpression.appendDigit(expr, "1")
        expr = QuickAmountExpression.appendDigit(expr, "2")
        expr = QuickAmountExpression.appendOperator(expr, QuickAmountExpression.PLUS)
        expr = QuickAmountExpression.appendDigit(expr, "0")
        expr = QuickAmountExpression.appendDigit(expr, "3")
        assertEquals("12+3", expr)
    }

    @Test
    fun appendDigit_stripsLeadingZeroAndCapsDecimals() {
        var expr = QuickAmountExpression.appendDigit("", "0")
        expr = QuickAmountExpression.appendDigit(expr, "5")
        assertEquals("5", expr)

        expr = QuickAmountExpression.appendDot(expr)
        expr = QuickAmountExpression.appendDigit(expr, "2")
        expr = QuickAmountExpression.appendDigit(expr, "5")
        expr = QuickAmountExpression.appendDigit(expr, "9")
        assertEquals("5.25", expr)
    }

    @Test
    fun appendDot_insertsLeadingZeroOnEmptyOrAfterOperator() {
        assertEquals("0.", QuickAmountExpression.appendDot(""))
        assertEquals("12+0.", QuickAmountExpression.appendDot("12+"))
        assertEquals("12.5", QuickAmountExpression.appendDot("12.5"))
    }

    @Test
    fun appendOperator_replacesTrailingOperatorAndFinishesDanglingDot() {
        assertEquals("12+", QuickAmountExpression.appendOperator("12", QuickAmountExpression.PLUS))
        assertEquals("12×", QuickAmountExpression.appendOperator("12+", QuickAmountExpression.TIMES))
        assertEquals("12+3", QuickAmountExpression.appendOperator("12.", QuickAmountExpression.PLUS).let { it + "3" })
        // 空表达式不允许以运算符开头
        assertEquals("", QuickAmountExpression.appendOperator("", QuickAmountExpression.PLUS))
    }

    @Test
    fun backspace_removesLastCharacter() {
        assertEquals("12+", QuickAmountExpression.backspace("12+3"))
        assertEquals("", QuickAmountExpression.backspace(""))
    }

    @Test
    fun evaluate_respectsMultiplicationBeforeAddition() {
        assertEquals(14.0, QuickAmountExpression.evaluate("2+3×4")!!, 0.0001)
        assertEquals(14.0, QuickAmountExpression.evaluate("3×4+2")!!, 0.0001)
        assertEquals(10.0, QuickAmountExpression.evaluate("20÷2")!!, 0.0001)
        assertEquals(2.5, QuickAmountExpression.evaluate("10÷4")!!, 0.0001)
    }

    @Test
    fun evaluate_handlesMinusAndDecimals() {
        assertEquals(7.5, QuickAmountExpression.evaluate("10-2.5")!!, 0.0001)
        assertEquals(0.3, QuickAmountExpression.evaluate("0.1+0.2")!!, 0.0001)
        assertEquals(12.34, QuickAmountExpression.evaluate("12.34")!!, 0.0001)
    }

    @Test
    fun evaluate_ignoresDanglingOperatorOrDot() {
        assertEquals(12.0, QuickAmountExpression.evaluate("12+")!!, 0.0001)
        assertEquals(12.0, QuickAmountExpression.evaluate("12.")!!, 0.0001)
    }

    @Test
    fun evaluate_returnsNullForInvalidExpression() {
        assertNull(QuickAmountExpression.evaluate(""))
        assertNull(QuickAmountExpression.evaluate("+"))
        assertNull(QuickAmountExpression.evaluate("+5"))
        assertNull(QuickAmountExpression.evaluate("5÷0"))
        assertNull(QuickAmountExpression.evaluate("5÷0+1"))
    }

    @Test
    fun evaluate_roundsToCents() {
        assertEquals(3.33, QuickAmountExpression.evaluate("10÷3")!!, 0.0001)
        assertEquals(4.88, QuickAmountExpression.evaluate("1.22×4")!!, 0.0001)
    }

    @Test
    fun formatPreview_trimsTrailingZeros() {
        assertEquals("14", QuickAmountExpression.formatPreview(14.0))
        assertEquals("0", QuickAmountExpression.formatPreview(0.0))
        assertEquals("7.5", QuickAmountExpression.formatPreview(7.5))
        assertEquals("0.3", QuickAmountExpression.formatPreview(0.3))
        assertEquals("3.33", QuickAmountExpression.formatPreview(3.33))
        assertEquals("-2.5", QuickAmountExpression.formatPreview(-2.5))
    }
}