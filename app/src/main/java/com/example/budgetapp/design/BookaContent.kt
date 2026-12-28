package com.example.budgetapp.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.symbol.Symbol as MiuixSymbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * 与 Miuix `Text` 保持相同参数名的跨引擎文本组件。
 * COUI 下使用 COUI 字体族/字重与语义内容色，字号与行高完全沿用原调用值，避免整体缩小或排版跳动。
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = TextStyle.Default
) {
    if (!BookaTheme.isCoui) {
        if (style == TextStyle.Default) {
            MiuixText(
                text = text,
                modifier = modifier,
                color = color,
                fontSize = fontSize,
                fontStyle = fontStyle,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                letterSpacing = letterSpacing,
                textDecoration = textDecoration,
                textAlign = textAlign,
                lineHeight = lineHeight,
                overflow = overflow,
                softWrap = softWrap,
                maxLines = maxLines,
                minLines = minLines
            )
        } else {
            MiuixText(
                text = text,
                modifier = modifier,
                color = color,
                fontSize = fontSize,
                fontStyle = fontStyle,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                letterSpacing = letterSpacing,
                textDecoration = textDecoration,
                textAlign = textAlign,
                lineHeight = lineHeight,
                overflow = overflow,
                softWrap = softWrap,
                maxLines = maxLines,
                minLines = minLines,
                style = style
            )
        }
    } else {
        val resolvedStyle = resolveCouiTextStyle(
            style = style,
            color = color,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight
        )
        BasicText(
            text = text,
            modifier = modifier,
            style = resolvedStyle,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines
        )
    }
}

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = TextStyle.Default
) {
    if (!BookaTheme.isCoui) {
        if (style == TextStyle.Default) {
            MiuixText(
                text = text,
                modifier = modifier,
                color = color,
                fontSize = fontSize,
                fontStyle = fontStyle,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                letterSpacing = letterSpacing,
                textDecoration = textDecoration,
                textAlign = textAlign,
                lineHeight = lineHeight,
                overflow = overflow,
                softWrap = softWrap,
                maxLines = maxLines,
                minLines = minLines
            )
        } else {
            MiuixText(
                text = text,
                modifier = modifier,
                color = color,
                fontSize = fontSize,
                fontStyle = fontStyle,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                letterSpacing = letterSpacing,
                textDecoration = textDecoration,
                textAlign = textAlign,
                lineHeight = lineHeight,
                overflow = overflow,
                softWrap = softWrap,
                maxLines = maxLines,
                minLines = minLines,
                style = style
            )
        }
    } else {
        val resolvedStyle = resolveCouiTextStyle(
            style = style,
            color = color,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight
        )
        BasicText(
            text = text,
            modifier = modifier,
            style = resolvedStyle,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines
        )
    }
}

@Composable
private fun resolveCouiTextStyle(
    style: TextStyle,
    color: Color,
    fontSize: TextUnit,
    fontStyle: FontStyle?,
    fontWeight: FontWeight?,
    fontFamily: FontFamily?,
    letterSpacing: TextUnit,
    textDecoration: TextDecoration?,
    textAlign: TextAlign?,
    lineHeight: TextUnit
): TextStyle {
    // COUI 模式下优先继承槽位 LocalCouiTextStyle（如 Button / TopAppBar / Chip / Dialog），
    // 未提供时退回 CouiTheme.typography.body，绝不回读 Miuix 排版。
    val slotStyle = LocalCouiTextStyle.current
    val base = when {
        style != TextStyle.Default -> style
        slotStyle != TextStyle.Default -> slotStyle
        else -> CouiTheme.typography.body
    }
    val resolvedColor = when {
        color != Color.Unspecified -> color
        base.color != Color.Unspecified -> base.color
        else -> BookaTheme.contentColor
    }
    return base.merge(
        TextStyle(
            color = resolvedColor,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign ?: base.textAlign,
            lineHeight = lineHeight
        )
    )
}

@Composable
fun Icon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified
) {
    if (!BookaTheme.isCoui) {
        MiuixIcon(imageVector = imageVector, contentDescription = contentDescription, modifier = modifier, tint = tint)
    } else {
        val mapped = couiSymbolVector(imageVector.name)
        if (tint == Color.Unspecified) {
            CouiIcon(
                modifier = modifier,
                imageVector = mapped ?: imageVector,
                contentDescription = contentDescription
            )
        } else {
            CouiIcon(
                modifier = modifier,
                imageVector = mapped ?: imageVector,
                contentDescription = contentDescription,
                tint = tint
            )
        }
    }
}

@Composable
fun Icon(
    bitmap: ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified
) {
    if (!BookaTheme.isCoui) {
        MiuixIcon(bitmap = bitmap, contentDescription = contentDescription, modifier = modifier, tint = tint)
    } else {
        if (tint == Color.Unspecified) {
            CouiIcon(
                modifier = modifier,
                bitmap = bitmap,
                contentDescription = contentDescription
            )
        } else {
            CouiIcon(
                modifier = modifier,
                bitmap = bitmap,
                contentDescription = contentDescription,
                tint = tint
            )
        }
    }
}

@Composable
fun Icon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified
) {
    if (!BookaTheme.isCoui) {
        MiuixIcon(painter = painter, contentDescription = contentDescription, modifier = modifier, tint = tint)
    } else {
        if (tint == Color.Unspecified) {
            CouiIcon(
                modifier = modifier,
                painter = painter,
                contentDescription = contentDescription
            )
        } else {
            CouiIcon(
                modifier = modifier,
                painter = painter,
                contentDescription = contentDescription,
                tint = tint
            )
        }
    }
}

@Composable
fun Symbol(
    symbol: VariableSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified
) {
    if (!BookaTheme.isCoui) {
        MiuixSymbol(symbol = symbol, contentDescription = contentDescription, modifier = modifier, tint = tint)
    } else {
        val couiVector = couiSymbolVector(symbol.name)
        if (couiVector != null) {
            if (tint == Color.Unspecified) {
                CouiIcon(
                    modifier = modifier,
                    imageVector = couiVector,
                    contentDescription = contentDescription
                )
            } else {
                CouiIcon(
                    modifier = modifier,
                    imageVector = couiVector,
                    contentDescription = contentDescription,
                    tint = tint
                )
            }
        } else {
            // CouiIcons 尚未覆盖的业务图标保留矢量轮廓，颜色跟随 COUI 内容色槽位。
            val painter = rememberSymbolPainter(symbol)
            if (tint == Color.Unspecified) {
                CouiIcon(
                    modifier = modifier,
                    painter = painter,
                    contentDescription = contentDescription
                )
            } else {
                CouiIcon(
                    modifier = modifier,
                    painter = painter,
                    contentDescription = contentDescription,
                    tint = tint
                )
            }
        }
    }
}

@Composable
private fun couiSymbolVector(name: String): ImageVector? {
    return when (name.lowercase()) {
        "add" -> CouiIcons.Outlined.Add
        "addcircle" -> CouiIcons.Outlined.AddCircle
        "back", "chevronbackward" -> CouiIcons.Outlined.Back
        "next", "chevronforward" -> CouiIcons.Outlined.Next
        "popup", "chevrondown" -> CouiIcons.Outlined.Popup
        "close", "close1", "close2" -> CouiIcons.Outlined.Close
        "search" -> CouiIcons.Outlined.Search
        "more" -> CouiIcons.Outlined.More
        "settings", "settings1" -> CouiIcons.Outlined.Setting
        "delete" -> CouiIcons.Outlined.Delete
        "edit" -> CouiIcons.Outlined.Pen
        "share" -> CouiIcons.Outlined.Share
        "send" -> CouiIcons.Outlined.Send
        "info" -> CouiIcons.Outlined.Info
        "gift" -> CouiIcons.Outlined.Gift
        "image" -> CouiIcons.Outlined.Photo
        "album" -> CouiIcons.Outlined.Album
        "camera" -> CouiIcons.Outlined.Camera
        "keyboard" -> CouiIcons.Outlined.Keyboard
        "scan" -> CouiIcons.Outlined.Scan
        "filter" -> CouiIcons.Outlined.ListFilter
        "tune" -> CouiIcons.Outlined.SliderCustom
        "theme", "darklight" -> CouiIcons.Outlined.DarkLight
        "clouddata" -> CouiIcons.Outlined.CloudData
        "cloudlink" -> CouiIcons.Outlined.CloudLink
        "favorite", "starred" -> CouiIcons.Outlined.Favorite
        "translate" -> CouiIcons.Outlined.Translate
        "wandspark", "ai" -> CouiIcons.Outlined.WandSpark
        "headset" -> CouiIcons.Outlined.Headset
        "layers" -> CouiIcons.Outlined.LayoutSpliced
        else -> null
    }
}

@Composable
fun HorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = Color.Unspecified
) {
    if (!BookaTheme.isCoui) {
        MiuixHorizontalDivider(modifier = modifier, thickness = thickness, color = color)
    } else if (thickness <= 1.dp) {
        if (color == Color.Unspecified) {
            CouiDivider(modifier = modifier)
        } else {
            CouiDivider(modifier = modifier, color = color)
        }
    } else {
        val resolvedColor = if (color == Color.Unspecified) CouiTheme.colorScheme.outlineVariant else color
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(thickness)
                .background(resolvedColor)
        )
    }
}
