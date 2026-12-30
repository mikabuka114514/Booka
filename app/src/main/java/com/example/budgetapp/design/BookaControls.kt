package com.example.budgetapp.design

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button as CouiButton
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.checkbox.Checkbox as CouiCheckbox
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.picker.couiPickerSelectionLines
import com.itos.coui.progressbar.ProgressBar as CouiProgressBar
import com.itos.coui.radiobutton.RadioButton as CouiRadioButton
import com.itos.coui.slider.RangeSlider as CouiRangeSlider
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonColors as MiuixButtonColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox as MiuixCheckbox
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator as MiuixInfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorColors as MiuixProgressIndicatorColors
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults as MiuixProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.RadioButton as MiuixRadioButton
import top.yukonga.miuix.kmp.basic.RangeSlider as MiuixRangeSlider
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch

@ConsistentCopyVisibility
data class ButtonColors internal constructor(
    internal val containerColor: Color,
    internal val contentColor: Color,
    internal val disabledContainerColor: Color,
    internal val disabledContentColor: Color
)

@ConsistentCopyVisibility
data class TextButtonColors internal constructor(
    internal val containerColor: Color,
    internal val contentColor: Color,
    internal val disabledContainerColor: Color,
    internal val disabledContentColor: Color
)

@ConsistentCopyVisibility
data class ProgressIndicatorColors internal constructor(
    internal val foregroundColor: Color,
    internal val backgroundColor: Color
)

object ButtonDefaults {
    val MinWidth: Dp = 58.dp
    val MinHeight: Dp = 40.dp
    val CornerRadius: Dp = 16.dp
    val InsideMargin: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 13.dp)

    @Composable
    fun buttonColors(
        color: Color = Color.Unspecified,
        disabledColor: Color = Color.Unspecified,
        contentColor: Color = Color.Unspecified,
        disabledContentColor: Color = Color.Unspecified
    ): ButtonColors {
        val scheme = BookaTheme.colorScheme
        val container = if (color == Color.Unspecified) scheme.surfaceContainerHigh else color
        return ButtonColors(
            containerColor = container,
            contentColor = if (contentColor == Color.Unspecified) scheme.onSurface else contentColor,
            disabledContainerColor = if (disabledColor == Color.Unspecified) container.copy(alpha = 0.5f) else disabledColor,
            disabledContentColor = if (disabledContentColor == Color.Unspecified) scheme.disabledOnSurface else disabledContentColor
        )
    }

    @Composable
    fun buttonColorsPrimary(): ButtonColors {
        val scheme = BookaTheme.colorScheme
        return ButtonColors(
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
            disabledContainerColor = scheme.primary.copy(alpha = 0.38f),
            disabledContentColor = scheme.onPrimary.copy(alpha = 0.6f)
        )
    }

    @Composable
    fun textButtonColors(
        color: Color = Color.Unspecified,
        disabledColor: Color = Color.Unspecified,
        textColor: Color = Color.Unspecified,
        disabledTextColor: Color = Color.Unspecified
    ): TextButtonColors {
        val scheme = BookaTheme.colorScheme
        val container = if (color == Color.Unspecified) scheme.surfaceContainerHigh else color
        return TextButtonColors(
            containerColor = container,
            contentColor = if (textColor == Color.Unspecified) scheme.onSurface else textColor,
            disabledContainerColor = if (disabledColor == Color.Unspecified) container.copy(alpha = 0.5f) else disabledColor,
            disabledContentColor = if (disabledTextColor == Color.Unspecified) scheme.disabledOnSurface else disabledTextColor
        )
    }

    @Composable
    fun textButtonColorsPrimary(): TextButtonColors {
        val scheme = BookaTheme.colorScheme
        return TextButtonColors(
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
            disabledContainerColor = scheme.primary.copy(alpha = 0.38f),
            disabledContentColor = scheme.onPrimary.copy(alpha = 0.6f)
        )
    }
}

object ProgressIndicatorDefaults {
    val DefaultLinearProgressIndicatorHeight: Dp = 6.dp
    val DefaultCircularProgressIndicatorSize: Dp = 24.dp
    val DefaultInfiniteProgressIndicatorSize: Dp = 16.dp

    @Composable
    fun progressIndicatorColors(
        foregroundColor: Color = Color.Unspecified,
        backgroundColor: Color = Color.Unspecified
    ): ProgressIndicatorColors {
        val scheme = BookaTheme.colorScheme
        val foreground = if (foregroundColor == Color.Unspecified) scheme.primary else foregroundColor
        val background = if (backgroundColor == Color.Unspecified) foreground.copy(alpha = 0.14f) else backgroundColor
        return ProgressIndicatorColors(foreground, background)
    }
}

@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (!BookaTheme.isCoui) {
        MiuixSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled
        )
    } else {
        CouiSwitch(
            modifier = modifier,
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
fun Checkbox(
    state: ToggleableState,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (!BookaTheme.isCoui) {
        MiuixCheckbox(state = state, onClick = onClick, modifier = modifier, enabled = enabled)
    } else {
        val checked = state == ToggleableState.On
        val interactionModifier = if (onClick != null) {
            val source = remember { MutableInteractionSource() }
            Modifier
                .couiButtonFeedback(CouiTheme.isDark, source, enabled, list = false)
                .toggleable(
                    value = checked,
                    interactionSource = source,
                    indication = null,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { onClick() }
                )
        } else Modifier
        Box(
            modifier = modifier.then(interactionModifier).size(24.dp),
            contentAlignment = Alignment.Center
        ) {
            CouiCheckbox(
                modifier = Modifier.size(24.dp),
                checked = checked,
                enabled = enabled
            )
        }
    }
}

@Composable
fun RadioButton(
    selected: Boolean,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (!BookaTheme.isCoui) {
        MiuixRadioButton(selected = selected, onClick = onClick, modifier = modifier, enabled = enabled)
        return
    }
    val interactionModifier = if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        Modifier
            .couiButtonFeedback(CouiTheme.isDark, source, enabled, list = false)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = null,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
    } else Modifier
    Box(
        modifier = modifier.then(interactionModifier).size(24.dp),
        contentAlignment = Alignment.Center
    ) {
        CouiRadioButton(
            modifier = Modifier.size(24.dp),
            selected = selected,
            enabled = enabled
        )
    }
}

@Composable
fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (!BookaTheme.isCoui) {
        MiuixIconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            content()
        }
    } else {
        CouiButton(
            modifier = modifier.size(40.dp),
            onClick = onClick,
            enabled = enabled,
            style = CouiButtonStyle.Transparent,
            contentPadding = PaddingValues(0.dp)
        ) {
            content()
        }
    }
}

@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = ButtonDefaults.CornerRadius,
    minWidth: Dp = ButtonDefaults.MinWidth,
    minHeight: Dp = ButtonDefaults.MinHeight,
    colors: ButtonColors = ButtonDefaults.buttonColorsPrimary(),
    insideMargin: PaddingValues = ButtonDefaults.InsideMargin,
    content: @Composable RowScope.() -> Unit
) {
    if (!BookaTheme.isCoui) {
        val miuixColors: MiuixButtonColors = MiuixButtonDefaults.buttonColors(
            color = colors.containerColor,
            disabledColor = colors.disabledContainerColor,
            contentColor = colors.contentColor,
            disabledContentColor = colors.disabledContentColor
        )
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            cornerRadius = cornerRadius,
            minWidth = minWidth,
            minHeight = minHeight,
            colors = miuixColors,
            insideMargin = insideMargin,
            content = content
        )
    } else {
        val couiScheme = CouiTheme.colorScheme
        val style = when {
            colors.containerColor == Color.Transparent -> CouiButtonStyle.Transparent
            colors.containerColor == couiScheme.accent || colors.containerColor == couiScheme.controlAccent ->
                CouiButtonStyle.Primary
            else -> CouiButtonStyle.Secondary
        }
        val couiColors = when (style) {
            CouiButtonStyle.Primary -> {
                val base = if (colors.containerColor == couiScheme.accent || colors.containerColor == couiScheme.controlAccent) {
                    CouiButtonDefaults.primaryColors()
                } else {
                    CouiButtonDefaults.primaryColors(colors.containerColor)
                }
                if (colors.contentColor != couiScheme.onAccent) {
                    base.copy(
                        content = colors.contentColor,
                        disabledContent = colors.disabledContentColor
                    )
                } else base
            }
            CouiButtonStyle.Transparent -> CouiButtonDefaults.transparentColors().copy(
                content = colors.contentColor,
                disabledContent = colors.disabledContentColor
            )
            CouiButtonStyle.Secondary -> if (colors.containerColor == couiScheme.container) {
                CouiButtonDefaults.secondaryColors().copy(
                    content = colors.contentColor,
                    disabledContent = colors.disabledContentColor
                )
            } else {
                CouiButtonDefaults.secondaryColors().copy(
                    surface = colors.containerColor,
                    content = colors.contentColor,
                    disabledSurface = colors.disabledContainerColor,
                    disabledContent = colors.disabledContentColor
                )
            }
        }
        CouiButton(
            modifier = modifier.defaultMinSize(minWidth = minWidth, minHeight = minHeight),
            onClick = onClick,
            enabled = enabled,
            style = style,
            colors = couiColors,
            contentPadding = insideMargin,
            content = content
        )
    }
}

@Composable
fun LinearProgressIndicator(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    colors: ProgressIndicatorColors = ProgressIndicatorDefaults.progressIndicatorColors(),
    height: Dp = ProgressIndicatorDefaults.DefaultLinearProgressIndicatorHeight
) {
    if (!BookaTheme.isCoui) {
        val miuixColors: MiuixProgressIndicatorColors = MiuixProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = colors.foregroundColor,
            backgroundColor = colors.backgroundColor
        )
        if (progress != null) {
            MiuixLinearProgressIndicator(
                modifier = modifier,
                progress = progress,
                colors = miuixColors,
                height = height
            )
        } else {
            MiuixLinearProgressIndicator(
                modifier = modifier,
                colors = miuixColors,
                height = height
            )
        }
    } else {
        val fraction = progress?.coerceIn(0f, 1f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && fraction != null) {
            CouiProgressBar(
                modifier = modifier.fillMaxWidth().height(height.coerceAtLeast(8.dp)),
                progress = fraction,
                playing = false,
                thickness = height.coerceAtLeast(2.dp),
                color = colors.foregroundColor,
                trackColor = colors.backgroundColor
            )
        } else {
            val animatedState = if (fraction == null) {
                val transition = rememberInfiniteTransition(label = "coui_linear_progress")
                transition.animateFloat(
                    initialValue = 0.15f,
                    targetValue = 0.85f,
                    animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                    label = "coui_linear_progress_value"
                )
            } else null
            Canvas(
                modifier = modifier
                    .fillMaxWidth()
                    .height(height)
            ) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = colors.backgroundColor,
                    cornerRadius = radius
                )
                val f = (animatedState?.value ?: fraction ?: 0f).coerceIn(0f, 1f)
                if (f > 0f) {
                    drawRoundRect(
                        color = colors.foregroundColor,
                        size = Size(size.width * f, size.height),
                        cornerRadius = radius
                    )
                }
            }
        }
    }
}

@Composable
fun InfiniteProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    size: Dp = ProgressIndicatorDefaults.DefaultInfiniteProgressIndicatorSize
) {
    if (!BookaTheme.isCoui) {
        if (color == Color.Unspecified) {
            MiuixInfiniteProgressIndicator(modifier = modifier, size = size)
        } else {
            MiuixInfiniteProgressIndicator(modifier = modifier, color = color, size = size)
        }
    } else {
        val resolved = if (color == Color.Unspecified) CouiTheme.colorScheme.controlAccent else color
        val transition = rememberInfiniteTransition(label = "coui_infinite_progress")
        val angleState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "coui_infinite_progress_angle"
        )
        Canvas(modifier = modifier.size(size)) {
            val stroke = 2.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = resolved,
                startAngle = angleState.value,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}
@Composable
fun NumberPicker(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    range: IntRange = 0..10,
    label: (Int) -> String = { it.toString() },
    visibleItemCount: Int = 5,
    wrapAround: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default,
    itemHeight: Dp = 42.dp
) {
    if (!BookaTheme.isCoui) {
        top.yukonga.miuix.kmp.basic.NumberPicker(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            range = range,
            label = label,
            visibleItemCount = visibleItemCount,
            wrapAround = wrapAround,
            textStyle = textStyle,
            itemHeight = itemHeight
        )
        return
    }
    com.itos.coui.picker.WheelPicker(
        modifier = modifier
            .couiPickerSelectionLines(CouiTheme.colorScheme.outlineVariant)
            .height(itemHeight * visibleItemCount),
        value = value.coerceIn(range),
        onValueChange = onValueChange,
        valueRange = range,
        label = "",
        enabled = enabled,
        wrap = wrapAround,
        textSize = 16.dp,
        focusTextSize = 18.dp,
        verticalFading = true,
        formatter = { label(it) }
    )
}

@Composable
fun BookaRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    minSeparation: Float = 0f,
    steps: Int = 0,
    showTickMarks: Boolean = false,
    onValueChangeFinished: () -> Unit = {}
) {
    val maxStart = (valueRange.endInclusive - minSeparation).coerceAtLeast(valueRange.start)
    val safeStart = value.start.coerceIn(valueRange.start, maxStart)
    val safeEnd = value.endInclusive.coerceIn((safeStart + minSeparation).coerceAtMost(valueRange.endInclusive), valueRange.endInclusive)
    val safeValue = safeStart..safeEnd
    if (!BookaTheme.isCoui) {
        MiuixRangeSlider(
            value = safeValue,
            onValueChange = { raw ->
                val adjusted = if (raw.endInclusive - raw.start < minSeparation) {
                    val startMoved = kotlin.math.abs(raw.start - safeValue.start) >=
                        kotlin.math.abs(raw.endInclusive - safeValue.endInclusive)
                    if (startMoved) {
                        val s = raw.start.coerceIn(
                            valueRange.start,
                            (safeValue.endInclusive - minSeparation).coerceAtLeast(valueRange.start)
                        )
                        s..safeValue.endInclusive
                    } else {
                        val e = raw.endInclusive.coerceIn(
                            (safeValue.start + minSeparation).coerceAtMost(valueRange.endInclusive),
                            valueRange.endInclusive
                        )
                        safeValue.start..e
                    }
                } else {
                    val clampedStart = raw.start.coerceIn(valueRange.start, maxStart)
                    val clampedEnd = raw.endInclusive.coerceIn(
                        (clampedStart + minSeparation).coerceAtMost(valueRange.endInclusive),
                        valueRange.endInclusive
                    )
                    clampedStart..clampedEnd
                }
                onValueChange(adjusted)
            },
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            showKeyPoints = showTickMarks
        )
    } else {
        CouiRangeSlider(
            modifier = modifier,
            value = safeValue,
            onValueChange = onValueChange,
            valueRange = valueRange,
            minSeparation = minSeparation,
            steps = steps,
            showTickMarks = showTickMarks,
            enabled = enabled,
            onValueChangeFinished = onValueChangeFinished
        )
    }
}
