package com.example.budgetapp.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.budgetapp.BackupManager
import com.example.budgetapp.batch.BulkDeleteResult
import com.example.budgetapp.batch.BulkTransactionManager
import com.example.budgetapp.database.AppDatabase
import com.example.budgetapp.database.Transaction
import com.example.budgetapp.widget.WidgetUtils
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * 单账单防重复记账引擎（参考 cypressincloud/Tally 4fdd2a6e）：
 * 1) 自动通道入库前查重 + 智能字段合并（不重复扣款）；
 * 2) 历史重复账单扫描分组 + 推荐保留信息最全记录；
 * 3) 删除重复账单统一走本地 BulkTransactionManager 白名单事务路径，避免绕过复杂账单校验。
 */
object TransactionDedupEngine {

    private const val TAG = "TransactionDedup"
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_DEDUP_ENABLED = "dedup_protection_enabled"
    private const val KEY_AUTO_WINDOW_MIN = "dedup_auto_window_minutes"
    private const val KEY_SCAN_WINDOW_MILLIS = "dedup_scan_window_millis"

    const val WINDOW_SAME_DAY = -1L
    const val DEFAULT_SCAN_WINDOW_MILLIS = 5L * 60_000L
    const val MIN_CUSTOM_SCAN_WINDOW_MILLIS = 60_000L
    const val MAX_CUSTOM_SCAN_WINDOW_MILLIS = 30L * 24L * 60L * 60_000L

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile
    private var lastDedupToastAtMs: Long = 0L

    private val GENERIC_CATEGORIES = setOf("", "默认", "其他", "其它", "未知", "未分类", "消费", "支出", "收入")

    data class DuplicateGroup(
        val groupKey: String,
        val type: Int,
        val amount: Double,
        val transactions: List<Transaction>,
        val recommendedKeepId: Int
    )

    @JvmStatic
    fun isDedupEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEDUP_ENABLED, true)
    }

    @JvmStatic
    fun setDedupEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEDUP_ENABLED, enabled)
            .apply()
    }

    @JvmStatic
    fun getAutoWindowMinutes(context: Context): Int {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_AUTO_WINDOW_MIN, 3)
            .coerceIn(1, 30)
    }

    @JvmStatic
    fun setAutoWindowMinutes(context: Context, minutes: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_AUTO_WINDOW_MIN, minutes.coerceIn(1, 30))
            .apply()
    }

    @JvmStatic
    fun normalizeScanWindowMillis(windowMillis: Long): Long {
        if (windowMillis == WINDOW_SAME_DAY) return WINDOW_SAME_DAY
        if (windowMillis <= 0L) return DEFAULT_SCAN_WINDOW_MILLIS
        return windowMillis.coerceIn(MIN_CUSTOM_SCAN_WINDOW_MILLIS, MAX_CUSTOM_SCAN_WINDOW_MILLIS)
    }

    @JvmStatic
    fun getScanWindowMillis(context: Context): Long {
        val stored = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_SCAN_WINDOW_MILLIS, DEFAULT_SCAN_WINDOW_MILLIS)
        return normalizeScanWindowMillis(stored)
    }

    @JvmStatic
    fun setScanWindowMillis(context: Context, windowMillis: Long) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_SCAN_WINDOW_MILLIS, normalizeScanWindowMillis(windowMillis))
            .apply()
    }

    @JvmStatic
    fun formatScanWindowLabel(windowMillis: Long): String {
        val normalized = normalizeScanWindowMillis(windowMillis)
        if (normalized == WINDOW_SAME_DAY) return "同一天"
        val totalMinutes = normalized / 60_000L
        val minutesPerDay = 24L * 60L
        return when {
            totalMinutes % minutesPerDay == 0L -> "${totalMinutes / minutesPerDay} 天"
            totalMinutes % 60L == 0L -> "${totalMinutes / 60L} 小时"
            totalMinutes > 60L -> {
                val hours = totalMinutes / 60L
                val mins = totalMinutes % 60L
                "${hours} 小时 ${mins} 分钟"
            }
            else -> "$totalMinutes 分钟"
        }
    }

    /**
     * 历史自动通道模糊合并（保留仅为兼容，严禁在记账确认/自动入库事务中调用）。
     * 自动确认入库仅允许精确指纹幂等（DuplicateFingerprintException），不做时间窗模糊合并。
     */
    @Deprecated("Do not call from auto-save or confirm persistence; use exact fingerprint idempotency only.")
    @JvmStatic
    fun tryMergeAutoDuplicateSync(
        context: Context,
        candidate: Transaction,
        sourceTag: String
    ): Int {
        if (!isDedupEnabled(context)) return -1
        if (candidate.type != 0 && candidate.type != 1) return -1
        if (candidate.amount <= 0.004 || "资产互转" == candidate.category) return -1

        val appCtx = context.applicationContext
        val db = AppDatabase.getDatabase(appCtx)
        val windowMs = getAutoWindowMinutes(appCtx) * 60_000L
        val ts = if (candidate.date > 0L) candidate.date else System.currentTimeMillis()
        val matches = db.transactionDao().findPotentialDuplicatesSync(
            candidate.type,
            candidate.amount,
            ts - windowMs,
            ts + windowMs
        ).orEmpty()

        if (matches.isEmpty()) return -1

        val best = matches.minByOrNull { abs(it.date - ts) } ?: return -1
        val changed = mergeCandidateInto(best, candidate)
        if (changed) {
            db.transactionDao().update(best)
            WidgetUtils.updateAllWidgets(appCtx)
            BackupManager.triggerAutoUploadIfEnabled(appCtx)
        }

        val now = System.currentTimeMillis()
        if (now - lastDedupToastAtMs > 4_000L) {
            lastDedupToastAtMs = now
            val msg = "已拦截重复账单（¥%.2f）".format(candidate.amount)
            mainHandler.post {
                BookkeepingToastHelper.showDedupBlocked(appCtx, sourceTag, candidate.amount, changed, msg)
            }
        }
        Log.i(TAG, "[$sourceTag] merged duplicate into txId=${best.id} (changed=$changed)")
        return best.id
    }

    /**
     * 将 candidate 中更丰富但原记录缺失的字段合并到 existing，返回是否有变更。
     */
    internal fun mergeCandidateInto(existing: Transaction, candidate: Transaction): Boolean {
        var changed = false

        val oldCat = existing.category?.trim().orEmpty()
        val newCat = candidate.category?.trim().orEmpty()
        if (oldCat in GENERIC_CATEGORIES && newCat.isNotEmpty() && newCat !in GENERIC_CATEGORIES) {
            existing.category = newCat
            changed = true
        }

        val oldSub = existing.subCategory?.trim().orEmpty()
        val newSub = candidate.subCategory?.trim().orEmpty()
        if (oldSub.isEmpty() && newSub.isNotEmpty()) {
            existing.subCategory = newSub
            changed = true
        }

        val oldRemark = existing.remark?.trim().orEmpty()
        val newRemark = candidate.remark?.trim().orEmpty()
        if (isBetterText(oldRemark, newRemark)) {
            existing.remark = newRemark
            changed = true
        }

        val oldNote = existing.note?.trim().orEmpty()
        val newNote = candidate.note?.trim().orEmpty()
        if (isBetterText(oldNote, newNote)) {
            existing.note = newNote
            changed = true
        }

        val mergedTags = mergeTags(existing.tags, candidate.tags)
        if (mergedTags != existing.tags.orEmpty()) {
            existing.tags = mergedTags
            changed = true
        }

        if (existing.assetId <= 0 && candidate.assetId > 0) {
            existing.assetId = candidate.assetId
            changed = true
        }

        return changed
    }

    /**
     * 扫描历史重复账单并按 (type, amount, 时间窗口) 分组。
     */
    @JvmStatic
    fun findDuplicateGroups(
        allTransactions: List<Transaction>,
        windowMillis: Long = 5L * 60_000L
    ): List<DuplicateGroup> {
        val candidates = allTransactions
            .filter { (it.type == 0 || it.type == 1) && it.amount > 0.004 && it.category != "资产互转" }
            .sortedBy { it.date }

        val zone = ZoneId.systemDefault()
        val visited = HashSet<Int>()
        val groups = ArrayList<DuplicateGroup>()

        for (i in candidates.indices) {
            val anchor = candidates[i]
            if (anchor.id in visited) continue

            val cluster = mutableListOf(anchor)
            val anchorDay = Instant.ofEpochMilli(anchor.date).atZone(zone).toLocalDate()

            for (j in i + 1 until candidates.size) {
                val other = candidates[j]
                if (other.id in visited) continue
                if (other.type != anchor.type) continue
                if (abs(other.amount - anchor.amount) >= 0.01) continue

                val inWindow = if (windowMillis == WINDOW_SAME_DAY) {
                    val otherDay = Instant.ofEpochMilli(other.date).atZone(zone).toLocalDate()
                    otherDay == anchorDay
                } else {
                    abs(other.date - cluster.last().date) <= windowMillis
                }
                if (inWindow) {
                    cluster.add(other)
                }
            }

            if (cluster.size >= 2) {
                for (tx in cluster) visited.add(tx.id)
                val keep = cluster.maxWithOrNull(
                    compareBy<Transaction> { computeRichnessScore(it) }.thenBy { it.date }
                ) ?: cluster.first()
                groups.add(
                    DuplicateGroup(
                        groupKey = "${anchor.type}_${anchor.amount}_${anchor.id}",
                        type = anchor.type,
                        amount = anchor.amount,
                        transactions = cluster.sortedByDescending { it.date },
                        recommendedKeepId = keep.id
                    )
                )
            }
        }

        return groups.sortedByDescending { it.transactions.firstOrNull()?.date ?: 0L }
    }

    /**
     * 是否属于「完全相同的业务内容」组：组内所有账单同账本、同账户、同方向、同金额、同一分钟，
     * 且分类/二级分类/备注/摘要完全一致。其余仅满足扫描窗口命中条件的归为「普通疑似重复」。
     */
    @JvmStatic
    fun isExactDuplicateGroup(group: DuplicateGroup): Boolean {
        val txs = group.transactions
        if (txs.size < 2) return false
        val first = txs[0]
        val minute = first.date / 60_000L
        return txs.all { tx ->
            tx.ledgerId == first.ledgerId
                && tx.assetId == first.assetId
                && tx.type == first.type
                && abs(tx.amount - first.amount) < 0.01
                && tx.date / 60_000L == minute
                && normalizedBusinessText(tx.category) == normalizedBusinessText(first.category)
                && normalizedBusinessText(tx.subCategory) == normalizedBusinessText(first.subCategory)
                && normalizedBusinessText(tx.note) == normalizedBusinessText(first.note)
                && normalizedBusinessText(tx.remark) == normalizedBusinessText(first.remark)
        }
    }

    private fun normalizedBusinessText(raw: String?): String {
        return raw.orEmpty().replace("(后台)", "").trim().lowercase()
    }

    /**
     * 安全批量删除重复账单：统一委托给 BulkTransactionManager.deleteEligible，
     * 走白名单校验与单事务资产回滚，禁止绕过。
     */
    @JvmStatic
    fun deleteDuplicates(
        context: Context,
        toDelete: List<Transaction>,
        callback: BulkTransactionManager.Callback<BulkDeleteResult>
    ) {
        val ids = toDelete.map { it.id }.filter { it > 0 }.distinct()
        BulkTransactionManager.deleteEligible(context, ids, callback)
    }

    internal fun computeRichnessScore(tx: Transaction): Int {
        var score = 0
        val cat = tx.category?.trim().orEmpty()
        if (cat.isNotEmpty() && cat !in GENERIC_CATEGORIES) score += 20
        if (!tx.subCategory.isNullOrBlank()) score += 20
        if (!tx.remark.isNullOrBlank()) score += 15 + minOf(15, tx.remark.trim().length)
        if (!tx.note.isNullOrBlank()) score += 10 + minOf(10, tx.note.trim().length)
        if (tx.assetId > 0) score += 15
        if (!tx.photoPath.isNullOrBlank()) score += 25
        if (!tx.tags.isNullOrBlank()) score += 15
        if (tx.reimburseStatus > 0 || tx.reimbursedAmount > 0.004) score += 40
        if (tx.amortizeMonths >= 2) score += 30
        return score
    }

    internal fun isBetterText(oldText: String, newText: String): Boolean {
        if (newText.isEmpty()) return false
        if (oldText.isEmpty()) return true
        val cleanOld = oldText.replace("(后台)", "").trim()
        val cleanNew = newText.replace("(后台)", "").trim()
        return cleanNew.length > cleanOld.length + 2
    }

    internal fun mergeTags(oldTags: String?, newTags: String?): String {
        val a = TagManager.parseTags(oldTags)
        val b = TagManager.parseTags(newTags)
        if (b.isEmpty()) return oldTags ?: ""
        val merged = LinkedHashSet<String>(a)
        merged.addAll(b)
        return TagManager.encodeTags(merged.toList())
    }
}
