package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import com.example.budgetapp.util.CurrencyUtils
import com.example.budgetapp.util.ExchangeRateManager
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import com.example.budgetapp.util.TransferDiscountRules
import com.example.budgetapp.viewmodel.FinanceViewModel
import com.example.budgetapp.design.ButtonDefaults
import com.example.budgetapp.design.Text
import com.example.budgetapp.design.GlassDropdownPreference
import com.example.budgetapp.design.BookaTheme as MiuixTheme
import java.util.Locale

/**
 * Full-screen Miuix page for transferring balance between two asset accounts ("资产转移").
 */
class MiuixAssetTransferActivity : ComponentActivity() {

    private lateinit var viewModel: FinanceViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeConfig.applyNightMode(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        MiuixOs4SystemBars.apply(this)

        viewModel = ViewModelProvider(this)[FinanceViewModel::class.java]
        val prefillToAssetId = intent.getIntExtra(EXTRA_TO_ASSET_ID, -1)
        val prefillAmount = intent.getDoubleExtra(EXTRA_PREFILL_AMOUNT, 0.0)
        val prefillNote = intent.getStringExtra(EXTRA_PREFILL_NOTE) ?: ""
        val sourceBounds = CardSourceBounds.readFromIntent(intent)

        setContent {
            MiuixCardExpandContainer(
                sourceBounds = sourceBounds,
                onDismissed = { finish() }
            ) { controller ->
                MiuixAssetTransferScreen(
                    viewModel = viewModel,
                    prefillToAssetId = prefillToAssetId,
                    prefillAmount = prefillAmount,
                    prefillNote = prefillNote,
                    onFinish = { controller.dismiss() }
                )
            }
        }
    }

    companion object {
        private const val EXTRA_TO_ASSET_ID = "extra_to_asset_id"
        private const val EXTRA_PREFILL_AMOUNT = "extra_prefill_amount"
        private const val EXTRA_PREFILL_NOTE = "extra_prefill_note"

        @JvmStatic
        fun start(context: Context) {
            startFromBounds(context, null)
        }

        @JvmStatic
        fun startFromBounds(context: Context, bounds: CardSourceBounds?) {
            CardSourceBounds.startActivity(
                context,
                Intent(context, MiuixAssetTransferActivity::class.java),
                bounds
            )
        }

        @JvmStatic
        @JvmOverloads
        fun startForRepayment(
            context: Context,
            targetAssetId: Int,
            prefillAmount: Double,
            note: String = ""
        ) {
            val intent = Intent(context, MiuixAssetTransferActivity::class.java).apply {
                putExtra(EXTRA_TO_ASSET_ID, targetAssetId)
                putExtra(EXTRA_PREFILL_AMOUNT, prefillAmount)
                putExtra(EXTRA_PREFILL_NOTE, note)
            }
            context.startActivity(intent)
        }
    }
}

private fun sanitizeTransferDecimal(input: String): String {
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

@Composable
private fun MiuixAssetTransferScreen(
    viewModel: FinanceViewModel,
    prefillToAssetId: Int = -1,
    prefillAmount: Double = 0.0,
    prefillNote: String = "",
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val allAssets by viewModel.allAssets.observeAsState(emptyList())

    val prefs = remember { context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE) }
    val isCurrencyEnabled = remember { prefs.getBoolean("enable_currency", false) }
    val singleCurrencyMode = remember { prefs.getBoolean("single_currency_mode", false) }

    val fromItems = remember(allAssets) {
        buildList {
            add("请选择转出账户")
            allAssets.forEach { acc ->
                val sym = if (!acc.currencySymbol.isNullOrEmpty()) acc.currencySymbol else "¥"
                add("${acc.name} ($sym${String.format(Locale.US, "%.2f", acc.amount)})")
            }
        }
    }
    val toItems = remember(allAssets) {
        buildList {
            add("请选择转入账户")
            allAssets.forEach { acc ->
                val sym = if (!acc.currencySymbol.isNullOrEmpty()) acc.currencySymbol else "¥"
                add("${acc.name} ($sym${String.format(Locale.US, "%.2f", acc.amount)})")
            }
        }
    }

    var fromIndex by remember { mutableIntStateOf(0) }
    var toIndex by remember { mutableIntStateOf(0) }
    var amountText by remember {
        mutableStateOf(if (prefillAmount > 0.005) String.format(Locale.US, "%.2f", prefillAmount) else "")
    }
    var discountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf(prefillNote) }
    var conversionHint by remember { mutableStateOf<String?>(null) }
    var prefillApplied by remember { mutableStateOf(false) }
    // 手续费：默认从转账金额中扣除；支持固定金额 / 万分比费率；默认关闭另记支出模式
    var feeText by remember { mutableStateOf("") }
    var feeAsRate by remember { mutableStateOf(false) }
    var feeDeductFromAmount by remember {
        mutableStateOf(!prefs.getBoolean("key_transfer_fee_separate_default", false))
    }
    var presetList by remember { mutableStateOf(com.example.budgetapp.util.TransferPresetStore.load(context)) }
    var presetRevision by remember { mutableIntStateOf(0) }

    // 手续费试算与等效费率
    val feePreview = remember(amountText, feeText, feeAsRate, feeDeductFromAmount) {
        val amount = amountText.trim().toDoubleOrNull() ?: 0.0
        val rawFee = feeText.trim().toDoubleOrNull() ?: 0.0
        val fee = if (feeAsRate) {
            com.example.budgetapp.util.TransferFeeCalculator.feeFromRate(amount, rawFee)
        } else {
            com.example.budgetapp.util.TransferFeeCalculator.round2(rawFee)
        }
        val result = if (amount > 0.0) {
            com.example.budgetapp.util.TransferFeeCalculator.compute(amount, fee, feeDeductFromAmount)
        } else null
        Triple(fee, result, amount)
    }

    LaunchedEffect(allAssets, prefillToAssetId) {
        if (!prefillApplied && prefillToAssetId > 0 && allAssets.isNotEmpty()) {
            prefillApplied = true
            val targetIdx = allAssets.indexOfFirst { it.id == prefillToAssetId }
            if (targetIdx >= 0) {
                toIndex = targetIdx + 1
            }
            val defaultAssetId = com.example.budgetapp.util.AssistantConfig(context).defaultAssetId
            val defIdx = allAssets.indexOfFirst { it.id == defaultAssetId && it.id != prefillToAssetId }
            if (defIdx >= 0) {
                fromIndex = defIdx + 1
            } else {
                val firstNormal = allAssets.indexOfFirst { it.type == 0 && it.id != prefillToAssetId }
                if (firstNormal >= 0) fromIndex = firstNormal + 1
            }
        }
    }

    // 实时货币转换提示
    LaunchedEffect(fromIndex, toIndex, amountText, allAssets) {
        if (!isCurrencyEnabled || !singleCurrencyMode || fromIndex <= 0 || toIndex <= 0) {
            conversionHint = null
            return@LaunchedEffect
        }
        val fromAcc = allAssets.getOrNull(fromIndex - 1)
        val toAcc = allAssets.getOrNull(toIndex - 1)
        val amount = amountText.trim().toDoubleOrNull()
        if (fromAcc == null || toAcc == null || amount == null || amount <= 0.0) {
            conversionHint = null
            return@LaunchedEffect
        }
        val fromSym = if (!fromAcc.currencySymbol.isNullOrEmpty()) fromAcc.currencySymbol else "¥"
        val toSym = if (!toAcc.currencySymbol.isNullOrEmpty()) toAcc.currencySymbol else "¥"
        val fromCode = CurrencyUtils.symbolToCode(fromSym)
        val toCode = CurrencyUtils.symbolToCode(toSym)
        if (fromCode == toCode) {
            conversionHint = null
            return@LaunchedEffect
        }
        val rateManager = ExchangeRateManager(context)
        rateManager.getExchangeRate(fromCode, toCode, object : ExchangeRateManager.ExchangeRateCallback {
            override fun onSuccess(rate: Double) {
                val converted = amount * rate
                conversionHint = String.format(
                    Locale.CHINA,
                    "约等于 %s%.2f（汇率 1 %s = %.4f %s）",
                    toSym, converted, fromCode, rate, toCode
                )
            }

            override fun onError(errorMessage: String) {
                conversionHint = null
            }
        })
    }

    MiuixAdaptiveScaffold(
        title = "资产转移",
        onBack = onFinish
    ) { innerPadding, listState ->
        LazyColumn(
            overscrollEffect = rememberBookaOverscrollEffect(),
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SmallTitle(text = "转移账户")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "转出账户",
                        items = fromItems,
                        selectedIndex = fromIndex.coerceIn(0, fromItems.lastIndex),
                        onSelectedIndexChange = {
                            HapticUtils.tick(hostView)
                            fromIndex = it
                        }
                    )
                    GlassDropdownPreference(
                            backdrop = LocalMiuixBackdrop.current,
                            title = "转入账户",
                        items = toItems,
                        selectedIndex = toIndex.coerceIn(0, toItems.lastIndex),
                        onSelectedIndexChange = {
                            HapticUtils.tick(hostView)
                            toIndex = it
                        }
                    )
                }
            }

            item {
                SmallTitle(text = "常用转账组合")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val presets = presetList
                        if (presets.isEmpty()) {
                            Text(
                                text = "还没有常用转账组合，可在下方添加，一键填入常用卡组",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                presets.forEach { preset ->
                                    val fromAcc = allAssets.firstOrNull { it.id == preset.fromId }
                                    val toAcc = allAssets.firstOrNull { it.id == preset.toId }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                            .clickable {
                                                val fi = allAssets.indexOfFirst { it.id == preset.fromId }
                                                val ti = allAssets.indexOfFirst { it.id == preset.toId }
                                                if (fi >= 0) fromIndex = fi + 1
                                                if (ti >= 0) toIndex = ti + 1
                                                noteText = preset.note
                                                feeText = if (preset.rate > 0.0) {
                                                    feeAsRate = true
                                                    com.example.budgetapp.util.TransferFeeCalculator.round2(preset.rate).toString()
                                                } else if (preset.fee > 0.0) {
                                                    feeAsRate = false
                                                    String.format(Locale.US, "%.2f", preset.fee)
                                                } else {
                                                    feeAsRate = false
                                                    ""
                                                }
                                                discountText = ""
                                                MiuixToastHelper.showShort(context, "已填入常用组合")
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = preset.name.ifBlank {
                                                "${fromAcc?.name ?: "转出"} → ${toAcc?.name ?: "转入"}"
                                            },
                                            fontSize = 12.5.sp,
                                            color = MiuixTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            TextButton(
                                text = "保存当前为常用组合",
                                onClick = {
                                    if (fromIndex <= 0 || toIndex <= 0) {
                                        MiuixToastHelper.showShort(context, "请先选择转出和转入账户")
                                        return@TextButton
                                    }
                                    val act = context as? android.app.Activity
                                    if (act == null) return@TextButton
                                    MiuixDialogHelper.showTextInputDialog(
                                        act,
                                        "保存常用转账组合",
                                        "组合名称（如：工资卡转零钱通）",
                                        "保存",
                                        "取消",
                                        java.util.function.Consumer { rawName ->
                                            val fromAcc = allAssets.getOrNull(fromIndex - 1)
                                            val toAcc = allAssets.getOrNull(toIndex - 1)
                                            if (fromAcc == null || toAcc == null) return@Consumer
                                            val name = rawName.trim().ifEmpty {
                                                "${fromAcc.name} → ${toAcc.name}"
                                            }
                                            val rawFee = feeText.trim().toDoubleOrNull() ?: 0.0
                                            val preset = com.example.budgetapp.util.TransferPresetStore.Preset(
                                                name,
                                                fromAcc.id,
                                                toAcc.id,
                                                noteText.trim(),
                                                if (feeAsRate) 0.0 else rawFee,
                                                if (feeAsRate) rawFee else 0.0
                                            )
                                            presetList = com.example.budgetapp.util.TransferPresetStore
                                                .upsert(context, preset)
                                            presetRevision++
                                            MiuixToastHelper.showShort(context, "已保存常用转账组合")
                                        }
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = "转账信息")
                MiuixSubPageCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextField(
                            value = amountText,
                            onValueChange = { amountText = sanitizeTransferDecimal(it) },
                            label = "转账金额",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        val hint = conversionHint
                        if (!hint.isNullOrEmpty()) {
                            Text(
                                text = hint,
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        TextField(
                            value = discountText,
                            onValueChange = { discountText = sanitizeTransferDecimal(it) },
                            label = "优惠金额（选填）",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "手续费方式",
                                fontSize = 12.5.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            listOf(false to "按金额", true to "按费率‱").forEach { (asRate, label) ->
                                val selected = feeAsRate == asRate
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                        )
                                        .clickable {
                                            feeAsRate = asRate
                                            // 切换输入方式时清空原值，避免金额与费率数值混用
                                            feeText = ""
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        color = if (selected) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                        TextField(
                            value = feeText,
                            onValueChange = { feeText = sanitizeTransferDecimal(it) },
                            label = if (feeAsRate) "手续费率（万分比 ‱，如 10 = 0.1%）" else "转账手续费（选填）",
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (feeDeductFromAmount) "从转账金额中扣除手续费" else "手续费另记为转出账户支出",
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (feeDeductFromAmount) "转入账户到账 = 转账金额 - 手续费"
                                    else "转入全额到账，手续费另记一笔支出（不计预算）",
                                    fontSize = 11.5.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            com.example.budgetapp.design.Switch(
                                checked = !feeDeductFromAmount,
                                onCheckedChange = { feeDeductFromAmount = !it }
                            )
                        }
                        val (previewFee, feeResult, previewAmount) = feePreview
                        if (previewAmount > 0.0 && feeResult != null) {
                            if (feeResult.error != null) {
                                Text(
                                    text = feeResult.error,
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.error
                                )
                            } else if (previewFee > 0.0) {
                                Text(
                                    text = String.format(
                                        Locale.CHINA,
                                        "转出 %.2f，实到 %.2f，手续费 %.2f（等效费率 %.2f‱）",
                                        feeResult.totalOutflow,
                                        feeResult.actualReceived,
                                        feeResult.fee,
                                        feeResult.effectiveRateBps
                                    ),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                        }
                        TextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = "转账用途 / 备注（选填）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    text = "确认转移",
                    onClick = {
                        if (fromIndex <= 0 || toIndex <= 0) {
                            HapticUtils.reject(hostView)
                            MiuixToastHelper.showShort(context, "请选择转出和转入账户")
                            return@TextButton
                        }
                        if (fromIndex == toIndex) {
                            HapticUtils.reject(hostView)
                            MiuixToastHelper.showShort(context, "转出和转入账户不能相同")
                            return@TextButton
                        }
                        val amount = amountText.trim().toDoubleOrNull()
                        if (amount == null || amount <= 0.0) {
                            HapticUtils.reject(hostView)
                            MiuixToastHelper.showShort(context, "请输入有效的转账金额")
                            return@TextButton
                        }
                        var discount = 0.0
                        if (discountText.trim().isNotEmpty()) {
                            val parsedDiscount = discountText.trim().toDoubleOrNull()
                            if (parsedDiscount == null || parsedDiscount < 0.0) {
                                HapticUtils.reject(hostView)
                                MiuixToastHelper.showShort(context, "优惠金额格式不正确")
                                return@TextButton
                            }
                            if (!TransferDiscountRules.canApplyDiscount(amount, parsedDiscount)) {
                                HapticUtils.reject(hostView)
                                MiuixToastHelper.showShort(context, "优惠金额不能大于或等于转账金额")
                                return@TextButton
                            }
                            discount = parsedDiscount
                        }
                        val fromAccount = allAssets.getOrNull(fromIndex - 1)
                        val toAccount = allAssets.getOrNull(toIndex - 1)
                        if (fromAccount == null || toAccount == null) {
                            HapticUtils.reject(hostView)
                            MiuixToastHelper.showShort(context, "账户信息加载中，请重试")
                            return@TextButton
                        }
                        val rawFee = feeText.trim().toDoubleOrNull() ?: 0.0
                        val fee = if (feeAsRate) {
                            com.example.budgetapp.util.TransferFeeCalculator.feeFromRate(amount, rawFee)
                        } else rawFee
                        if (feeText.trim().isNotEmpty() && rawFee < 0.0) {
                            HapticUtils.reject(hostView)
                            MiuixToastHelper.showShort(context, "手续费必须是有效的非负金额")
                            return@TextButton
                        }
                        if (fee > 0.004) {
                            if (discount > 0.004) {
                                HapticUtils.reject(hostView)
                                MiuixToastHelper.showShort(context, "优惠与手续费暂不支持同时使用")
                                return@TextButton
                            }
                            val result = com.example.budgetapp.util.TransferFeeCalculator.compute(
                                amount, fee, feeDeductFromAmount
                            )
                            if (result.error != null) {
                                HapticUtils.reject(hostView)
                                MiuixToastHelper.showShort(context, result.error)
                                return@TextButton
                            }
                            viewModel.transferAssetWithFee(
                                fromAccount, toAccount, amount, result.fee,
                                !feeDeductFromAmount, noteText.trim()
                            )
                        } else {
                            viewModel.transferAsset(fromAccount, toAccount, amount, discount, noteText.trim())
                        }
                        HapticUtils.confirm(hostView)
                        MiuixToastHelper.showShort(
                            context,
                            if (fee > 0.004) String.format(
                                Locale.CHINA, "资产转移成功（手续费 %.2f）", fee
                            ) else "资产转移成功"
                        )
                        onFinish()
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
