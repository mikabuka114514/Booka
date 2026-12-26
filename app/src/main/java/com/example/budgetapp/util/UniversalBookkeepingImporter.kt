package com.example.budgetapp.util

import android.content.Context
import android.net.Uri
import com.example.budgetapp.BackupData
import com.example.budgetapp.database.AssetAccount
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.recognition.AssetAccountRules
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 通用第三方记账软件导入器。
 *
 * 混合 CSV / Excel / JSON 导出文件均可通过表头自动匹配导入。预设的「随手记」「鲨鱼记账」等入口
 * 与本导入器共用解析逻辑；格式差异主要由表头别名和字段值规则处理，不需要为每个应用复制一套代码。
 */
object UniversalBookkeepingImporter {
    private const val MAX_FILE_BYTES = 80 * 1024 * 1024

    /** 最近一次导入的统计文案，供设置页在导入完成后提示用户。 */
    @Volatile
    var lastSummary: String = ""
        private set

    @JvmStatic
    fun importFromUri(context: Context, uri: Uri, sourceName: String, allAssets: List<AssetAccount>?): BackupData {
        val bytes = readAllBytes(context, uri)
        val displayName = queryDisplayName(context, uri)
        val parsed = BookkeepingFileParser.parse(bytes, displayName)

        val expCats = ArrayList(CategoryManager.getExpenseCategories(context))
        val incCats = ArrayList(CategoryManager.getIncomeCategories(context))
        val subCatMap = LinkedHashMap<String, MutableList<String>>()
        for (cat in expCats + incCats) {
            val subs = CategoryManager.getSubCategories(context, cat)
            if (!subs.isNullOrEmpty()) subCatMap[cat] = ArrayList(subs)
        }

        val existingAssets = allAssets.orEmpty()
        var maxAssetId = existingAssets.maxOfOrNull { it.id } ?: 0
        val newAssets = ArrayList<AssetAccount>()
        val assetIds = LinkedHashMap<String, Int>()
        val knownNames = ArrayList<String>()
        val knownIds = ArrayList<Int>()
        for (a in existingAssets) {
            if (!a.name.isNullOrBlank()) {
                knownNames.add(a.name)
                knownIds.add(a.id)
            }
        }
        fun resolveAsset(accountName: String): Int {
            val rawName = accountName.trim()
            if (rawName.isEmpty()) return 0
            // 与微信/支付宝官方账单导入共用 AssetAccountRules：拆 &、去掉红包/立减/券等优惠、
            // 归一「账户余额 → 支付宝余额」「零钱 → 微信零钱」，纯优惠串不建账户。
            val canonical = AssetAccountRules.canonicalAssetName(rawName, null).trim()
            if (canonical.isEmpty()) return 0
            val matched = AssetAccountRules.findExistingAssetIndex(rawName, null, knownNames)
            if (matched >= 0) return knownIds[matched]
            assetIds[canonical]?.let { return it }
            val id = ++maxAssetId
            val asset = AssetAccount(canonical, 0.0, 0)
            asset.id = id
            newAssets.add(asset)
            assetIds[canonical] = id
            knownNames.add(canonical)
            knownIds.add(id)
            return id
        }

        val transactions = ArrayList<Transaction>()
        var skipped = parsed.skippedRows
        var skippedTransfer = 0
        val noteTime = SimpleDateFormat("MM-dd HH:mm ", Locale.getDefault())

        for (rec in parsed.records) {
            val type = BookkeepingFileParser.parseType(
                rec.typeText, rec.amountText, rec.incomeAmountText, rec.expenseAmountText
            )
            if (type == -1) {
                skippedTransfer++
                continue
            }
            if (type !in 0..1) {
                skipped++
                continue
            }
            val amount = BookkeepingFileParser.resolveAmount(
                type, rec.amountText, rec.incomeAmountText, rec.expenseAmountText
            )
            if (amount == null || amount <= 0.0) {
                skipped++
                continue
            }
            val parsedDate = BookkeepingFileParser.parseDateTime(rec.dateText, rec.timeText)
            if (parsedDate == null) {
                skipped++
                continue
            }

            var category = rec.category.trim()
            var subCategory = rec.subCategory.trim()
            if (category.isNotEmpty() && subCategory.isEmpty()) {
                val split = splitCategory(category)
                if (split != null) {
                    category = split.first
                    subCategory = split.second
                }
            }
            val validList = if (type == 1) incCats else expCats
            if (category.isEmpty()) category = if (type == 1) "其他收入" else "其他"
            val canonical = validList.firstOrNull { it.equals(category, ignoreCase = true) } ?: category
            if (canonical !in validList) {
                validList.add(canonical)
            }
            category = canonical

            if (subCategory.isNotBlank()) {
                val subs = subCatMap.getOrPut(category) { ArrayList() }
                if (subs.none { it.equals(subCategory, ignoreCase = true) }) subs.add(subCategory)
            }

            var note = rec.note.trim()
            if (note.isEmpty()) note = rec.category.trim()
            if (note.isEmpty()) note = "$sourceName 导入"
            if (note.length > 80) note = note.take(80)

            val t = Transaction()
            t.date = parsedDate
            t.type = type
            t.amount = Math.round(amount * 100.0) / 100.0
            t.category = category
            t.subCategory = subCategory
            t.note = noteTime.format(Date(parsedDate)) + note
            t.remark = ""
            t.assetId = resolveAsset(rec.account)
            t.currencySymbol = normalizeCurrency(rec.currency)
            t.photoPath = ""
            t.targetObject = ""
            t.location = rec.location.trim()
            t.payerLabel = rec.payerLabel.trim()
            t.tags = normalizeTags(rec.tags)
            t.isSettled = true
            t.ledgerId = 1L
            transactions.add(t)
        }

        val details = ArrayList<String>()
        if (skipped > 0) details.add("跳过 $skipped 行无效或缺少日期/金额的数据")
        if (skippedTransfer > 0) details.add("忽略 $skippedTransfer 条转账/中性/退款流水")
        parsed.warnings.firstOrNull()?.let { if (transactions.isEmpty()) details.add(it) }
        lastSummary = if (transactions.isNotEmpty()) {
            "识别到 ${transactions.size} 条账单" + if (details.isNotEmpty()) "（${details.joinToString("，")}）" else ""
        } else {
            "未能解析账单" + if (details.isNotEmpty()) "：${details.joinToString("；")}" else "，请检查导出文件是否包含日期、金额和收支方向列"
        }

        if (transactions.isEmpty()) {
            throw IllegalArgumentException(lastSummary)
        }

        val data = BackupData(transactions, newAssets)
        data.expenseCategories = expCats
        data.incomeCategories = incCats
        data.subCategoryMap = subCatMap
        return data
    }

    /** 把导出文件里的标签串（逗号/顿号/斜杠分隔，可能带 # 前缀）归一为账单标签格式。 */
    private fun normalizeTags(raw: String): String {
        if (raw.isBlank()) return ""
        val parts = raw.split(',', '，', '、', ';', '；', '|', '/', ' ')
            .map { it.trim().trimStart('#') }
            .filter { it.isNotEmpty() && it.length <= 12 }
            .distinct()
        return parts.take(8).joinToString(",")
    }

    private fun splitCategory(category: String): Pair<String, String>? {
        val separators = listOf(" / ", " > ", " - ", "/", ">", "|", " - ")
        for (sep in separators) {
            val idx = category.indexOf(sep)
            if (idx in 1 until category.length - 1) {
                val left = category.substring(0, idx).trim()
                val right = category.substring(idx + sep.length).trim()
                if (left.isNotEmpty() && right.isNotEmpty() && left.length <= 12 && right.length <= 20) {
                    return left to right
                }
            }
        }
        return null
    }

    private fun normalizeCurrency(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return "¥"
        return when {
            s.contains("HKD", true) || s.contains("港币") || s.contains("HK$", true) -> "HK$"
            s.contains("TWD", true) || s.contains("新台币") || s.contains("台币") || s.contains("NT$", true) -> "NT$"
            s.contains("AUD", true) || s.contains("澳元") || s.contains("A$", true) -> "A$"
            s.contains("CAD", true) || s.contains("加元") || s.contains("C$", true) -> "C$"
            s.contains("SGD", true) || s.contains("新加坡元") || s.contains("S$", true) -> "S$"
            s.contains("NZD", true) || s.contains("新西兰元") || s.contains("NZ$", true) -> "NZ$"
            s.contains("BRL", true) || s.contains("雷亚尔") || s.contains("R$", true) -> "R$"
            s.contains("USD", true) || s.contains("美元") || s.contains("$") -> "$"
            s.contains("EUR", true) || s.contains("欧元") || s.contains("€") -> "€"
            s.contains("GBP", true) || s.contains("英镑") || s.contains("£") -> "£"
            s.contains("JPY", true) || s.contains("日元") || s.contains("円") || s.contains("JP¥", true) -> "JP¥"
            s.contains("CNY", true) || s.contains("RMB", true) || s.contains("人民币") || s.contains("¥") || s.contains("￥") -> "¥"
            else -> s.take(4)
        }
    }

    private fun readAllBytes(context: Context, uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalArgumentException("无法打开所选文件")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_FILE_BYTES) throw IllegalArgumentException("文件超过 80 MB，请先拆分后导入")
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Throwable) {
            uri.lastPathSegment
        }
    }
}
