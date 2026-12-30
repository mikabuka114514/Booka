package com.example.budgetapp.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import com.itos.coui.icons.CouiIcons
import java.util.Locale

/**
 * 中立图标语义映射表（纯 Kotlin，可脱离 Android 在 JVM 上单测）。
 *
 * - 仅收录与 `CouiIcons.Outlined` / `CouiIcons.Filled` 语义等价的图标名，避免强行替换损害业务含义。
 * - `Copy`、`Refresh`、`Timer`、`Date`、`Car`、`Store`、`Rocket`、`Notes`、`Tags`、`BankCard`、`Financial`
 *   等 COUI 官方库暂未覆盖的业务图标故意留空，回退至原矢量轮廓并跟随 COUI 内容色槽位着色。
 */
internal object BookaIconMapping {
    private val keyBySymbolName: Map<String, String> = mapOf(
        // Outlined 基础操作与导航
        "add" to "add",
        "addcircle" to "add_circle",
        "back" to "back",
        "chevronbackward" to "back",
        "next" to "next",
        "chevronforward" to "next",
        "popup" to "popup",
        "chevrondown" to "popup",
        "close" to "close",
        "close1" to "close",
        "close2" to "close",
        "search" to "search",
        "more" to "more",
        "morecircle" to "more",
        "settings" to "setting",
        "settings1" to "setting",
        "delete" to "delete",
        "edit" to "pen",
        "share" to "share",
        "send" to "send",
        "info" to "info",
        "gift" to "gift",
        "image" to "photo",
        "photos" to "photo",
        "miuiximageicon" to "photo",
        "album" to "album",
        "camera" to "camera",
        "keyboard" to "keyboard",
        "scan" to "scan",
        "filter" to "list_filter",
        "similarfilter" to "list_filter",
        "tune" to "slider_custom",
        "hapticintensity" to "slider_custom",
        "theme" to "dark_light",
        "darklight" to "dark_light",
        "clouddata" to "cloud_data",
        "backup" to "cloud_data",
        "uploadcloud" to "cloud_data",
        "cloudlink" to "cloud_link",
        "link" to "cloud_link",
        "favorite" to "favorite",
        "starred" to "favorite",
        "translate" to "translate",
        "wandspark" to "wand_spark",
        "headset" to "headset",
        "layers" to "layout_spliced",
        // Filled 业务语义等价图标
        "mic" to "microphone",
        "wallet" to "wallet",
        "insurancefinance" to "wallet_shield",
        "lock" to "lock",
        "security1" to "shield_check",
        "key" to "shield_key",
        "community" to "users",
        "book" to "book_open",
        "gridview" to "grid",
        "widget" to "grid",
        "moresettings" to "setting_detail",
        "notifications" to "bell",
        "alarm" to "bell",
        "notificationreminders" to "bell",
        "notificationsstatusbar" to "bell",
        "batterypowersavingmode" to "battery",
        "gameconsole" to "gamepad",
        "device" to "phone",
        "phone" to "phone",
        "accountssync" to "transfer",
        "aiscan" to "scan_document",
        "update" to "app_update",
        "hide" to "square_eye_closed",
        "ai" to "ai",
        "superxiaoai" to "ai",
        "location" to "location",
        "healthyphoneusage" to "health"
    )

    private val outlinedKeys: Set<String> = setOf(
        "add", "add_circle", "back", "next", "popup", "close", "search", "more",
        "setting", "delete", "pen", "share", "send", "info", "gift", "photo",
        "album", "camera", "keyboard", "scan", "list_filter", "slider_custom",
        "dark_light", "cloud_data", "cloud_link", "favorite", "translate",
        "wand_spark", "headset", "layout_spliced"
    )

    private val filledKeys: Set<String> = setOf(
        "add", "add_circle", "back", "next", "popup", "close", "more", "setting",
        "delete", "pen", "share", "send", "info", "photo", "album", "camera",
        "scan", "list_filter", "dark_light", "cloud_data", "cloud_link",
        "favorite", "wand_spark", "headset",
        "microphone", "wallet", "wallet_shield", "lock", "shield_check",
        "shield_key", "users", "book_open", "grid", "setting_detail", "bell",
        "battery", "gamepad", "phone", "transfer", "scan_document", "app_update",
        "square_eye_closed", "ai", "location", "health"
    )

    fun resolveCouiIconKey(symbolName: String): String? =
        keyBySymbolName[symbolName] ?: keyBySymbolName[symbolName.lowercase(Locale.ROOT)]

    /** 根据展示场景决定采用 Filled 还是 Outlined 变体（彩色徽章优先 Filled，工具栏/列表优先 Outlined）。 */
    fun shouldUseFilledVariant(key: String, preferFilled: Boolean): Boolean =
        if (preferFilled) {
            key in filledKeys
        } else {
            key !in outlinedKeys && key in filledKeys
        }

    fun mappedSymbolNames(): Set<String> = keyBySymbolName.keys
}

@Composable
internal fun couiSymbolVector(name: String, filled: Boolean = false): ImageVector? {
    val resolved = remember(name, filled) {
        val key = BookaIconMapping.resolveCouiIconKey(name) ?: return@remember null
        key to BookaIconMapping.shouldUseFilledVariant(key, preferFilled = filled)
    } ?: return null
    val (key, useFilled) = resolved
    return if (useFilled) {
        when (key) {
            "add" -> CouiIcons.Filled.Add
            "add_circle" -> CouiIcons.Filled.AddCircle
            "back" -> CouiIcons.Filled.Back
            "next" -> CouiIcons.Filled.Next
            "popup" -> CouiIcons.Filled.Popup
            "close" -> CouiIcons.Filled.Close
            "more" -> CouiIcons.Filled.More
            "setting" -> CouiIcons.Filled.Setting
            "delete" -> CouiIcons.Filled.Delete
            "pen" -> CouiIcons.Filled.Pen
            "share" -> CouiIcons.Filled.Share
            "send" -> CouiIcons.Filled.Send
            "info" -> CouiIcons.Filled.Info
            "photo" -> CouiIcons.Filled.Photo
            "album" -> CouiIcons.Filled.Album
            "camera" -> CouiIcons.Filled.Camera
            "scan" -> CouiIcons.Filled.Scan
            "list_filter" -> CouiIcons.Filled.ListFilter
            "dark_light" -> CouiIcons.Filled.DarkLight
            "cloud_data" -> CouiIcons.Filled.CloudData
            "cloud_link" -> CouiIcons.Filled.CloudLink
            "favorite" -> CouiIcons.Filled.Favorite
            "wand_spark" -> CouiIcons.Filled.WandSpark
            "headset" -> CouiIcons.Filled.Headset
            "microphone" -> CouiIcons.Filled.Microphone
            "wallet" -> CouiIcons.Filled.Wallet
            "wallet_shield" -> CouiIcons.Filled.WalletShield
            "lock" -> CouiIcons.Filled.Lock
            "shield_check" -> CouiIcons.Filled.ShieldCheck
            "shield_key" -> CouiIcons.Filled.ShieldKey
            "users" -> CouiIcons.Filled.Users
            "book_open" -> CouiIcons.Filled.BookOpen
            "grid" -> CouiIcons.Filled.Grid
            "setting_detail" -> CouiIcons.Filled.SettingDetail
            "bell" -> CouiIcons.Filled.Bell
            "battery" -> CouiIcons.Filled.Battery
            "gamepad" -> CouiIcons.Filled.Gamepad
            "phone" -> CouiIcons.Filled.Phone
            "transfer" -> CouiIcons.Filled.Transfer
            "scan_document" -> CouiIcons.Filled.ScanDocument
            "app_update" -> CouiIcons.Filled.AppUpdate
            "square_eye_closed" -> CouiIcons.Filled.SquareEyeClosed
            "ai" -> CouiIcons.Filled.AI
            "location" -> CouiIcons.Filled.Location
            "health" -> CouiIcons.Filled.Health
            else -> null
        }
    } else {
        when (key) {
            "add" -> CouiIcons.Outlined.Add
            "add_circle" -> CouiIcons.Outlined.AddCircle
            "back" -> CouiIcons.Outlined.Back
            "next" -> CouiIcons.Outlined.Next
            "popup" -> CouiIcons.Outlined.Popup
            "close" -> CouiIcons.Outlined.Close
            "search" -> CouiIcons.Outlined.Search
            "more" -> CouiIcons.Outlined.More
            "setting" -> CouiIcons.Outlined.Setting
            "delete" -> CouiIcons.Outlined.Delete
            "pen" -> CouiIcons.Outlined.Pen
            "share" -> CouiIcons.Outlined.Share
            "send" -> CouiIcons.Outlined.Send
            "info" -> CouiIcons.Outlined.Info
            "gift" -> CouiIcons.Outlined.Gift
            "photo" -> CouiIcons.Outlined.Photo
            "album" -> CouiIcons.Outlined.Album
            "camera" -> CouiIcons.Outlined.Camera
            "keyboard" -> CouiIcons.Outlined.Keyboard
            "scan" -> CouiIcons.Outlined.Scan
            "list_filter" -> CouiIcons.Outlined.ListFilter
            "slider_custom" -> CouiIcons.Outlined.SliderCustom
            "dark_light" -> CouiIcons.Outlined.DarkLight
            "cloud_data" -> CouiIcons.Outlined.CloudData
            "cloud_link" -> CouiIcons.Outlined.CloudLink
            "favorite" -> CouiIcons.Outlined.Favorite
            "translate" -> CouiIcons.Outlined.Translate
            "wand_spark" -> CouiIcons.Outlined.WandSpark
            "headset" -> CouiIcons.Outlined.Headset
            "layout_spliced" -> CouiIcons.Outlined.LayoutSpliced
            else -> null
        }
    }
}
