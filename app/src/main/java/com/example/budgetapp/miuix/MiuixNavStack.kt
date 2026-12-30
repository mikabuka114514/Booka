package com.example.budgetapp.miuix

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import com.example.budgetapp.design.BookaTheme
import com.itos.coui.navigation3.CouiBackPreset
import com.itos.coui.navigation3.PredictiveBackNavDisplay
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource as officialNavTransitionSource
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions

@Stable
internal class MiuixNavStackState<T>(initialRoute: T) {
    val backStack: SnapshotStateList<T> = mutableStateListOf(initialRoute)
    private val entryIds: SnapshotStateList<Long> = mutableStateListOf(1L)
    private var nextEntryId: Long = 2L

    val canPop: Boolean get() = backStack.size > 1
    val currentRoute: T get() = backStack.last()

    fun push(route: T) {
        backStack.add(route)
        entryIds.add(nextEntryId++)
    }

    fun pop(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        if (entryIds.isNotEmpty()) {
            entryIds.removeAt(entryIds.lastIndex)
        }
        return true
    }

    internal fun entryKeyAt(index: Int): Long = entryIds.getOrNull(index) ?: index.toLong()
}

@Composable
internal fun <T> rememberMiuixNavStackState(initialRoute: T): MiuixNavStackState<T> =
    remember { MiuixNavStackState(initialRoute) }

/**
 * OS4 hierarchical navigation host powered by official `miuix-nav` [NavDisplay].
 */
@Suppress("UNCHECKED_CAST")
@Composable
internal fun <T : NavKey> MiuixNavStackHost(
    state: MiuixNavStackState<T>,
    modifier: Modifier = Modifier,
    transition: NavTransition = NavTransitions.MiuixDefault,
    reducedMotion: Boolean = false,
    onPoppedToRoot: () -> Unit = {},
    content: @Composable (route: T) -> Unit
) {
    if (BookaTheme.isCoui) {
        CouiNavStackHost(
            state = state,
            modifier = modifier,
            reducedMotion = reducedMotion,
            onPoppedToRoot = onPoppedToRoot,
            content = content
        )
        return
    }
    NavDisplay(
        backStack = state.backStack as SnapshotStateList<NavKey>,
        modifier = modifier,
        transition = transition,
        onBack = {
            if (state.pop() && state.backStack.size == 1) {
                onPoppedToRoot()
            }
        }
    ) {
        entry<MiuixSettingsRoute.Root> { content(it as T) }
        entry<MiuixSettingsRoute.ThemeSettings> { content(it as T) }
        entry<MiuixSettingsRoute.DefaultPage> { content(it as T) }
        entry<MiuixSettingsRoute.TopBarIcons> { content(it as T) }
        entry<MiuixSettingsRoute.HapticSettings> { content(it as T) }
        entry<MiuixSettingsRoute.CategorySettings> { content(it as T) }
        entry<MiuixSettingsRoute.BudgetManagement> { content(it as T) }
        entry<MiuixSettingsRoute.AutoAsset> { content(it as T) }
        entry<MiuixSettingsRoute.QuickAssetMemory> { content(it as T) }
        entry<MiuixSettingsRoute.AssetCategorySettings> { content(it as T) }
        entry<MiuixSettingsRoute.CurrencySettings> { content(it as T) }
        entry<MiuixSettingsRoute.RecurringTransaction> { content(it as T) }
        entry<MiuixSettingsRoute.AutoRenewal> { content(it as T) }
        entry<MiuixSettingsRoute.AssetReminder> { content(it as T) }
        entry<MiuixSettingsRoute.OvertimeSettings> { content(it as T) }
        entry<MiuixSettingsRoute.AiSetting> { content(it as T) }
        entry<MiuixSettingsRoute.LocalModel> { content(it as T) }
        entry<MiuixSettingsRoute.AiModelManager> { content(it as T) }
        entry<MiuixSettingsRoute.AiCategoryRule> { content(it as T) }
        entry<MiuixSettingsRoute.AiGuide> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackLog> { content(it as T) }
        entry<MiuixSettingsRoute.ScreenshotSettings> { content(it as T) }
        entry<MiuixSettingsRoute.RecognitionSettings> { content(it as T) }
        entry<MiuixSettingsRoute.KeepAliveSettings> { content(it as T) }
        entry<MiuixSettingsRoute.NotificationDisplay> { content(it as T) }
        entry<MiuixSettingsRoute.McpSettings> { content(it as T) }
        entry<MiuixSettingsRoute.BackupRestore> { content(it as T) }
        entry<MiuixSettingsRoute.WebdavSettings> { content(it as T) }
        entry<MiuixSettingsRoute.PhotoBackup> { content(it as T) }
        entry<MiuixSettingsRoute.SecuritySettings> { content(it as T) }
        entry<MiuixSettingsRoute.About> { content(it as T) }
        entry<MiuixSettingsRoute.Onboarding> { content(it as T) }
        entry<MiuixSettingsRoute.ReleaseHighlights> { content(it as T) }
        entry<MiuixSettingsRoute.UserNotice> { content(it as T) }
        entry<MiuixSettingsRoute.PrivacyPolicy> { content(it as T) }
        entry<MiuixSettingsRoute.OpenSourceLicense> { content(it as T) }
        entry<MiuixSettingsRoute.KeywordSetting> { content(it as T) }
        entry<MiuixSettingsRoute.StatsSections> { content(it as T) }
        entry<MiuixSettingsRoute.AccuracyMetrics> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackDiagnostics> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackAllowlist> { content(it as T) }
                entry<MiuixSettingsRoute.TagManager> { content(it as T) }
        entry<MiuixSettingsRoute.RecordManagement> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrack> { content(it as T) }
        entry<MiuixSettingsRoute.AiHub> { content(it as T) }
        entry<MiuixSettingsRoute.CategoryTagGroup> { content(it as T) }
        entry<MiuixSettingsRoute.AssetTransferGroup> { content(it as T) }
        entry<MiuixSettingsRoute.ScheduleReconcileGroup> { content(it as T) }
        entry<MiuixSettingsRoute.BookkeepingPrefs> { content(it as T) }
        entry<MiuixSettingsRoute.AppearanceDisplay> { content(it as T) }
        entry<MiuixSettingsRoute.NotificationReminder> { content(it as T) }
        entry<MiuixSettingsRoute.DataBackupGroup> { content(it as T) }
        entry<MiuixSettingsRoute.BackgroundServiceGroup> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackColorOs> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackHyperOs> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackRecognition> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackFillConfirm> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackRules> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTrackPermissions> { content(it as T) }
        entry<MiuixSettingsRoute.WidgetPicker> { content(it as T) }
        entry<MiuixSettingsRoute.FeatureCenter> { content(it as T) }
        entry<MiuixSettingsRoute.AiFeatureCenter> { content(it as T) }
        entry<MiuixSettingsRoute.AssistantManager> { content(it as T) }
        entry<MiuixSettingsRoute.DuplicateCleanup> { content(it as T) }
        entry<MiuixSettingsRoute.A11yRuleManager> { content(it as T) }
        entry<MiuixSettingsRoute.EntryTemplateManager> { content(it as T) }
        entry<MiuixSettingsRoute.BatchEdit> { content(it as T) }
        entry<MiuixSettingsRoute.ReimbursementClaims> { content(it as T) }
        entry<MiuixSettingsRoute.ReimburseRefund> { content(it as T) }
        entry<MiuixSettingsRoute.PayerRoles> { content(it as T) }
        entry<MiuixSettingsRoute.TransferPresets> { content(it as T) }
        entry<MiuixSettingsRoute.FinancialReport> { content(it as T) }
        entry<MiuixSettingsRoute.AssetTrend> { content(it as T) }
        entry<MiuixSettingsRoute.Investment> { content(it as T) }
        entry<MiuixSettingsRoute.SavingPlan> { content(it as T) }
        entry<MiuixSettingsRoute.BudgetOverview> { content(it as T) }
        entry<MiuixSettingsRoute.InterestFree> { content(it as T) }
        entry<MiuixSettingsRoute.VectorLearning> { content(it as T) }
        entry<MiuixSettingsRoute.AutoTagSettings> { content(it as T) }
        entry<MiuixSettingsRoute.AiPromptEditor> { content(it as T) }
        entry<MiuixSettingsRoute.LedgerManager> { content(it as T) }
        entry<MiuixSettingsRoute.LedgerIsolation> { content(it as T) }
        entry<MiuixSettingsRoute.TagDetail> { content(it as T) }
        entry<MiuixSettingsRoute.FeaturePack> { content(it as T) }
        entry<MiuixSettingsRoute.AaLedger> { content(it as T) }
    }
}

/**
 * COUI 独立导航容器：基于 COUI-Kit 官方 [PredictiveBackNavDisplay] 与 Navigation 3 [NavEntry]，
 * 与 MIUIX `NavDisplay` / `NavTransitions.MiuixDefault` 完全解耦。
 */
@Composable
private fun <T : NavKey> CouiNavStackHost(
    state: MiuixNavStackState<T>,
    modifier: Modifier,
    reducedMotion: Boolean,
    onPoppedToRoot: () -> Unit,
    content: @Composable (route: T) -> Unit
) {
    val saveableStateHolder = rememberSaveableStateHolder()
    val knownKeys = remember { mutableSetOf<String>() }
    val activeKeys = state.backStack.indices.map { index -> "coui_${state.entryKeyAt(index)}" }
    val activeKeySet = activeKeys.toSet()
    LaunchedEffect(activeKeys) {
        val removed = knownKeys.filter { it !in activeKeySet }
        removed.forEach { saveableStateHolder.removeState(it) }
        knownKeys.removeAll(removed.toSet())
        knownKeys.addAll(activeKeySet)
    }
    val entries = state.backStack.mapIndexed { index, route ->
        val contentKey = activeKeys[index]
        NavEntry(
            key = route,
            contentKey = contentKey
        ) { entryRoute ->
            saveableStateHolder.SaveableStateProvider(contentKey) {
                content(entryRoute)
            }
        }
    }
    PredictiveBackNavDisplay(
        modifier = modifier,
        entries = entries,
        preset = CouiBackPreset.CHATGPT,
        backHandlerEnabled = state.canPop,
        usePredictiveTransition = { _, _ -> !reducedMotion },
        backgroundColor = CouiTheme.colorScheme.background,
        contentColor = CouiTheme.colorScheme.onSurface,
        onBack = {
            if (state.pop() && state.backStack.size == 1) {
                onPoppedToRoot()
            }
        }
    )
}

sealed interface MiuixSettingsRoute : NavKey {
    data object Root : MiuixSettingsRoute
    data object ThemeSettings : MiuixSettingsRoute
    data object DefaultPage : MiuixSettingsRoute
    data object TopBarIcons : MiuixSettingsRoute
    data object HapticSettings : MiuixSettingsRoute
    data object CategorySettings : MiuixSettingsRoute
    data object BudgetManagement : MiuixSettingsRoute
    data object AutoAsset : MiuixSettingsRoute
    data object QuickAssetMemory : MiuixSettingsRoute
    data object AssetCategorySettings : MiuixSettingsRoute
    data object CurrencySettings : MiuixSettingsRoute
    data object RecurringTransaction : MiuixSettingsRoute
    data object AutoRenewal : MiuixSettingsRoute
    data object AssetReminder : MiuixSettingsRoute
    data object OvertimeSettings : MiuixSettingsRoute
    data object AiSetting : MiuixSettingsRoute
    data object LocalModel : MiuixSettingsRoute
    data class AiModelManager(val modelType: String = "") : MiuixSettingsRoute
    data object AiCategoryRule : MiuixSettingsRoute
    data object AiGuide : MiuixSettingsRoute
    data object AutoTrackLog : MiuixSettingsRoute
    data object ScreenshotSettings : MiuixSettingsRoute
    data object RecognitionSettings : MiuixSettingsRoute
    data object KeepAliveSettings : MiuixSettingsRoute
    data object NotificationDisplay : MiuixSettingsRoute
    data object McpSettings : MiuixSettingsRoute
    data object BackupRestore : MiuixSettingsRoute
    data object WebdavSettings : MiuixSettingsRoute
    data object PhotoBackup : MiuixSettingsRoute
    data object SecuritySettings : MiuixSettingsRoute
    data object About : MiuixSettingsRoute
    data object Onboarding : MiuixSettingsRoute
    data object ReleaseHighlights : MiuixSettingsRoute
    data object UserNotice : MiuixSettingsRoute
    data object PrivacyPolicy : MiuixSettingsRoute
    data object OpenSourceLicense : MiuixSettingsRoute
    data object KeywordSetting : MiuixSettingsRoute
    data object StatsSections : MiuixSettingsRoute
    data object AccuracyMetrics : MiuixSettingsRoute
    data object AutoTrackDiagnostics : MiuixSettingsRoute
    data object AutoTrackAllowlist : MiuixSettingsRoute
        data object TagManager : MiuixSettingsRoute
    data object RecordManagement : MiuixSettingsRoute
    data object AutoTrack : MiuixSettingsRoute
    data object AiHub : MiuixSettingsRoute
    data object CategoryTagGroup : MiuixSettingsRoute
    data object AssetTransferGroup : MiuixSettingsRoute
    data object ScheduleReconcileGroup : MiuixSettingsRoute
    data object BookkeepingPrefs : MiuixSettingsRoute
    data object AppearanceDisplay : MiuixSettingsRoute
    data object NotificationReminder : MiuixSettingsRoute
    data object DataBackupGroup : MiuixSettingsRoute
    data object BackgroundServiceGroup : MiuixSettingsRoute
    data object AutoTrackColorOs : MiuixSettingsRoute
    data object AutoTrackHyperOs : MiuixSettingsRoute
    data object AutoTrackRecognition : MiuixSettingsRoute
    data object AutoTrackFillConfirm : MiuixSettingsRoute
    data object AutoTrackRules : MiuixSettingsRoute
    data object AutoTrackPermissions : MiuixSettingsRoute
    data object WidgetPicker : MiuixSettingsRoute
    data object FeatureCenter : MiuixSettingsRoute
    data object AiFeatureCenter : MiuixSettingsRoute
    data object AssistantManager : MiuixSettingsRoute
    data object DuplicateCleanup : MiuixSettingsRoute
    data object A11yRuleManager : MiuixSettingsRoute
    data object EntryTemplateManager : MiuixSettingsRoute
    data object BatchEdit : MiuixSettingsRoute
    data object ReimbursementClaims : MiuixSettingsRoute
    data object ReimburseRefund : MiuixSettingsRoute
    data object PayerRoles : MiuixSettingsRoute
    data object TransferPresets : MiuixSettingsRoute
    data object FinancialReport : MiuixSettingsRoute
    data object AssetTrend : MiuixSettingsRoute
    data object Investment : MiuixSettingsRoute
    data object SavingPlan : MiuixSettingsRoute
    data object BudgetOverview : MiuixSettingsRoute
    data object InterestFree : MiuixSettingsRoute
    data object VectorLearning : MiuixSettingsRoute
    data object AutoTagSettings : MiuixSettingsRoute
    data object AiPromptEditor : MiuixSettingsRoute
    data object LedgerManager : MiuixSettingsRoute
    data object LedgerIsolation : MiuixSettingsRoute
    data class TagDetail(val tag: String) : MiuixSettingsRoute
    data class FeaturePack(val packId: String?, val autoStart: Boolean) : MiuixSettingsRoute
    data class AaLedger(val ledgerId: Long) : MiuixSettingsRoute
}

internal val LocalMiuixSettingsNavigator = compositionLocalOf<((MiuixSettingsRoute) -> Unit)?> { null }


/**
 * 官方 [top.yukonga.miuix.kmp.nav.transition.navTransitionSource] 的安全包装。
 *
 * 官方实现在节点 attach 时执行 `checkNotNull(LocalNavExpansionState)` 与 `checkNotNull(LocalNavTransitionScope.entryKey)`，
 * 一旦 Composable 被独立 Activity（如 AI 记账页齿轮 -> AiSettingActivity）直接 `attach` 而没有外层 `NavDisplay`，
 * 首帧就会抛 `IllegalStateException: Route-bound navigation sources require a NavDisplay` 直接闪退。
 *
 * 同包同名函数配合移除各文件中的官方显式 import 生效：仅在设置流程 `NavDisplay` 页内作用域内
 * （`LocalMiuixSettingsNavigator` 非空，且 `LocalNavTransitionScope.entryKey` 非空）绑定无缝展开来源；
 * `LocalMiuixSettingsNavigator` 在 `NavDisplay` 外层提供，不能单独代表已进入 entry 内容，
 * 因此还必须校验官方在 entry 内容里提供的 `LocalNavTransitionScope.entryKey`。
 * 独立 Activity、弹窗等非 entry 上下文中自动退化为无修饰，对应页面内部跳转走 `navigator == null` 时的 `startActivity` 分支。
 */
@Composable
fun Modifier.navTransitionSource(
    route: NavKey,
    cornerRadius: androidx.compose.ui.unit.Dp = 16.dp,
    containerColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    corners: top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners = top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners(cornerRadius),
    shape: androidx.compose.ui.graphics.Shape? = null,
    sourceKey: String? = null,
): Modifier {
    if (BookaTheme.isCoui) return this
    if (LocalMiuixSettingsNavigator.current == null) return this
    // 官方实现在节点 attach 时要求 LocalNavExpansionState 与 LocalNavTransitionScope.entryKey 都存在；
    // 只有 NavDisplay 的 entry 内容作用域才满足 entryKey != null，非该作用域直接退化为无修饰。
    if (LocalNavTransitionScope.current.entryKey == null) return this
    return this.officialNavTransitionSource(
        route = route,
        cornerRadius = cornerRadius,
        containerColor = containerColor,
        corners = corners,
        shape = shape,
        sourceKey = sourceKey,
    )
}