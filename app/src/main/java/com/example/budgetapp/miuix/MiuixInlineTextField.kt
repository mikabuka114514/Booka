package com.example.budgetapp.miuix

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

/**
 * 行内输入框共享封装：统一 Miuix 主色光标、占位文案样式与对齐方式，
 * 替代各页面重复书写的 BasicTextField + decorationBox 手写占位逻辑。
 */
@Composable
fun MiuixInlineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textStyle: TextStyle = TextStyle(fontSize = 14.5.sp, color = MiuixTheme.colorScheme.onSurface),
    placeholderTextStyle: TextStyle? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    cursorColor: Color = MiuixTheme.colorScheme.primary,
    enabled: Boolean = true
) {
    val align = textStyle.textAlign
    val boxAlignment = when (align) {
        TextAlign.End, TextAlign.Right -> Alignment.CenterEnd
        TextAlign.Center -> Alignment.Center
        else -> Alignment.CenterStart
    }
    val resolvedPlaceholderStyle = placeholderTextStyle ?: TextStyle(
        fontSize = if (textStyle.fontSize.isSpecified) textStyle.fontSize else 14.5.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)
    )
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        textStyle = textStyle,
        cursorBrush = SolidColor(cursorColor),
        modifier = modifier,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = boxAlignment
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(text = placeholder, style = resolvedPlaceholderStyle)
                }
                innerTextField()
            }
        }
    )
}
