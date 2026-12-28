package com.example.budgetapp.util

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Unified HyperOS-tuned haptic feedback manager with granular per-control switches.
 * Respects the global "振动" toggle ("app_prefs", "haptic_enabled") as well as per-scope flags.
 */
object HapticUtils {
    private const val TAG = "HapticUtils"
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_HAPTIC_ENABLED = "haptic_enabled"

    internal enum class RomType {
        HYPER_OS,
        COLOR_OS,
        OTHER
    }

    internal enum class OemEffect {
        TICK,
        TAP,
        TOGGLE_ON,
        TOGGLE_OFF,
        CONFIRM,
        REJECT,
        LONG_PRESS,
        SCROLL_EDGE
    }

    enum class Scope(
        val prefKey: String,
        val title: String,
        val summary: String
    ) {
        NAV_BAR("haptic_scope_nav_bar", "底部导航栏", "切换记账/预算/资产/明细/统计模块"),
        CALENDAR("haptic_scope_calendar", "日历与日期切换", "点击日历日期、跳转日期、切换上/下月或周期"),
        PICKER("haptic_scope_picker", "时间与滚轮选择器", "滚动年月日/时分滚轮与确认选择"),
        TAB_FILTER("haptic_scope_tab_filter", "分段标签与筛选", "切换年/月/周、收支类型及分类筛选"),
        BUTTON_ACTION("haptic_scope_button_action", "按钮与保存操作", "点击记一笔、保存账单、确认与错误提示"),
        KEYBOARD("haptic_scope_keyboard", "计算器与数字键盘", "快捷记账计算器数字、小数点、运算符与退格按键"),
        SWITCH_TOGGLE("haptic_scope_switch_toggle", "开关切换", "切换各项设置开关"),
        LONG_PRESS("haptic_scope_long_press", "长按快捷操作", "长按唤起 AI、语音记账或快捷菜单"),
        LIST_ITEM("haptic_scope_list_item", "列表与设置项轻触", "点击设置入口、列表卡片与选项"),
        SCROLL_EDGE("haptic_scope_scroll_edge", "页面滚动边界", "页面或列表滚动到顶部、底部边界时轻震一下")
    }

    internal class ScrollEdgeGate(private val thresholdPx: Float) {
        private var activeDirection = 0

        /** 越过触发阈值时返回 true；回弹未归零前保持静默，同一次越界只触发一次。 */
        fun onOffsetChanged(offset: Float): Boolean {
            val absOffset = kotlin.math.abs(offset)
            if (absOffset <= 0.5f) {
                activeDirection = 0
                return false
            }
            if (absOffset < thresholdPx) return false
            if (activeDirection != 0) return false
            activeDirection = if (offset > 0f) 1 else -1
            return true
        }
    }

    internal const val PRIORITY_TICK = 1
    internal const val PRIORITY_TAP = 2
    internal const val PRIORITY_STRONG = 3
    internal const val PULSE_THROTTLE_MS = 40L

    private val pulseLock = Any()
    private var lastPulseAtMs: Long = 0L
    private var lastPulsePriority: Int = 0

    internal fun shouldEmitPulse(
        nowMs: Long,
        lastPulseMs: Long,
        priority: Int,
        lastPriority: Int,
        minIntervalMs: Long = PULSE_THROTTLE_MS
    ): Boolean {
        if (lastPulseMs == 0L) return true
        val elapsed = nowMs - lastPulseMs
        if (elapsed < 0L || elapsed >= minIntervalMs) return true
        return priority > lastPriority
    }

    private fun tryAcquirePulse(priority: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        synchronized(pulseLock) {
            if (!shouldEmitPulse(now, lastPulseAtMs, priority, lastPulsePriority)) {
                return false
            }
            lastPulseAtMs = now
            lastPulsePriority = priority
            return true
        }
    }

    @Volatile
    private var cachedEnabled: Boolean? = null
    private val cachedScopes = ConcurrentHashMap<Scope, Boolean>()

    @Volatile
    private var cachedVibrator: Vibrator? = null

    @Volatile
    private var lastVibrateElapsedMs: Long = 0L

    @Volatile
    private var cachedRomType: RomType? = null

    @Volatile
    private var hyperOsAdapterResolved = false

    @Volatile
    private var hyperOsConstants: Map<OemEffect, Int> = emptyMap()

    @Volatile
    private var colorOsAdapterResolved = false

    @Volatile
    private var colorOsVibrator: Any? = null

    @Volatile
    private var colorOsVibrateMethod: Method? = null

    @Volatile
    private var colorOsBuilderCtor: java.lang.reflect.Constructor<*>? = null

    @Volatile
    private var colorOsSetEffectTypeMethod: Method? = null

    @Volatile
    private var colorOsBuildMethod: Method? = null

    @Volatile
    private var colorOsEffects: Map<OemEffect, Int> = emptyMap()

    internal fun detectRomType(
        miOsVersion: String?,
        miuiVersion: String?,
        oplusRomVersion: String?,
        oppoRomVersion: String?
    ): RomType {
        return when {
            !miOsVersion.isNullOrBlank() || !miuiVersion.isNullOrBlank() -> RomType.HYPER_OS
            !oplusRomVersion.isNullOrBlank() || !oppoRomVersion.isNullOrBlank() -> RomType.COLOR_OS
            else -> RomType.OTHER
        }
    }

    private fun readSystemProperty(key: String): String? {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val getter = clazz.getMethod("get", String::class.java, String::class.java)
            (getter.invoke(null, key, "") as? String)?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    @JvmStatic
    internal fun currentRomType(): RomType {
        cachedRomType?.let { return it }
        val detected = detectRomType(
            miOsVersion = readSystemProperty("ro.mi.os.version.name"),
            miuiVersion = readSystemProperty("ro.miui.ui.version.name"),
            oplusRomVersion = readSystemProperty("ro.build.version.oplusrom"),
            oppoRomVersion = readSystemProperty("ro.build.version.opporom")
        )
        cachedRomType = detected
        Log.i(TAG, "Detected ROM type: $detected")
        return detected
    }

    private fun resolveIntField(clazz: Class<*>, vararg names: String): Int? {
        for (name in names) {
            try {
                val field = clazz.getField(name)
                return field.getInt(null)
            } catch (_: Throwable) {
                // Try next candidate field name
            }
        }
        return null
    }

    private fun ensureHyperOsAdapter(): Map<OemEffect, Int> {
        if (hyperOsAdapterResolved) return hyperOsConstants
        synchronized(this) {
            if (hyperOsAdapterResolved) return hyperOsConstants
            val resolved = HashMap<OemEffect, Int>()
            try {
                val constClass = Class.forName("miui.view.MiuiHapticFeedbackConstants")
                fun putIfPresent(effect: OemEffect, vararg fieldNames: String) {
                    resolveIntField(constClass, *fieldNames)?.let { resolved[effect] = it }
                }
                putIfPresent(
                    OemEffect.TICK,
                    "FLAG_MIUI_HAPTIC_MESH_LIGHT",
                    "FLAG_MIUI_HAPTIC_PICK_UP",
                    "FLAG_MIUI_HAPTIC_FLICK_LIGHT"
                )
                putIfPresent(
                    OemEffect.TAP,
                    "FLAG_MIUI_HAPTIC_TAP_NORMAL",
                    "FLAG_MIUI_HAPTIC_TAP_LIGHT"
                )
                putIfPresent(
                    OemEffect.TOGGLE_ON,
                    "FLAG_MIUI_HAPTIC_SWITCH",
                    "FLAG_MIUI_HAPTIC_TAP_NORMAL"
                )
                putIfPresent(
                    OemEffect.TOGGLE_OFF,
                    "FLAG_MIUI_HAPTIC_SWITCH",
                    "FLAG_MIUI_HAPTIC_TAP_LIGHT"
                )
                putIfPresent(
                    OemEffect.LONG_PRESS,
                    "FLAG_MIUI_HAPTIC_LONG_PRESS",
                    "FLAG_MIUI_HAPTIC_POPUP_NORMAL"
                )
                putIfPresent(
                    OemEffect.SCROLL_EDGE,
                    "FLAG_MIUI_HAPTIC_MESH_LIGHT",
                    "FLAG_MIUI_HAPTIC_FLICK_LIGHT",
                    "FLAG_MIUI_HAPTIC_TAP_LIGHT"
                )
            } catch (t: Throwable) {
                Log.i(TAG, "HyperOS haptic constants unavailable, fallback to native: ${t.javaClass.simpleName}")
            }
            hyperOsConstants = resolved
            hyperOsAdapterResolved = true
            Log.i(TAG, "HyperOS adapter ready, mapped effects=${resolved.keys}")
            return resolved
        }
    }

    private fun ensureColorOsAdapter(context: Context): Boolean {
        if (colorOsAdapterResolved) return colorOsVibrator != null && colorOsEffects.isNotEmpty()
        synchronized(this) {
            if (colorOsAdapterResolved) return colorOsVibrator != null && colorOsEffects.isNotEmpty()
            try {
                val appCtx = context.applicationContext
                val service = appCtx.getSystemService("linearmotor")
                val vibratorClass = Class.forName("com.oplus.os.LinearmotorVibrator")
                val effectClass = Class.forName("com.oplus.os.WaveformEffect")
                val builderClass = Class.forName("com.oplus.os.WaveformEffect\$Builder")
                if (service != null && vibratorClass.isInstance(service)) {
                    val resolved = HashMap<OemEffect, Int>()
                    fun putIfPresent(effect: OemEffect, vararg fieldNames: String) {
                        resolveIntField(effectClass, *fieldNames)?.let { resolved[effect] = it }
                    }
                    putIfPresent(
                        OemEffect.TICK,
                        "EFFECT_WEAKEST_SHORT_VIBRATE_ONCE",
                        "EFFECT_MODERATE_SHORT_VIBRATE_ONCE"
                    )
                    putIfPresent(
                        OemEffect.TAP,
                        "EFFECT_MODERATE_SHORT_VIBRATE_ONCE",
                        "EFFECT_HEAVY_SHORT_VIBRATE_ONCE"
                    )
                    putIfPresent(
                        OemEffect.TOGGLE_ON,
                        "EFFECT_HEAVY_SHORT_VIBRATE_ONCE",
                        "EFFECT_MODERATE_SHORT_VIBRATE_ONCE"
                    )
                    putIfPresent(
                        OemEffect.TOGGLE_OFF,
                        "EFFECT_MODERATE_SHORT_VIBRATE_ONCE",
                        "EFFECT_WEAKEST_SHORT_VIBRATE_ONCE"
                    )
                    putIfPresent(
                        OemEffect.CONFIRM,
                        "EFFECT_WEAK_SHORT_VIBRATE_TWICE",
                        "EFFECT_HEAVY_SHORT_VIBRATE_ONCE"
                    )
                    putIfPresent(
                        OemEffect.LONG_PRESS,
                        "EFFECT_HEAVY_SHORT_VIBRATE_ONCE",
                        "EFFECT_MODERATE_SHORT_VIBRATE_ONCE"
                    )
                    putIfPresent(
                        OemEffect.SCROLL_EDGE,
                        "EFFECT_WEAKEST_SHORT_VIBRATE_ONCE",
                        "EFFECT_MODERATE_SHORT_VIBRATE_ONCE"
                    )
                    if (resolved.isNotEmpty()) {
                        colorOsBuilderCtor = builderClass.getConstructor()
                        colorOsSetEffectTypeMethod = builderClass.getMethod("setEffectType", Int::class.javaPrimitiveType)
                        colorOsBuildMethod = builderClass.getMethod("build")
                        colorOsVibrateMethod = vibratorClass.getMethod("vibrate", effectClass)
                        colorOsEffects = resolved
                        colorOsVibrator = service
                    }
                }
            } catch (t: Throwable) {
                Log.i(TAG, "ColorOS linear motor unavailable, fallback to native: ${t.javaClass.simpleName}")
                colorOsVibrator = null
                colorOsEffects = emptyMap()
            }
            colorOsAdapterResolved = true
            Log.i(TAG, "ColorOS adapter ready, active=${colorOsVibrator != null}, mapped effects=${colorOsEffects.keys}")
            return colorOsVibrator != null && colorOsEffects.isNotEmpty()
        }
    }

    private fun tryAcquirePlayWindow(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastVibrateElapsedMs < 25L) return false
        lastVibrateElapsedMs = now
        return true
    }

    private fun tryPlayOemEffect(view: View, effect: OemEffect): Boolean {
        return when (currentRomType()) {
            RomType.HYPER_OS -> {
                val flag = ensureHyperOsAdapter()[effect] ?: return false
                if (!tryAcquirePlayWindow()) return true
                try {
                    view.performHapticFeedback(flag)
                } catch (_: Throwable) {
                    false
                }
            }
            RomType.COLOR_OS -> {
                if (!ensureColorOsAdapter(view.context)) return false
                val effectType = colorOsEffects[effect] ?: return false
                val vib = colorOsVibrator ?: return false
                val ctor = colorOsBuilderCtor ?: return false
                val setType = colorOsSetEffectTypeMethod ?: return false
                val build = colorOsBuildMethod ?: return false
                val vibrate = colorOsVibrateMethod ?: return false
                if (!tryAcquirePlayWindow()) return true
                try {
                    val builder = ctor.newInstance()
                    setType.invoke(builder, effectType)
                    val waveform = build.invoke(builder) ?: return false
                    vibrate.invoke(vib, waveform)
                    true
                } catch (t: Throwable) {
                    Log.i(TAG, "ColorOS vibrate failed, disabling adapter: ${t.javaClass.simpleName}")
                    colorOsVibrator = null
                    false
                }
            }
            RomType.OTHER -> false
        }
    }

    /** Returns the active backend label for diagnostics (e.g. adb logcat or settings debug). */
    @JvmStatic
    fun getActiveBackendName(context: Context): String {
        return when (currentRomType()) {
            RomType.HYPER_OS -> if (ensureHyperOsAdapter().isNotEmpty()) "HYPER_OS" else "ANDROID_NATIVE"
            RomType.COLOR_OS -> if (ensureColorOsAdapter(context)) "COLOR_OS" else "ANDROID_NATIVE"
            RomType.OTHER -> "ANDROID_NATIVE"
        }
    }

    @JvmStatic
    fun isEnabled(context: Context?): Boolean {
        if (context == null) return false
        val cached = cachedEnabled
        if (cached != null) return cached
        val value = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HAPTIC_ENABLED, true)
        cachedEnabled = value
        return value
    }

    @JvmStatic
    fun setEnabled(context: Context, enabled: Boolean) {
        cachedEnabled = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HAPTIC_ENABLED, enabled)
            .apply()
    }

    @JvmStatic
    fun isScopeFlagEnabled(context: Context?, scope: Scope): Boolean {
        if (context == null) return false
        cachedScopes[scope]?.let { return it }
        val value = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(scope.prefKey, true)
        cachedScopes[scope] = value
        return value
    }

    @JvmStatic
    fun isScopeEnabled(context: Context?, scope: Scope): Boolean {
        return isEnabled(context) && isScopeFlagEnabled(context, scope)
    }

    @JvmStatic
    fun setScopeEnabled(context: Context, scope: Scope, enabled: Boolean) {
        cachedScopes[scope] = enabled
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(scope.prefKey, enabled)
            .apply()
    }

    @JvmStatic
    fun getEnabledScopeCount(context: Context?): Int {
        if (context == null) return 0
        return Scope.values().count { isScopeFlagEnabled(context, it) }
    }

    private fun getVibrator(context: Context): Vibrator? {
        cachedVibrator?.let { return it }
        val appCtx = context.applicationContext
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib != null && vib.hasVibrator()) {
            cachedVibrator = vib
            return vib
        }
        return null
    }

    private fun playEffect(view: View, effect: VibrationEffect, fallbackConstant: Int) {
        if (!tryAcquirePlayWindow()) return
        try {
            val vib = getVibrator(view.context)
            if (vib != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val attrs = VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_TOUCH)
                        .build()
                    vib.vibrate(effect, attrs)
                } else {
                    vib.vibrate(effect)
                }
                return
            }
        } catch (_: Throwable) {
            // Fall through to View haptic feedback
        }
        view.performHapticFeedback(fallbackConstant)
    }

    private fun supportsPrimitiveClick(vib: Vibrator?): Boolean {
        if (vib == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
        } catch (_: Throwable) {
            false
        }
    }

    private fun supportsPrimitiveTick(vib: Vibrator?): Boolean {
        if (vib == null || Build.VERSION_CODES.R > Build.VERSION.SDK_INT) return false
        return try {
            vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
        } catch (_: Throwable) {
            false
        }
    }

    /** Crisp micro-click for wheel pickers, calendar cells, date/month stepping, and filter chips. */
    @JvmStatic
    fun tick(view: View?) {
        tick(view, Scope.PICKER)
    }

    @JvmStatic
    fun tick(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        if (!tryAcquirePulse(PRIORITY_TICK)) return
        if (tryPlayOemEffect(view, OemEffect.TICK)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.72f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(14L, 210)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CLOCK_TICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    /** Strong, crisp mechanical click for bottom nav tabs, segmented tabs, and primary/action buttons. */
    @JvmStatic
    fun tap(view: View?) {
        tap(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun tap(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        if (!tryAcquirePulse(PRIORITY_TAP)) return
        if (tryPlayOemEffect(view, OemEffect.TAP)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(18L, 240)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CONTEXT_CLICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** Switch toggle feedback (crisp mechanical snap on/off). */
    @JvmStatic
    fun toggle(view: View?, checked: Boolean) {
        toggle(view, checked, Scope.SWITCH_TOGGLE)
    }

    @JvmStatic
    fun toggle(view: View?, checked: Boolean, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        if (!tryAcquirePulse(PRIORITY_TAP)) return
        if (tryPlayOemEffect(view, if (checked) OemEffect.TOGGLE_ON else OemEffect.TOGGLE_OFF)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, if (checked) 0.95f else 0.80f)
                if (checked && supportsPrimitiveTick(vib)) {
                    comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.70f, 26)
                }
                comp.compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(
                    if (checked) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(if (checked) 20L else 14L, if (checked) 245 else 210)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CONTEXT_CLICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** Crisp double-click confirmation pulse for saving records, confirming dialogs, and adding items. */
    @JvmStatic
    fun confirm(view: View?) {
        confirm(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun confirm(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        if (!tryAcquirePulse(PRIORITY_STRONG)) return
        if (tryPlayOemEffect(view, OemEffect.CONFIRM)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 36)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createWaveform(longArrayOf(0L, 16L, 36L, 22L), intArrayOf(0, 220, 0, 255), -1)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CONTEXT_CLICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        }
    }

    /** Crisp triple-tap rejection feedback for validation errors. */
    @JvmStatic
    fun reject(view: View?) {
        reject(view, Scope.BUTTON_ACTION)
    }

    @JvmStatic
    fun reject(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        if (!tryAcquirePulse(PRIORITY_STRONG)) return
        if (tryPlayOemEffect(view, OemEffect.REJECT)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.90f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 32)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f, 32)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 16L, 32L, 18L, 32L, 16L),
                    intArrayOf(0, 230, 0, 255, 0, 220),
                    -1
                )
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.LONG_PRESS)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    /** Firm, sharp heavy click for long-press actions (AI chat shortcut, voice record, debt/lent detail). */
    @JvmStatic
    fun longPress(view: View?) {
        longPress(view, Scope.LONG_PRESS)
    }

    @JvmStatic
    fun longPress(view: View?, scope: Scope) {
        if (view == null || !isScopeEnabled(view.context, scope)) return
        if (!tryAcquirePulse(PRIORITY_STRONG)) return
        if (tryPlayOemEffect(view, OemEffect.LONG_PRESS)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(24L, 255)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.LONG_PRESS)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    /** Light tick when a scrollable page reaches its top or bottom boundary. */
    @JvmStatic
    fun scrollEdge(view: View?) {
        if (view == null || !isScopeEnabled(view.context, Scope.SCROLL_EDGE)) return
        if (!tryAcquirePulse(PRIORITY_TICK)) return
        if (tryPlayOemEffect(view, OemEffect.SCROLL_EDGE)) return
        val vib = getVibrator(view.context)
        val effect = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveTick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.70f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && supportsPrimitiveClick(vib) -> {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f)
                    .compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                VibrationEffect.createOneShot(12L, 170)
            }
            else -> null
        }
        if (effect != null) {
            playEffect(view, effect, HapticFeedbackConstants.CLOCK_TICK)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    /** Preview pulse used in settings when turning on a specific scope. */
    @JvmStatic
    fun preview(view: View?, scope: Scope) {
        if (view == null || !isEnabled(view.context)) return
        when (scope) {
            Scope.PICKER, Scope.LIST_ITEM -> tick(view, scope)
            Scope.SWITCH_TOGGLE -> toggle(view, true, scope)
            Scope.LONG_PRESS -> longPress(view, scope)
            Scope.SCROLL_EDGE -> scrollEdge(view)
            else -> tap(view, scope)
        }
    }
}
