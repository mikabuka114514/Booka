package com.example.budgetapp.assets

/** 一张可选择的卡面。纯数据模型，不引用 Android 类，便于 JVM 单元测试。 */
data class CardFaceItem(
    val key: String,
    val name: String,
    val bank: String,
    val kind: String,
    val category: String,
    val asset: String,
    val thumb: String,
    val cdnThumb: String,
    val cdnImage: String,
    val sha256: String,
    val hot: Boolean,
    val isBrand: Boolean
) {
    val isCustom: Boolean get() = kind == "custom" || key.startsWith("custom:")
    val cardFaceValue: String get() = CardFaceCodec.forItem(this)
}

object CardFaceCodec {
    const val DEFAULT: String = ""
    const val CATALOG_PREFIX = "catalog:"
    const val CUSTOM_PREFIX = "file:card_faces/"

    fun forItem(item: CardFaceItem): String {
        if (item.isCustom) {
            val name = item.key.removePrefix("custom:")
            return customValue(name)
        }
        return "$CATALOG_PREFIX${item.key}"
    }

    fun forKey(key: String): String = "$CATALOG_PREFIX$key"

    fun customValue(fileName: String): String = "$CUSTOM_PREFIX$fileName"

    fun isDefault(value: String?): Boolean = value.isNullOrEmpty()

    fun isCatalog(value: String?): Boolean = value != null && value.startsWith(CATALOG_PREFIX)

    fun catalogKeyOf(value: String?): String? {
        if (!isCatalog(value)) return null
        return value!!.substring(CATALOG_PREFIX.length).takeIf { it.isNotBlank() }
    }

    fun isCustom(value: String?): Boolean = value != null && value.startsWith(CUSTOM_PREFIX)

    /** 从 file:card_faces/<name> 中提取安全文件名，拒绝路径穿越。 */
    fun customFileNameOf(value: String?): String? {
        if (!isCustom(value)) return null
        val name = value!!.substring(CUSTOM_PREFIX.length)
        return if (isCustomFileNameSafe(name)) name else null
    }

    fun isCustomFileNameSafe(name: String): Boolean {
        return name.startsWith("custom_") &&
            name.endsWith(".webp") &&
            !name.contains('/') &&
            !name.contains('\\') &&
            !name.contains("..")
    }
}

fun cardFaceKindLabel(kind: String): String = when (kind) {
    "debit" -> "储蓄卡"
    "credit" -> "信用卡"
    "invest" -> "理财"
    "wallet" -> "钱包支付"
    "loan" -> "借贷"
    "custom" -> "自定义"
    else -> "卡面"
}

object CardFaceFilter {
    const val CATEGORY_ALL = "all"
    const val CATEGORY_DEBIT = "debit"
    const val CATEGORY_CREDIT = "credit"
    /** 钱包与品牌（涵盖钱包支付、理财、借贷品牌卡面）。 */
    const val CATEGORY_WALLET = "wallet"

    /** 哔哩哔哩相关搜索词互通：搜 bilibili / 哔哩哔哩 / B站 都能命中两种写法的联名卡名。 */
    private val BILI_QUERY_ALIASES = setOf("bilibili", "哔哩哔哩", "哔哩", "b站")

    fun matchesCategory(item: CardFaceItem, category: String): Boolean = when (category) {
        CATEGORY_ALL -> !item.isCustom
        CATEGORY_DEBIT -> item.kind == "debit" && !item.isCustom
        CATEGORY_CREDIT -> item.kind == "credit" && !item.isCustom
        CATEGORY_WALLET -> item.kind in setOf("wallet", "invest", "loan") && !item.isCustom
        else -> item.kind == category && !item.isCustom
    }

    fun filter(
        items: List<CardFaceItem>,
        query: String,
        category: String,
        bank: String? = null
    ): List<CardFaceItem> {
        val q = query.trim().lowercase()
        val kindHint = when {
            q.contains("储蓄") || q.contains("借记") -> "debit"
            q.contains("信用") -> "credit"
            q.contains("理财") || q.contains("基金") -> "invest"
            q.contains("借贷") || q.contains("贷款") -> "loan"
            q.contains("钱包") || q.contains("支付") -> "wallet"
            else -> null
        }
        return items.filter { item ->
            if (!matchesCategory(item, category)) return@filter false
            if (bank != null && item.bank != bank) return@filter false
            if (q.isEmpty()) return@filter true
            if (q in BILI_QUERY_ALIASES) {
                val n = item.name.lowercase()
                if (n.contains("bilibili") || n.contains("哔哩哔哩") || n.contains("b站")) return@filter true
            }
            if (item.name.lowercase().contains(q) ||
                item.bank.lowercase().contains(q) ||
                item.key.lowercase().contains(q)
            ) {
                return@filter true
            }
            kindHint != null && item.kind == kindHint
        }
    }
}
