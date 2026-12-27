package com.example.budgetapp.miuix.record

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.miuix.BudgetMiuixTheme
import com.example.budgetapp.miuix.MiuixOs4SystemBars
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.viewmodel.FinanceViewModel

/**
 * 快捷设置磁贴记账入口：全屏承载 Miuix「记一笔」面板（[QuickRecordSheet]），
 * 替代旧版 XML 悬浮记账窗。
 */
class MiuixQuickAddActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)
        val viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val sessionKey = (SystemClock.uptimeMillis() and 0x7fffffffL).toInt()
        setContent {
            BudgetMiuixTheme {
                QuickRecordSheet(
                    show = true,
                    viewModel = viewModel,
                    sessionKey = sessionKey,
                    onDismiss = {
                        finish()
                        @Suppress("DEPRECATION")
                        overridePendingTransition(0, 0)
                    },
                    fullscreen = true
                )
            }
        }
    }
}