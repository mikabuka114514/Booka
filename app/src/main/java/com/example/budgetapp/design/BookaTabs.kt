package com.example.budgetapp.design

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

class TabRowColors internal constructor(
    internal val selectedBackgroundColor: Color,
    internal val selectedContentColor: Color,
    internal val backgroundColor: Color,
    internal val contentColor: Color
)

object TabRowDefaults {
    val TabRowHeight: Dp = 40.dp
    val TabRowCornerRadius: Dp = 16.dp

    @Composable
    fun tabRowColors(
        backgroundColor: Color = Color.Transparent,
        contentColor: Color = Color.Unspecified,
        selectedBackgroundColor: Color = Color.Unspecified,
        selectedContentColor: Color = Color.Unspecified
    ): TabRowColors {
        val scheme = BookaTheme.colorScheme
        return TabRowColors(
            selectedBackgroundColor = if (selectedBackgroundColor == Color.Unspecified) scheme.primary else selectedBackgroundColor,
            selectedContentColor = if (selectedContentColor == Color.Unspecified) scheme.onPrimary else selectedContentColor,
            backgroundColor = backgroundColor,
            contentColor = if (contentColor == Color.Unspecified) scheme.onSurface else contentColor
        )
    }
}

object TextFieldDefaults {
    val CornerRadius: Dp = 16.dp
}