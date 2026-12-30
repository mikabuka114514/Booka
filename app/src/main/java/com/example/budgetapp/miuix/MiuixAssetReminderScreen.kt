package com.example.budgetapp.miuix

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Wallet
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.budgetapp.util.AssetReminderManager
import java.util.Locale
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.HorizontalDivider
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.BookaTheme as MiuixTheme

private val expiryDayOptions = listOf(1, 2, 3, 5, 7, 10, 14)

private fun formatThreshold(value: Double): String {
    return if (Math.abs(value - Math.rint(value)) < 0.0001) {
        value.toLong().toString()
    } else {
        String.format(Locale.CHINA, "%.2f", value)
    }
}

@Composable
internal fun MiuixAssetReminderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val appPrefs = remember {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
    }
    val defaultSymbol = remember {
        appPrefs.getString("default_currency_symbol", "¥")?.takeIf { it.isNotBlank() } ?: "¥"
    }

    var balanceEnabled by remember { mutableStateOf(AssetReminderManager.isBalanceEnabled(context)) }
    var thresholdText by remember {
        mutableStateOf(formatThreshold(AssetReminderManager.getBalanceThreshold(context)))
    }
    var expiryEnabled by remember { mutableStateOf(AssetReminderManager.isExpiryEnabled(context)) }
    var daysBefore by remember { mutableIntStateOf(AssetReminderManager.getExpiryDaysBefore(context)) }
    var permissionGranted by remember { mutableStateOf(AssetReminderManager.canPostNotifications(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (!granted) {
            MiuixToastHelper.showShort(context, "未授予通知权限，开启系统通知后提醒才会送达")
        }
    }
    val requestPermissionIfNeeded: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && !AssetReminderManager.canPostNotifications(context)
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = AssetReminderManager.canPostNotifications(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    MiuixAdaptiveScaffold(title = "资产提醒", onBack = onBack) { paddingValues, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = paddingValues.calculateTopPadding() + 10.dp,
                bottom = paddingValues.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if ((balanceEnabled || expiryEnabled) && !permissionGranted) {
                item {
                    SmallTitle(text = "通知权限")
                    MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "尚未授予通知权限，提醒设置已保存，但通知暂时无法送达。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    text = "授予通知权限",
                                    onClick = { requestPermissionIfNeeded() },
                                    colors = ButtonDefaults.textButtonColorsPrimary()
                                )
                                TextButton(
                                    text = "系统通知设置",
                                    onClick = {
                                        try {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } catch (_: Throwable) {
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "余额提醒")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "余额不足提醒",
                        summary = "资产账户余额低于阈值时通知提醒（仅比较与默认货币相同的资产账户）",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Wallet, Color(0xFFEF4444)) },
                        checked = balanceEnabled,
                        onCheckedChange = { checked ->
                            balanceEnabled = checked
                            AssetReminderManager.setBalanceEnabled(context, checked)
                            if (checked) requestPermissionIfNeeded()
                        }
                    )
                    if (balanceEnabled) {
                        HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "余额提醒阈值",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface
                            )
                            TextField(
                                value = thresholdText,
                                onValueChange = { input ->
                                    if (input.isEmpty() || input.matches(Regex("^\\d{0,9}(\\.\\d{0,2})?$"))) {
                                        thresholdText = input
                                        input.toDoubleOrNull()?.let {
                                            AssetReminderManager.setBalanceThreshold(context, it)
                                        }
                                    }
                                },
                                label = "低于该金额时提醒（$defaultSymbol）",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "只提醒余额严格低于阈值的资产账户；同一账户每天最多提醒一次，不同币种账户不直接比较。",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "定期到期提醒")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    MiuixSwitchPreference(
                        title = "定期存款到期提醒",
                        summary = "已设置存入时间与存期的定期存款临近到期日时通知提醒",
                        startAction = { SettingsIconBadge(MiuixIcons.Symbol.Alarm, Color(0xFFFF8F1F)) },
                        checked = expiryEnabled,
                        onCheckedChange = { checked ->
                            expiryEnabled = checked
                            AssetReminderManager.setExpiryEnabled(context, checked)
                            if (checked) requestPermissionIfNeeded()
                        }
                    )
                    if (expiryEnabled) {
                        HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.5f))
                        val daysIndex = expiryDayOptions.indexOf(daysBefore).let {
                            if (it >= 0) it else expiryDayOptions.indexOf(3)
                        }
                        MiuixDropdownPreference(
                            title = "提前提醒天数",
                            summary = "到期日当天及之前 ${daysBefore} 天内提醒（同一到期日仅提醒一次）",
                            startAction = { SettingsIconBadge(MiuixIcons.Symbol.Timer, Color(0xFF2F7BFF)) },
                            items = expiryDayOptions.map { "提前 $it 天" },
                            selectedIndex = daysIndex.coerceAtLeast(0),
                            onSelectedIndexChange = { index ->
                                val next = expiryDayOptions[index]
                                daysBefore = next
                                AssetReminderManager.setExpiryDaysBefore(context, next)
                            }
                        )
                        Text(
                            text = "到期日按存入日期 + 存期月数计算；已结息的定期不会重复提醒。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
                        )
                    }
                }
            }

            item {
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "提醒由系统后台任务每日检查；应用被系统强制停止或省电策略限制时，通知可能延迟送达。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}