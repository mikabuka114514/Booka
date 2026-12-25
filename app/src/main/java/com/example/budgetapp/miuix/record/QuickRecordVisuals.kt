package com.example.budgetapp.miuix.record

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.example.budgetapp.R

/** 分类/快捷属性的视觉：粉彩圆底 + 线性图标（图标取自 Lucide 开源图标库） */
internal data class QuickCategoryVisual(
    @DrawableRes val iconRes: Int,
    val background: Color
)

/**
 * 「记一笔」界面的分类图标与粉彩底色映射。
 *
 * 图标素材来自 Lucide Icons（https://lucide.dev ，ISC License），
 * 由 SVG 原样转换为 `res/drawable/ic_quick_*.xml` 矢量资源（24 网格、2px 描边、圆头圆角），
 * 不自绘路径；分类映射只决定「哪个分类用哪枚图标 + 哪种粉彩底色」。
 */
internal object QuickRecordVisuals {
    /** 粉彩圆底上的图标墨色（固定深色，明暗主题下都压在浅色圆底上） */
    val Ink = Color(0xFF1B1D21)

    // ---------- 粉彩底色 ----------
    private val PastelRose = Color(0xFFF9D5DE)
    private val PastelMint = Color(0xFFCDEFE0)
    private val PastelGreen = Color(0xFFD6F1C4)
    private val PastelLilac = Color(0xFFE4D8F8)
    private val PastelPeach = Color(0xFFFCDDC4)
    private val PastelSky = Color(0xFFCFE9FA)
    private val PastelButter = Color(0xFFFAE8B0)
    private val PastelBabyBlue = Color(0xFFD2E7FD)
    private val PastelPeriwinkle = Color(0xFFD9DBF9)
    private val PastelAqua = Color(0xFFCCEEEF)
    private val PastelSoftGreen = Color(0xFFD2EFD3)
    private val PastelLavender = Color(0xFFE2D5F7)
    private val PastelBlush = Color(0xFFF9D7E2)
    private val PastelOrchid = Color(0xFFF0D5F3)
    private val PastelPowder = Color(0xFFD5E8FC)
    private val PastelMauve = Color(0xFFF2D8F0)
    private val PastelApricot = Color(0xFFFBE3BF)
    private val PastelSalmon = Color(0xFFFBD9D5)
    private val PastelMist = Color(0xFFDFE7F5)
    private val PastelCoolGray = Color(0xFFE3E5EA)

    /** 未知 / 自定义分类循环使用的底色 */
    private val fallbackPalette = listOf(
        PastelPeriwinkle, PastelMint, PastelPeach, PastelBabyBlue,
        PastelBlush, PastelSoftGreen, PastelLavender, PastelButter
    )

    // ---------- 图标资源（Lucide） ----------
    @DrawableRes val Tag: Int = R.drawable.ic_quick_tag
    @DrawableRes val Ellipsis: Int = R.drawable.ic_quick_ellipsis
    @DrawableRes val CirclePlus: Int = R.drawable.ic_quick_circle_plus

    // 支出分类
    @DrawableRes val Utensils: Int = R.drawable.ic_quick_utensils
    @DrawableRes val Bus: Int = R.drawable.ic_quick_bus
    @DrawableRes val ShoppingCart: Int = R.drawable.ic_quick_shopping_cart
    @DrawableRes val Shirt: Int = R.drawable.ic_quick_shirt
    @DrawableRes val House: Int = R.drawable.ic_quick_house
    @DrawableRes val Gamepad: Int = R.drawable.ic_quick_gamepad_2
    @DrawableRes val MedicalCross: Int = R.drawable.ic_quick_cross
    @DrawableRes val GraduationCap: Int = R.drawable.ic_quick_graduation_cap
    @DrawableRes val Smartphone: Int = R.drawable.ic_quick_smartphone
    @DrawableRes val Phone: Int = R.drawable.ic_quick_phone
    @DrawableRes val Dumbbell: Int = R.drawable.ic_quick_dumbbell
    @DrawableRes val Plane: Int = R.drawable.ic_quick_plane
    @DrawableRes val Gift: Int = R.drawable.ic_quick_gift
    @DrawableRes val PawPrint: Int = R.drawable.ic_quick_paw_print
    @DrawableRes val Baby: Int = R.drawable.ic_quick_baby
    @DrawableRes val Flower: Int = R.drawable.ic_quick_flower_2
    @DrawableRes val Briefcase: Int = R.drawable.ic_quick_briefcase
    @DrawableRes val Yen: Int = R.drawable.ic_quick_japanese_yen
    @DrawableRes val HandHeart: Int = R.drawable.ic_quick_hand_heart

    // 收入分类
    @DrawableRes val Banknote: Int = R.drawable.ic_quick_banknote
    @DrawableRes val Trophy: Int = R.drawable.ic_quick_trophy
    @DrawableRes val TrendingUp: Int = R.drawable.ic_quick_trending_up
    @DrawableRes val Clock: Int = R.drawable.ic_quick_clock
    @DrawableRes val Mail: Int = R.drawable.ic_quick_mail
    @DrawableRes val Receipt: Int = R.drawable.ic_quick_receipt_text
    @DrawableRes val RotateCcw: Int = R.drawable.ic_quick_rotate_ccw
    @DrawableRes val PackageBox: Int = R.drawable.ic_quick_package
    @DrawableRes val Store: Int = R.drawable.ic_quick_store
    @DrawableRes val TicketPercent: Int = R.drawable.ic_quick_ticket_percent

    // 快捷胶囊 / 键盘
    @DrawableRes val CalendarDays: Int = R.drawable.ic_quick_calendar_days
    @DrawableRes val Tags: Int = R.drawable.ic_quick_tags
    @DrawableRes val MapPin: Int = R.drawable.ic_quick_map_pin
    @DrawableRes val BookOpen: Int = R.drawable.ic_quick_book_open
    @DrawableRes val Wallet: Int = R.drawable.ic_quick_wallet
    @DrawableRes val Hourglass: Int = R.drawable.ic_quick_hourglass
    @DrawableRes val EyeOff: Int = R.drawable.ic_quick_eye_off
    @DrawableRes val Image: Int = R.drawable.ic_quick_image
    @DrawableRes val Coins: Int = R.drawable.ic_quick_coins
    @DrawableRes val Backspace: Int = R.drawable.ic_quick_delete

    private val iconMap: Map<String, Int> = mapOf(
        // 支出预设
        "餐饮" to Utensils,
        "交通" to Bus,
        "购物" to ShoppingCart,
        "服饰" to Shirt,
        "居家" to House,
        "娱乐" to Gamepad,
        "医疗" to MedicalCross,
        "教育" to GraduationCap,
        "数码" to Smartphone,
        "通讯" to Phone,
        "运动" to Dumbbell,
        "旅游" to Plane,
        "人情" to Gift,
        "宠物" to PawPrint,
        "育儿" to Baby,
        "丽人" to Flower,
        "办公" to Briefcase,
        "金融" to Yen,
        "公益" to HandHeart,
        "杂项" to Ellipsis,
        "自定义" to CirclePlus,
        // 收入预设
        "工资" to Banknote,
        "奖金" to Trophy,
        "投资" to TrendingUp,
        "兼职" to Clock,
        "礼金" to Mail,
        "报销" to Receipt,
        "退款" to RotateCcw,
        "闲置" to PackageBox,
        "经营" to Store,
        "补贴" to TicketPercent,
        "其他" to Ellipsis,
        "其他收入" to Ellipsis
    )

    private val colorMap: Map<String, Color> = mapOf(
        // 支出预设
        "餐饮" to PastelRose,
        "交通" to PastelMint,
        "购物" to PastelGreen,
        "服饰" to PastelLilac,
        "居家" to PastelPeach,
        "娱乐" to PastelSky,
        "医疗" to PastelButter,
        "教育" to PastelBabyBlue,
        "数码" to PastelPeriwinkle,
        "通讯" to PastelAqua,
        "运动" to PastelSoftGreen,
        "旅游" to PastelLavender,
        "人情" to PastelBlush,
        "宠物" to PastelOrchid,
        "育儿" to PastelPowder,
        "丽人" to PastelMauve,
        "办公" to PastelMist,
        "金融" to PastelApricot,
        "公益" to PastelSalmon,
        "杂项" to PastelCoolGray,
        "自定义" to PastelPeriwinkle,
        // 收入预设
        "工资" to PastelGreen,
        "奖金" to PastelButter,
        "投资" to PastelSky,
        "兼职" to PastelPeach,
        "礼金" to PastelRose,
        "报销" to PastelMint,
        "退款" to PastelLilac,
        "闲置" to PastelMist,
        "经营" to PastelApricot,
        "补贴" to PastelBabyBlue,
        "其他" to PastelCoolGray,
        "其他收入" to PastelCoolGray
    )

    fun visualFor(category: String, index: Int = 0): QuickCategoryVisual {
        val key = category.trim()
        val iconRes = iconMap[key] ?: Tag
        val background = colorMap[key] ?: run {
            val size = fallbackPalette.size
            val safeIndex = ((index % size) + size) % size
            fallbackPalette[safeIndex]
        }
        return QuickCategoryVisual(iconRes, background)
    }
}