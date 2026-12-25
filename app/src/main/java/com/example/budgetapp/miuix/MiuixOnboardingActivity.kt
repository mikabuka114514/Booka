package com.example.budgetapp.miuix

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.budgetapp.MainActivity
import com.example.budgetapp.ai.AiConfig
import com.example.budgetapp.ui.AiSettingActivity
import com.example.budgetapp.ui.AssistantManagerActivity
import com.example.budgetapp.ui.SettingsActivity
import com.example.budgetapp.ui.WebdavSettingsActivity
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.CategoryPresetDefinitions
import com.example.budgetapp.util.HapticUtils
import com.example.budgetapp.util.ThemeConfig
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首次进入的 3 页引导欢迎页：
 * 1. 欢迎与外观定调（深浅色 / Monet 动态取色实时预览）
 * 2. 预算与常用分类（月度预算、预设收支分类勾选）
 * 3. 准备就绪（AI 记账助手、自动记账、导入与 WebDAV 快捷入口）
 *
 * 页面 UI 组件拆分在 MiuixOnboardingPages.kt。
 */
class MiuixOnboardingActivity : ComponentActivity() {

    companion object {
        const val KEY_ONBOARDING_COMPLETED = "onboarding_completed_v1"
        private const val EXTRA_FROM_SETTINGS = "extra_from_settings"
        private const val PAGE_COUNT = 5

        @JvmStatic
        fun isCompleted(context: Context): Boolean {
            return context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ONBOARDING_COMPLETED, false)
        }

        @JvmStatic
        fun markCompleted(context: Context) {
            context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ONBOARDING_COMPLETED, true)
                .apply()
        }

        @JvmStatic
        @JvmOverloads
        fun start(context: Context, fromSettings: Boolean = false) {
            val intent = Intent(context, MiuixOnboardingActivity::class.java).apply {
                putExtra(EXTRA_FROM_SETTINGS, fromSettings)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT

        val fromSettings = intent.getBooleanExtra(EXTRA_FROM_SETTINGS, false)

        var openMainAfterDismiss = false
        setContent {
            MiuixCardExpandContainer(
                sourceBounds = null,
                onDismissed = {
                    this@MiuixOnboardingActivity.finish()
                    if (openMainAfterDismiss) {
                        openMainAfterDismiss = false
                        val intent = Intent(this@MiuixOnboardingActivity, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        }
                        this@MiuixOnboardingActivity.startActivity(intent)
                    }
                }
            ) { controller ->
                OnboardingRootScreen(
                    fromSettings = fromSettings,
                    pageCount = PAGE_COUNT,
                    onFinish = {
                        markCompleted(this@MiuixOnboardingActivity)
                        // 完成或重看新手引导后，开启主界面轻量气泡提示
                        MiuixCoachMarkHelper.resetAll(this@MiuixOnboardingActivity)
                        if (!fromSettings) {
                            openMainAfterDismiss = true
                        }
                        controller.dismiss()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnboardingRootScreen(
    fromSettings: Boolean,
    pageCount: Int,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val prefs = remember { context.getSharedPreferences(ThemeConfig.PREFS_NAME, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })

    // 第 1 页状态：色彩模式（即时预览并落盘）
    var colorMode by remember { mutableIntStateOf(ThemeConfig.getMiuixColorMode(context)) }

    // 第 2 页状态：预算与预设分类（完成引导时统一落盘）
    var presetCatEnabled by remember { mutableStateOf(CategoryManager.isPresetCategoryEnabled(context)) }
    var categoriesModified by remember { mutableStateOf(false) }
    val allDefaultExpense = remember {
        CategoryPresetDefinitions.getPresetExpenseCategories()
            .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
    }
    val allDefaultIncome = remember {
        CategoryPresetDefinitions.getPresetIncomeCategories()
            .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
    }
    val selectedExpenseCats = remember {
        mutableStateListOf<String>().apply {
            val current = CategoryManager.getExpenseCategories(context)
                .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
            if (current.isNotEmpty()) addAll(current) else addAll(allDefaultExpense)
        }
    }
    val selectedIncomeCats = remember {
        mutableStateListOf<String>().apply {
            val current = CategoryManager.getIncomeCategories(context)
                .filter { it != CategoryPresetDefinitions.CUSTOM_CATEGORY }
            if (current.isNotEmpty()) addAll(current) else addAll(allDefaultIncome)
        }
    }
    var budgetEnabled by remember { mutableStateOf(prefs.getBoolean("is_budget_enabled", false)) }
    var budgetText by remember {
        val saved = prefs.getFloat("monthly_budget", 0f)
        mutableStateOf(if (saved > 0f) saved.toInt().toString() else "")
    }

    // 第 3 页状态：AI 记账开关
    val initialAi = remember { AiConfig.load(context) }
    var aiEnabled by remember { mutableStateOf(initialAi.enabled) }

    fun persistCategories() {
        if (!categoriesModified && fromSettings) return
        val exp = selectedExpenseCats.toMutableList()
        if (exp.isEmpty()) exp.add("餐饮")
        if (!exp.contains(CategoryPresetDefinitions.CUSTOM_CATEGORY)) {
            exp.add(CategoryPresetDefinitions.CUSTOM_CATEGORY)
        }

        val inc = selectedIncomeCats.toMutableList()
        if (inc.isEmpty()) inc.add("工资")
        if (!inc.contains(CategoryPresetDefinitions.CUSTOM_CATEGORY)) {
            inc.add(CategoryPresetDefinitions.CUSTOM_CATEGORY)
        }

        val subCategories = linkedMapOf<String, List<String>>()
        if (presetCatEnabled) {
            (exp + inc).distinct().forEach { cat ->
                val presetSubs = CategoryPresetDefinitions.getPresetSubCategories(cat)
                if (presetSubs.isNotEmpty() && CategoryManager.getSubCategories(context, cat).isEmpty()) {
                    subCategories[cat] = presetSubs
                }
            }
        }
        // 一次性写入全部分类配置，只在最后统一触发一次锚点重建与云备份：
        // 原实现逐个 saveSubCategories 会触发 N 次全量锚点重建（约 32 次 × 210 个锚点）。
        CategoryManager.saveCategoriesBatchSilent(context, exp, inc, subCategories, presetCatEnabled)
        CategoryManager.triggerPostBatchSync(context)
    }

    fun persistBudget() {
        val budgetVal = budgetText.trim().toFloatOrNull() ?: 0f
        if (budgetEnabled && budgetVal > 0f) {
            prefs.edit()
                .putBoolean("is_budget_enabled", true)
                .putFloat("monthly_budget", budgetVal)
                .apply()
        } else {
            // 避免开关打开但金额为空/0 时留下脏状态
            prefs.edit()
                .putBoolean("is_budget_enabled", false)
                .apply()
        }
    }

    fun saveAllAndFinish() {
        persistCategories()
        persistBudget()
        onFinish()
    }

    BudgetMiuixTheme(miuixColorMode = colorMode) {
        val bgColor = MiuixTheme.colorScheme.background
        val cardColor = MiuixTheme.colorScheme.surfaceContainer
        val isHeroPage = pagerState.currentPage == 0 || pagerState.currentPage == pageCount - 1
        val configStepIndex = pagerState.currentPage - 1
        val configStepCount = pageCount - 2

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .then(
                    if (isHeroPage) Modifier
                    else Modifier
                        .statusBarsPadding()
                        .navigationBarsPadding()
                )
        ) {
            if (!isHeroPage) {
                // 顶部栏：步骤计数 + 跳过/关闭
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${configStepIndex + 1} / $configStepCount",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        text = if (fromSettings) "关闭" else "跳过",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                onFinish()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // 5 页内容：开始封面 + 3 个配置页 + 结束封面
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                when (page) {
                    0 -> OnboardingPageStart(
                        onNext = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            scope.launch {
                                pagerState.animateScrollToPage(1)
                            }
                        }
                    )

                    1 -> OnboardingPageWelcome(
                        cardColor = cardColor,
                        colorMode = colorMode,
                        onSelectColorMode = { mode ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            colorMode = mode
                            ThemeConfig.setMiuixColorMode(context, mode)
                            ThemeConfig.applyNightMode(context)
                        }
                    )

                    2 -> OnboardingPageBasics(
                        cardColor = cardColor,
                        budgetEnabled = budgetEnabled,
                        onBudgetChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            budgetEnabled = checked
                        },
                        budgetText = budgetText,
                        onBudgetTextChange = {
                            budgetText = it.filter { ch -> ch.isDigit() || ch == '.' }
                        },
                        presetCatEnabled = presetCatEnabled,
                        onPresetCatChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            presetCatEnabled = checked
                            categoriesModified = true
                            if (checked) {
                                selectedExpenseCats.clear()
                                selectedExpenseCats.addAll(allDefaultExpense)
                                selectedIncomeCats.clear()
                                selectedIncomeCats.addAll(allDefaultIncome)
                            }
                        },
                        allExpenseOptions = (allDefaultExpense + selectedExpenseCats).distinct(),
                        selectedExpenseCats = selectedExpenseCats,
                        onToggleExpenseCat = { cat ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            categoriesModified = true
                            if (selectedExpenseCats.contains(cat)) {
                                if (selectedExpenseCats.size > 1) selectedExpenseCats.remove(cat)
                                else MiuixToastHelper.showShort(context, "至少保留 1 个支出分类")
                            } else {
                                selectedExpenseCats.add(cat)
                            }
                        },
                        allIncomeOptions = (allDefaultIncome + selectedIncomeCats).distinct(),
                        selectedIncomeCats = selectedIncomeCats,
                        onToggleIncomeCat = { cat ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.TAB_FILTER)
                            categoriesModified = true
                            if (selectedIncomeCats.contains(cat)) {
                                if (selectedIncomeCats.size > 1) selectedIncomeCats.remove(cat)
                                else MiuixToastHelper.showShort(context, "至少保留 1 个收入分类")
                            } else {
                                selectedIncomeCats.add(cat)
                            }
                        }
                    )

                    3 -> OnboardingPageReady(
                        cardColor = cardColor,
                        aiEnabled = aiEnabled,
                        onAiEnabledChange = { checked ->
                            HapticUtils.tap(hostView, HapticUtils.Scope.SWITCH_TOGGLE)
                            aiEnabled = checked
                            val cfg = AiConfig.load(context)
                            cfg.enabled = checked
                            cfg.save(context)
                        },
                        onOpenAiSettings = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, AiSettingActivity::class.java))
                        },
                        onOpenAutoTrack = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, AssistantManagerActivity::class.java))
                        },
                        onOpenBackupImport = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, SettingsActivity::class.java))
                        },
                        onOpenWebDav = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            context.startActivity(Intent(context, WebdavSettingsActivity::class.java))
                        }
                    )

                    else -> OnboardingPageEnd(
                        fromSettings = fromSettings,
                        onFinish = {
                            HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                            saveAllAndFinish()
                        }
                    )
                }
            }

            if (!isHeroPage) {
                // 底部指示器 + 上一步 / 下一步
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(configStepCount) { idx ->
                            val active = idx == configStepIndex
                            val width by animateDpAsState(targetValue = if (active) 22.dp else 7.dp, label = "dotW")
                            val color by animateColorAsState(
                                targetValue = if (active) MiuixTheme.colorScheme.primary
                                else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.28f),
                                label = "dotC"
                            )
                            Box(
                                modifier = Modifier
                                    .height(7.dp)
                                    .width(width)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "上一步",
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "下一步",
                            onClick = {
                                HapticUtils.tap(hostView, HapticUtils.Scope.BUTTON_ACTION)
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1.5f)
                        )
                    }
                }
            }
        }
    }
}
