package com.example.budgetapp.util

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate

object ThemeConfig {
    const val PREFS_NAME = "app_prefs"
    const val KEY_THEME_MODE = "theme_mode"
    /** 界面设计系统：0 = Miuix（HyperOS / OS4），1 = COUI（ColorOS 独立主题）。 */
    const val KEY_UI_ENGINE = "ui_theme_engine"
    const val UI_ENGINE_MIUIX = 0
    const val UI_ENGINE_COUI = 1

    /** COUI 独立外观配置键（与 Miuix 种子色/调色板/玻璃设置完全隔离）。 */
    const val KEY_COUI_ACCENT_PRESET = "coui_accent_preset"
    const val KEY_COUI_CONTOUR_GLOW = "coui_contour_glow"
    const val COUI_ACCENT_PRESET_DEFAULT = 0

    @JvmStatic
    val COUI_ACCENT_PRESET_LABELS = arrayOf(
        "官方默认",
        "翠绿",
        "蔚蓝",
        "珊瑚红",
        "琥珀橙",
        "暮紫"
    )

    @JvmStatic
    val COUI_ACCENT_PRESET_COLORS = intArrayOf(
        0, // 0 = 保留 CouiPresets 官方强调色
        0xFF1F9D55.toInt(),
        0xFF0A7AFF.toInt(),
        0xFFE84026.toInt(),
        0xFFEA8A00.toInt(),
        0xFF7B5BF2.toInt()
    )

    enum class AppDesignSystem(val engineId: Int) {
        MIUIX(UI_ENGINE_MIUIX),
        COUI(UI_ENGINE_COUI)
    }

    enum class AppAppearanceMode(val modeId: Int) {
        SYSTEM(MIUIX_DARK_SYSTEM),
        LIGHT(MIUIX_DARK_LIGHT),
        DARK(MIUIX_DARK_DARK);

        companion object {
            @JvmStatic
            fun fromModeId(modeId: Int): AppAppearanceMode = when (modeId) {
                MIUIX_DARK_LIGHT -> LIGHT
                MIUIX_DARK_DARK -> DARK
                else -> SYSTEM
            }
        }
    }

    @JvmStatic
    val UI_ENGINE_LABELS = arrayOf("Miuix", "COUI")
    const val KEY_MIUIX_COLOR_MODE = "miuix_color_mode"
    const val KEY_MIUIX_TOPBAR_STYLE = "miuix_topbar_style"

    const val THEME_MODE_MIUIX = 4

    const val KEY_MIUIX_COLOR_SOURCE = "miuix_color_source"
    const val KEY_MIUIX_SEED_COLOR = "miuix_seed_color"
    const val KEY_MIUIX_PALETTE_STYLE = "miuix_palette_style"
    const val KEY_MIUIX_MONET_USE_PALETTE_STYLE = "miuix_monet_use_palette_style"
    const val KEY_MIUIX_TILT_LIGHT_ENABLED = "miuix_tilt_light_enabled"
    const val KEY_MIUIX_BLUR_ENABLED = "miuix_blur_enabled"
    const val KEY_MIUIX_SMOOTH_CORNERS = "miuix_smooth_corners"

    const val MIUIX_COLOR_SOURCE_DEFAULT = 0
    const val MIUIX_COLOR_SOURCE_MONET = 1
    const val MIUIX_COLOR_SOURCE_SEED = 2

    const val DEFAULT_MIUIX_SEED_COLOR = 0xFF3482FF.toInt()

    @JvmStatic
    val MIUIX_COLOR_SOURCE_LABELS = arrayOf(
        "官方默认",
        "系统 Monet",
        "自定义种子色"
    )

    @JvmStatic
    val MIUIX_PALETTE_STYLE_LABELS = arrayOf(
        "CMF (OS4)",
        "TonalSpot",
        "Vibrant",
        "Expressive",
        "Neutral",
        "Fidelity",
        "Monochrome",
        "Content",
        "Rainbow",
        "FruitSalad"
    )

    @JvmStatic
    val MIUIX_PRESET_SEED_COLORS = intArrayOf(
        0xFF3482FF.toInt(), // HyperOS Blue
        0xFF24B47E.toInt(), // Emerald
        0xFF7C4DFF.toInt(), // Iris Purple
        0xFFFF6B60.toInt(), // Coral Red
        0xFFFB8C00.toInt(), // Amber
        0xFF00ACC1.toInt()  // Cyan
    )

    const val MIUIX_TOPBAR_NONE = 0
    const val MIUIX_TOPBAR_GRADIENT_BLUR = 1

    @JvmStatic
    val MIUIX_TOPBAR_STYLE_LABELS = arrayOf(
        "无效果",
        "渐变模糊"
    )

    const val MIUIX_COLOR_SYSTEM = 0
    const val MIUIX_COLOR_LIGHT = 1
    const val MIUIX_COLOR_DARK = 2
    const val MIUIX_COLOR_MONET_SYSTEM = 3
    const val MIUIX_COLOR_MONET_LIGHT = 4
    const val MIUIX_COLOR_MONET_DARK = 5

    @JvmStatic
    val MIUIX_COLOR_MODE_LABELS = arrayOf(
        "跟随系统",
        "浅色模式",
        "深色模式",
        "Monet 动态取色（跟随系统）",
        "Monet 动态取色（浅色）",
        "Monet 动态取色（深色）"
    )

    @JvmStatic
    fun getSafeInt(prefs: SharedPreferences, key: String, defValue: Int): Int {
        return try {
            prefs.getInt(key, defValue)
        } catch (_: ClassCastException) {
            try {
                val parsed = prefs.getString(key, defValue.toString())?.toInt() ?: defValue
                prefs.edit().putInt(key, parsed).apply()
                parsed
            } catch (_: Exception) {
                defValue
            }
        }
    }

    @JvmStatic
    fun ensureMiuixMode(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureMiuixMode(prefs)
    }

    internal fun ensureMiuixMode(prefs: SharedPreferences) {
        val stored = getSafeInt(prefs, KEY_THEME_MODE, THEME_MODE_MIUIX)
        if (stored != THEME_MODE_MIUIX) {
            val editor = prefs.edit().putInt(KEY_THEME_MODE, THEME_MODE_MIUIX)
            if (!prefs.contains(KEY_MIUIX_COLOR_MODE)) {
                val mappedColorMode = when (stored) {
                    AppCompatDelegate.MODE_NIGHT_NO -> MIUIX_COLOR_LIGHT
                    AppCompatDelegate.MODE_NIGHT_YES -> MIUIX_COLOR_DARK
                    else -> MIUIX_COLOR_SYSTEM
                }
                editor.putInt(KEY_MIUIX_COLOR_MODE, mappedColorMode)
            }
            editor.apply()
        }
    }

    @JvmStatic
    fun getThemeMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return resolveThemeMode(prefs)
    }

    internal fun resolveThemeMode(prefs: SharedPreferences): Int {
        ensureMiuixMode(prefs)
        return THEME_MODE_MIUIX
    }

    @JvmStatic
    fun setThemeMode(context: Context, mode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_THEME_MODE, THEME_MODE_MIUIX).apply()
    }

    @JvmStatic
    fun isMiuixMode(context: Context): Boolean {
        ensureMiuixMode(context)
        return true
    }

    @JvmStatic
    fun getMiuixColorMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
    }

    @JvmStatic
    fun setMiuixColorMode(context: Context, colorMode: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_MIUIX_COLOR_MODE, colorMode).apply()
    }

    const val MIUIX_DARK_SYSTEM = 0
    const val MIUIX_DARK_LIGHT = 1
    const val MIUIX_DARK_DARK = 2

    @JvmStatic
    val MIUIX_DARK_MODE_LABELS = arrayOf(
        "跟随系统",
        "浅色模式",
        "深色模式"
    )

    /** 深浅色档位：与 Monet 取色开关正交，两者组合后写回 [KEY_MIUIX_COLOR_MODE] */
    @JvmStatic
    fun getMiuixDarkMode(context: Context): Int = when (getMiuixColorMode(context)) {
        MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> MIUIX_DARK_LIGHT
        MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> MIUIX_DARK_DARK
        else -> MIUIX_DARK_SYSTEM
    }

    @JvmStatic
    fun isMiuixMonetEnabled(context: Context): Boolean =
        getMiuixColorMode(context) >= MIUIX_COLOR_MONET_SYSTEM

    @JvmStatic
    fun setMiuixAppearance(context: Context, darkMode: Int, monetEnabled: Boolean) {
        val base = if (monetEnabled) MIUIX_COLOR_MONET_SYSTEM else MIUIX_COLOR_SYSTEM
        setMiuixColorMode(context, base + darkMode.coerceIn(MIUIX_DARK_SYSTEM, MIUIX_DARK_DARK))
    }

    @JvmStatic
    fun getMiuixTopBarStyle(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return getSafeInt(prefs, KEY_MIUIX_TOPBAR_STYLE, MIUIX_TOPBAR_GRADIENT_BLUR)
    }

    @JvmStatic
    fun setMiuixTopBarStyle(context: Context, style: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putInt(KEY_MIUIX_TOPBAR_STYLE, style).apply()
    }

    @JvmStatic
    fun isEffectiveDark(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val colorMode = getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
        val systemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        return resolveEffectiveDark(colorMode, systemDark)
    }

    internal fun resolveEffectiveDark(colorMode: Int, systemDark: Boolean): Boolean = when (colorMode) {
        MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> false
        MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> true
        else -> systemDark
    }

    @JvmStatic
    fun isMiuixEffectiveDark(context: Context): Boolean = isEffectiveDark(context)

    @JvmStatic
    fun getAppearanceMode(context: Context): AppAppearanceMode =
        AppAppearanceMode.fromModeId(getMiuixDarkMode(context))

    @JvmStatic
    fun setAppearanceMode(context: Context, mode: AppAppearanceMode) {
        // 切换亮暗模式仅改档位，保留 MIUIX 的 Monet 位，绝不改动当前设计系统。
        setMiuixAppearance(context, mode.modeId, isMiuixMonetEnabled(context))
    }

    internal fun resolveAppearanceMode(prefs: SharedPreferences): AppAppearanceMode {
        val colorMode = getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
        return when (colorMode) {
            MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> AppAppearanceMode.LIGHT
            MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> AppAppearanceMode.DARK
            else -> AppAppearanceMode.SYSTEM
        }
    }

    const val KEY_UNIFIED_REMARK_MODE = "unified_remark_mode"
    const val KEY_SINGLE_LINE_REMARK = "single_line_remark"
    const val KEY_HIDE_OVERTIME = "hide_overtime"

    /**
     * 统一备注与资产原色模式：
     * - Miuix 主题下强制开启；
     * - 传统主题下由用户开关控制（默认关闭）。
     */
    @JvmStatic
    fun isUnifiedRemarkMode(context: Context): Boolean {
        if (isMiuixMode(context)) return true
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNIFIED_REMARK_MODE, false)
    }

    @JvmStatic
    fun isUnifiedRemarkPrefEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UNIFIED_REMARK_MODE, false)
    }

    @JvmStatic
    fun setUnifiedRemarkPrefEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UNIFIED_REMARK_MODE, enabled)
            .apply()
    }

    /** 账单备注单行显示开关（开启后长备注仅显示 1 行，超出用 ... 省略） */
    @JvmStatic
    fun isSingleLineRemarkEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SINGLE_LINE_REMARK, false)
    }

    @JvmStatic
    fun setSingleLineRemarkEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SINGLE_LINE_REMARK, enabled)
            .apply()
    }

    /** 隐藏加班开关（开启后隐藏项目中所有加班相关元素与入口） */
    @JvmStatic
    fun isHideOvertimeEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_OVERTIME, false)
    }

    @JvmStatic
    fun setHideOvertimeEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit().putBoolean(KEY_HIDE_OVERTIME, enabled)
        if (enabled && prefs.getInt("default_record_mode", 0) >= 3) {
            editor.putInt("default_record_mode", 0)
        }
        editor.apply()
    }

    private val LEADING_NOTE_TIME_REGEX = Regex("^\\d{2}-\\d{2}\\s+\\d{2}:\\d{2}\\s*")

    /**
     * 从账单的 note / remark 中提取可编辑或展示的纯备注文字（剥离前导 MM-dd HH:mm 时间前缀）。
     */
    @JvmStatic
    fun stripLeadingNoteTime(note: String?): String {
        val raw = note?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return raw.replaceFirst(LEADING_NOTE_TIME_REGEX, "").trim()
    }

    @JvmStatic
    fun extractEditableRemark(note: String?, remark: String?): String {
        val r = remark?.trim().orEmpty()
        if (r.isNotEmpty() && r != "PREVIEW_BILL") {
            // 历史导入数据把「交易单号」拼在备注尾部，展示/编辑时一律剥掉。
            return com.example.budgetapp.util.RemarkText.stripOrderNo(r).orEmpty().trim()
        }
        return stripLeadingNoteTime(note)
    }

    /**
     * 按用户在「资产」模块中为该资产设定的颜色返回展示色值。
     */
    @JvmStatic
    fun resolveAssetDisplayColor(
        context: Context,
        asset: com.example.budgetapp.database.AssetAccount?
    ): Int {
        val isDark = isEffectiveDark(context)
        val defaultComposeColor = if (isCouiMode(context)) {
            val couiPreset = if (isDark) com.itos.coui.theme.CouiPresets.Dark else com.itos.coui.theme.CouiPresets.Light
            couiPreset.onSurfaceVariant
        } else {
            val scheme = com.example.budgetapp.miuix.resolveMiuixColors(
                context,
                getMiuixColorMode(context),
                isDark
            )
            scheme.onSurfaceVariantSummary
        }
        val fallbackDefault = android.graphics.Color.argb(
            (defaultComposeColor.alpha * 255).toInt(),
            (defaultComposeColor.red * 255).toInt(),
            (defaultComposeColor.green * 255).toInt(),
            (defaultComposeColor.blue * 255).toInt()
        )
        if (asset == null) return fallbackDefault
        return when (asset.colorType) {
            1 -> {
                val c = if (isDark) com.example.budgetapp.miuix.FinanceColors.RedDark else com.example.budgetapp.miuix.FinanceColors.RedLight
                android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
            }
            2 -> {
                val c = if (isDark) com.example.budgetapp.miuix.FinanceColors.GreenDark else com.example.budgetapp.miuix.FinanceColors.GreenLight
                android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
            }
            3 -> {
                val raw = asset.customColorHex?.trim().orEmpty()
                if (raw.isNotEmpty()) {
                    try {
                        android.graphics.Color.parseColor(if (raw.startsWith("#")) raw else "#$raw")
                    } catch (_: Exception) {
                        fallbackDefault
                    }
                } else fallbackDefault
            }
            else -> fallbackDefault
        }
    }

    @JvmStatic
    fun getMiuixColorSource(context: Context): Int =
        resolveColorSource(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveColorSource(prefs: SharedPreferences): Int {
        if (prefs.contains(KEY_MIUIX_COLOR_SOURCE)) {
            return getSafeInt(prefs, KEY_MIUIX_COLOR_SOURCE, MIUIX_COLOR_SOURCE_DEFAULT)
                .coerceIn(MIUIX_COLOR_SOURCE_DEFAULT, MIUIX_COLOR_SOURCE_SEED)
        }
        val legacyMode = getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)
        return if (legacyMode >= MIUIX_COLOR_MONET_SYSTEM) MIUIX_COLOR_SOURCE_MONET else MIUIX_COLOR_SOURCE_DEFAULT
    }

    @JvmStatic
    fun setMiuixColorSource(context: Context, source: Int) {
        val clamped = source.coerceIn(MIUIX_COLOR_SOURCE_DEFAULT, MIUIX_COLOR_SOURCE_SEED)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_COLOR_SOURCE, clamped)
            .apply()
        setMiuixAppearance(context, getMiuixDarkMode(context), clamped != MIUIX_COLOR_SOURCE_DEFAULT)
    }

    @JvmStatic
    fun getMiuixSeedColor(context: Context): Int =
        resolveSeedColor(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveSeedColor(prefs: SharedPreferences): Int =
        getSafeInt(prefs, KEY_MIUIX_SEED_COLOR, DEFAULT_MIUIX_SEED_COLOR)

    @JvmStatic
    fun setMiuixSeedColor(context: Context, argb: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_SEED_COLOR, argb)
            .apply()
    }

    @JvmStatic
    fun getMiuixPaletteStyleIndex(context: Context): Int =
        resolvePaletteStyleIndex(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolvePaletteStyleIndex(prefs: SharedPreferences): Int =
        getSafeInt(prefs, KEY_MIUIX_PALETTE_STYLE, 0)
            .coerceIn(0, MIUIX_PALETTE_STYLE_LABELS.lastIndex)

    @JvmStatic
    fun setMiuixPaletteStyleIndex(context: Context, index: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MIUIX_PALETTE_STYLE, index.coerceIn(0, MIUIX_PALETTE_STYLE_LABELS.lastIndex))
            .apply()
    }

    @JvmStatic
    fun isMiuixMonetUsePaletteStyle(context: Context): Boolean =
        resolveMonetUsePaletteStyle(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveMonetUsePaletteStyle(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_MIUIX_MONET_USE_PALETTE_STYLE, false)

    @JvmStatic
    fun setMiuixMonetUsePaletteStyle(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MIUIX_MONET_USE_PALETTE_STYLE, enabled)
            .apply()
    }

    @JvmStatic
    fun isMiuixTiltLightEnabled(context: Context): Boolean =
        resolveTiltLightEnabled(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveTiltLightEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_MIUIX_TILT_LIGHT_ENABLED, true)

    @JvmStatic
    fun setMiuixTiltLightEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MIUIX_TILT_LIGHT_ENABLED, enabled)
            .apply()
    }

    /** 背景模糊（miuix-glass 采样）全局偏好，缺键默认开启；低版本能力不足时界面按实际生效值显示。 */
    @JvmStatic
    fun isMiuixBlurEnabled(context: Context): Boolean =
        resolveBlurEnabled(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveBlurEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_MIUIX_BLUR_ENABLED, true)

    @JvmStatic
    fun setMiuixBlurEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MIUIX_BLUR_ENABLED, enabled)
            .apply()
    }

    /** 平滑圆角（squircle）全局偏好，缺键默认开启；与模糊偏好相互独立。 */
    @JvmStatic
    fun isMiuixSmoothCornersEnabled(context: Context): Boolean =
        resolveSmoothCorners(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveSmoothCorners(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_MIUIX_SMOOTH_CORNERS, true)

    @JvmStatic
    fun setMiuixSmoothCornersEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MIUIX_SMOOTH_CORNERS, enabled)
            .apply()
    }

    @JvmStatic
    fun getMiuixColorStateSignature(context: Context): String {
        val source = getMiuixColorSource(context)
        val seed = getMiuixSeedColor(context)
        val style = getMiuixPaletteStyleIndex(context)
        val monetPalette = isMiuixMonetUsePaletteStyle(context)
        val tiltLight = isMiuixTiltLightEnabled(context)
        return "$source|$seed|$style|$monetPalette|$tiltLight"
    }

    enum class CouiApiTier {
        /** API < 31：COUI-Kit 不支持，强制回退到 MIUIX。 */
        UNSUPPORTED_FALLBACK_MIUIX,
        /** API 31-32：基础 COUI 组件可用，无 RuntimeShader / 轮廓光 / API 34 玻璃浮层。 */
        BASE_31_32,
        /** API 33：支持轮廓光、ProgressBar、RuntimeShader 模糊及弹窗/面板材质。 */
        SHADER_33,
        /** API 34+：完整支持 NavigationBar、Fab、FloatingToolbar、TopAppBarButton、玻璃面板。 */
        FULL_34_PLUS
    }

    @JvmStatic
    fun isCouiSupported(): Boolean =
        resolveCouiApiTier(android.os.Build.VERSION.SDK_INT) != CouiApiTier.UNSUPPORTED_FALLBACK_MIUIX

    @JvmStatic
    fun getCouiApiTier(): CouiApiTier = resolveCouiApiTier(android.os.Build.VERSION.SDK_INT)

    internal fun resolveCouiApiTier(sdkInt: Int): CouiApiTier = when {
        sdkInt >= 34 -> CouiApiTier.FULL_34_PLUS
        sdkInt >= 33 -> CouiApiTier.SHADER_33
        sdkInt >= 31 -> CouiApiTier.BASE_31_32
        else -> CouiApiTier.UNSUPPORTED_FALLBACK_MIUIX
    }

    internal fun resolveDesignSystemForSdk(requested: AppDesignSystem, sdkInt: Int): AppDesignSystem =
        if (requested == AppDesignSystem.COUI && resolveCouiApiTier(sdkInt) != CouiApiTier.UNSUPPORTED_FALLBACK_MIUIX) {
            AppDesignSystem.COUI
        } else {
            AppDesignSystem.MIUIX
        }

    internal fun resolveUiEngine(prefs: SharedPreferences, sdkInt: Int): Int {
        if (resolveCouiApiTier(sdkInt) == CouiApiTier.UNSUPPORTED_FALLBACK_MIUIX) return UI_ENGINE_MIUIX
        return getSafeInt(prefs, KEY_UI_ENGINE, UI_ENGINE_MIUIX)
            .coerceIn(UI_ENGINE_MIUIX, UI_ENGINE_COUI)
    }

    internal fun writeDesignSystem(prefs: SharedPreferences, designSystem: AppDesignSystem, sdkInt: Int) {
        val resolved = resolveDesignSystemForSdk(designSystem, sdkInt).engineId
        prefs.edit().putInt(KEY_UI_ENGINE, resolved).apply()
    }

    @JvmStatic
    fun getUiEngine(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return resolveUiEngine(prefs, android.os.Build.VERSION.SDK_INT)
    }

    @JvmStatic
    fun setUiEngine(context: Context, engine: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val requested = if (engine == UI_ENGINE_COUI) AppDesignSystem.COUI else AppDesignSystem.MIUIX
        writeDesignSystem(prefs, requested, android.os.Build.VERSION.SDK_INT)
    }

    @JvmStatic
    fun isCouiMode(context: Context): Boolean = getUiEngine(context) == UI_ENGINE_COUI

    @JvmStatic
    fun getDesignSystem(context: Context): AppDesignSystem =
        if (isCouiMode(context)) AppDesignSystem.COUI else AppDesignSystem.MIUIX

    @JvmStatic
    fun setDesignSystem(context: Context, designSystem: AppDesignSystem) {
        // 仅写入界面设计系统键，绝不修改原有亮暗模式设置。
        setUiEngine(context, designSystem.engineId)
    }

    @JvmStatic
    fun getCouiAccentPreset(context: Context): Int =
        resolveCouiAccentPreset(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveCouiAccentPreset(prefs: SharedPreferences): Int =
        getSafeInt(prefs, KEY_COUI_ACCENT_PRESET, COUI_ACCENT_PRESET_DEFAULT)
            .coerceIn(0, COUI_ACCENT_PRESET_COLORS.lastIndex)

    @JvmStatic
    fun setCouiAccentPreset(context: Context, presetIndex: Int) {
        val clamped = presetIndex.coerceIn(0, COUI_ACCENT_PRESET_COLORS.lastIndex)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_COUI_ACCENT_PRESET, clamped)
            .apply()
    }

    @JvmStatic
    fun isCouiContourGlowEnabled(context: Context): Boolean =
        resolveCouiContourGlow(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    internal fun resolveCouiContourGlow(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_COUI_CONTOUR_GLOW, true)

    @JvmStatic
    fun setCouiContourGlowEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COUI_CONTOUR_GLOW, enabled)
            .apply()
    }

    @JvmStatic
    fun getCouiThemeSignature(context: Context): String {
        val accent = getCouiAccentPreset(context)
        val contour = isCouiContourGlowEnabled(context)
        return "coui|$accent|$contour"
    }

    @JvmStatic
    fun applyNightMode(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureMiuixMode(prefs)
        val delegateMode = when (getSafeInt(prefs, KEY_MIUIX_COLOR_MODE, MIUIX_COLOR_SYSTEM)) {
            MIUIX_COLOR_LIGHT, MIUIX_COLOR_MONET_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            MIUIX_COLOR_DARK, MIUIX_COLOR_MONET_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(delegateMode)
    }
}
