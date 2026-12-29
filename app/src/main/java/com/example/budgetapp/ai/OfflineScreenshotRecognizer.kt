package com.example.budgetapp.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
/**
 * 离线截图识别统一入口：
 * 1. 优先使用本地 PP-OCRv6 Small ONNX 取字（低置信度/缺包/异常时回退 ML Kit）；
 * 2. 最后交给 [LocalReceiptParser] 在本地组装账单草稿，全程不发起网络请求。
 */
object OfflineScreenshotRecognizer {
    private const val TAG = "OfflineScreenshot"

    class Outcome {
        @JvmField var rawText: String = ""
        @JvmField var engineLabel: String = "本地离线识别"
        @JvmField var drafts: MutableList<TransactionDraft> = mutableListOf()
        @JvmField var normalizedTransactions: MutableList<com.example.budgetapp.util.autotrack.NormalizedTransaction> = mutableListOf()
        @JvmField var error: String? = null
        @JvmField var elapsedMs: Long = 0L
    }

    /** 仅取字阶段的结果；供自动记账的 OCR 兜底直接复用。 */
    class TextOutcome {
        @JvmField var rawText: String = ""
        @JvmField var engineLabel: String = "本地离线识别"
        @JvmField var error: String? = null
        @JvmField var elapsedMs: Long = 0L
        @JvmField var overlayFiltered: Boolean = false
        @JvmField var overlayFilteredOutLines: Int = 0
        @JvmField var overlayOverlapMore: Int = 0
        @JvmField var overlayOverlapLess: Int = 0
    }

    /**
     * 仅执行离线取字（PP-OCRv6 Small / ML Kit 兜底），不解析账单。
     *
     * <p>必须在后台线程调用；截图识别与自动记账 OCR 兜底共用这一入口。</p>
     */
    @JvmStatic
    fun extractTextBlocking(context: Context, bitmap: Bitmap): TextOutcome {
        return extractTextBlocking(context, bitmap, null, 0, 0)
    }

    /**
     * 仅执行离线取字（PP-OCRv6 Small 优先，ML Kit 兜底），并按屏幕坐标遮挡区剔除悬浮窗/通知条文字。
     *
     * @param overlayScreenRects 遮挡窗口的屏幕坐标矩形 {left, top, right, bottom}
     * @param screenW 屏幕宽度（px）
     * @param screenH 屏幕高度（px）
     */
    @JvmStatic
    fun extractTextBlocking(context: Context, bitmap: Bitmap,
                            overlayScreenRects: List<IntArray>?,
                            screenW: Int, screenH: Int): TextOutcome {
        val started = System.currentTimeMillis()
        val outcome = TextOutcome()
        try {
            val appContext = context.applicationContext
            val legacy = ScreenshotOcrHelper().extract(appContext, bitmap, overlayScreenRects, screenW, screenH)
            outcome.engineLabel = legacy.engineLabel ?: ScreenshotOcrHelper.ENGINE_MLKIT
            outcome.overlayFiltered = legacy.overlayFiltered
            outcome.overlayFilteredOutLines = legacy.overlayFilteredOutLines
            outcome.overlayOverlapMore = legacy.overlayOverlapMore
            outcome.overlayOverlapLess = legacy.overlayOverlapLess
            val text = legacy.rawText
            outcome.rawText = text.trim()
            if (outcome.rawText.isBlank()) {
                outcome.error = "未能从截图中提取到文字"
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Offline OCR text extraction failed", t)
            outcome.error = "离线识别失败：${t.message ?: t.javaClass.simpleName}"
        } finally {
            outcome.elapsedMs = System.currentTimeMillis() - started
        }
        return outcome
    }

    @JvmStatic
    fun recognizeBlocking(context: Context, bitmap: Bitmap): Outcome {
        val started = System.currentTimeMillis()
        val outcome = Outcome()
        try {
            val appContext = context.applicationContext
            val textOutcome = extractTextBlocking(appContext, bitmap)
            outcome.rawText = textOutcome.rawText
            outcome.engineLabel = textOutcome.engineLabel
            if (com.example.budgetapp.BuildConfig.DEBUG) {
                Log.d(TAG, "OCR[${outcome.engineLabel}]: "
                        + com.example.budgetapp.util.autotrack.LogRedactor.redact(outcome.rawText.replace('\n', '|')))
            }
            if (outcome.rawText.isBlank()) {
                outcome.error = if (textOutcome.error != null && textOutcome.error!!.startsWith("离线识别失败")) {
                    textOutcome.error
                } else {
                    "未能从截图中提取到文字，请换一张更清晰的账单截图重试。"
                }
                return outcome
            }
            val drafts = LocalReceiptParser.parse(appContext, outcome.rawText)
            outcome.drafts = drafts.toMutableList()
            val capturedAt = System.currentTimeMillis()
            outcome.normalizedTransactions = drafts.mapNotNull { draft ->
                com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                    .fromTransactionDraft(draft, "SCREENSHOT", capturedAt)
            }.toMutableList()
            if (drafts.isEmpty()) {
                outcome.error = "已提取文字，但未找到可靠的金额，请确认截图包含支付金额或实付金额。"
            }
            return outcome
        } catch (t: Throwable) {
            Log.e(TAG, "Offline screenshot recognition failed", t)
            outcome.error = "离线识别失败：${t.message ?: t.javaClass.simpleName}"
            return outcome
        } finally {
            outcome.elapsedMs = System.currentTimeMillis() - started
        }
    }

}
