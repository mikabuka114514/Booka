package com.example.budgetapp.miuix.record

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.CouiActionDialogHost
import com.example.budgetapp.design.Text
import com.example.budgetapp.miuix.TextButton
import com.example.budgetapp.miuix.TextField
import com.example.budgetapp.miuix.WindowDialog
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import com.example.budgetapp.util.DiscountCalculator
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import java.util.Locale

private fun sanitizeDiscountDecimal(input: String): String {
    val sb = StringBuilder()
    var hasDot = false
    for (ch in input) {
        if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !hasDot) {
            hasDot = true
            if (sb.isEmpty()) sb.append('0')
            sb.append(ch)
        }
    }
    return sb.toString()
}

private fun formatDiscountAmount(value: Double): String {
    if (value <= 0.0) return ""
    return String.format(Locale.US, "%.2f", value)
}

/**
 * 优惠三字段输入弹窗：优惠前 / 优惠金额 / 优惠后任意填两项自动算第三项。
 */
@Composable
internal fun DiscountThreeFieldDialog(
    show: Boolean,
    initialOriginal: Double,
    initialFinal: Double,
    accent: Color,
    onDismiss: () -> Unit,
    onConfirm: (originalAmount: Double, finalAmount: Double) -> Unit
) {
    var originalText by remember { mutableStateOf("") }
    var discountText by remember { mutableStateOf("") }
    var finalText by remember { mutableStateOf("") }
    var lastEdited by remember { mutableIntStateOf(DiscountCalculator.FIELD_ORIGINAL) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(show, initialOriginal, initialFinal) {
        if (!show) return@LaunchedEffect
        val o = DiscountCalculator.round2(initialOriginal)
        val f = DiscountCalculator.round2(initialFinal)
        originalText = formatDiscountAmount(o)
        finalText = formatDiscountAmount(f)
        discountText = formatDiscountAmount(DiscountCalculator.discountOf(f, o))
        errorText = null
        lastEdited = DiscountCalculator.FIELD_ORIGINAL
    }

    fun applyRecalc(edited: Int) {
        val o = originalText.trim().toDoubleOrNull() ?: 0.0
        val d = discountText.trim().toDoubleOrNull() ?: 0.0
        val f = finalText.trim().toDoubleOrNull() ?: 0.0
        val result = DiscountCalculator.recalculate(o, d, f, edited)
        when (edited) {
            DiscountCalculator.FIELD_ORIGINAL -> {
                if (result.discountAmount > 0.0) discountText = formatDiscountAmount(result.discountAmount)
                if (result.finalAmount > 0.0) finalText = formatDiscountAmount(result.finalAmount)
            }
            DiscountCalculator.FIELD_DISCOUNT -> {
                if (result.finalAmount > 0.0) finalText = formatDiscountAmount(result.finalAmount)
            }
            DiscountCalculator.FIELD_FINAL -> {
                if (result.discountAmount > 0.0) discountText = formatDiscountAmount(result.discountAmount)
            }
        }
        errorText = result.error
    }

    val onClearDiscount = {
        onConfirm(
            0.0,
            finalText.trim().toDoubleOrNull()?.let { DiscountCalculator.round2(it) } ?: initialFinal
        )
    }
    val onSubmitDiscount = {
        val o = originalText.trim().toDoubleOrNull() ?: 0.0
        val f = finalText.trim().toDoubleOrNull() ?: 0.0
        val errMsg = DiscountCalculator.validate(o, 0.0, f)
        when {
            errMsg != null -> errorText = errMsg
            f <= 0.004 -> errorText = "请输入大于 0 的优惠后金额"
            else -> onConfirm(DiscountCalculator.normalizeOriginal(f, o), DiscountCalculator.round2(f))
        }
    }
    val fieldsContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = originalText,
                onValueChange = {
                    originalText = sanitizeDiscountDecimal(it)
                    lastEdited = DiscountCalculator.FIELD_ORIGINAL
                    applyRecalc(DiscountCalculator.FIELD_ORIGINAL)
                },
                label = "优惠前金额（原价）",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = discountText,
                onValueChange = {
                    discountText = sanitizeDiscountDecimal(it)
                    lastEdited = DiscountCalculator.FIELD_DISCOUNT
                    applyRecalc(DiscountCalculator.FIELD_DISCOUNT)
                },
                label = "优惠金额",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            TextField(
                value = finalText,
                onValueChange = {
                    finalText = sanitizeDiscountDecimal(it)
                    lastEdited = DiscountCalculator.FIELD_FINAL
                    applyRecalc(DiscountCalculator.FIELD_FINAL)
                },
                label = "优惠后金额（实付）",
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            val err = errorText
            if (!err.isNullOrEmpty()) {
                Text(
                    text = err,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
    if (MiuixTheme.isCoui) {
        CouiActionDialogHost(
            visible = show,
            title = "优惠金额",
            message = "任意填写两项自动计算第三项，保存为实付金额与优惠前原价",
            actionRows = listOf(
                listOf(
                    CouiDialogAction(
                        text = "取消",
                        onClick = onDismiss,
                        style = CouiButtonStyle.Secondary
                    ),
                    CouiDialogAction(
                        text = "确定",
                        onClick = onSubmitDiscount,
                        style = CouiButtonStyle.Primary
                    )
                ),
                listOf(
                    CouiDialogAction(
                        text = "清除优惠",
                        onClick = onClearDiscount,
                        style = CouiButtonStyle.Secondary
                    )
                )
            ),
            onDismissRequest = onDismiss
        ) {
            fieldsContent()
        }
    } else {
        WindowDialog(
            show = show,
            title = "优惠金额",
            summary = "任意填写两项自动计算第三项，保存为实付金额与优惠前原价",
            onDismissRequest = onDismiss
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fieldsContent()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TextButton(
                        text = "清除优惠",
                        onClick = onClearDiscount,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        text = "确定",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = onSubmitDiscount,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
