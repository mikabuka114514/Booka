package com.example.budgetapp.automation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.ai.LocalReceiptParser;
import com.example.budgetapp.ai.OfflineScreenshotRecognizer;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.recognition.CategoryTreeMapper;
import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.BookkeepingToastHelper;
import com.example.budgetapp.util.autotrack.AmountRules;
import com.example.budgetapp.util.autotrack.DecisionEngine;
import com.example.budgetapp.util.autotrack.LabelValueExtractor;
import com.example.budgetapp.util.autotrack.MerchantNameFilter;
import com.example.budgetapp.util.autotrack.MerchantRules;
import com.example.budgetapp.util.autotrack.ParsedBill;
import com.example.budgetapp.util.autotrack.NormalizedTransaction;
import com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter;
import com.example.budgetapp.util.autotrack.AutoTrackConfirmItem;
import com.example.budgetapp.util.autotrack.TimeRules;
import com.example.budgetapp.util.autotrack.TransactionContextClassifier;
import com.example.budgetapp.util.autotrack.TransactionFingerprintStore;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 自动记账与用户主动 AI 记账的统一入口。
 *
 * <p>实时自动记账先使用本地规则和解析器，结果进入确认窗；只有用户主动选择 AI 流程的请求才在首轮调用 AI。
 * 自动记账确认窗中的 AI 精确识别由 AutoTrackAiRefiner 在用户点击后单独执行。</p>
 */
public final class AutoAccountingEngine {
    private static final String TAG = "AutoAccounting";
    public static final String SOURCE_ACCESSIBILITY = "accessibility";
    public static final String SOURCE_XIAOAI = "xiaoai";
    public static final String SOURCE_SMS = "sms";
    public static final String SOURCE_SCREENSHOT = "screenshot";
    public static final String SOURCE_SHARED_IMAGE = "shared_image";
    public static final String SOURCE_CAMERA_CAPTURE = "screen_capture";
    public static final String SOURCE_STATEMENT_IMPORT = "statement_import";

    // 快慢队列物理隔离：实时纯文本识别走 REALTIME_EXECUTOR，不被慢图片 OCR / AI 首轮分类占满 worker；
    // 非实时草稿、图片、开启首轮 AI 分类的请求走 BACKGROUND_EXECUTOR。两者均为有界队列 + AbortPolicy，
    // 严禁 CallerRunsPolicy（避免队列满时慢任务回退到无障碍/主线程执行造成卡顿）。
    static final ThreadPoolExecutor REALTIME_EXECUTOR = newBoundedPool(2, 128, "booka-engine-realtime");
    static final ThreadPoolExecutor BACKGROUND_EXECUTOR = newBoundedPool(2, 32, "booka-engine-background");
    // 极轻量回调（inflight 合并通知 / 队列满繁忙通知）专用线程，永不与业务解析争抢 worker。
    private static final ExecutorService CALLBACK_EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "booka-engine-callback");
            t.setDaemon(true);
            return t;
        }
    });
    private static final int MAX_QUEUED_IMAGE_TASKS = 4;
    private static final AtomicInteger QUEUED_IMAGE_TASKS = new AtomicInteger(0);

    private static ThreadPoolExecutor newBoundedPool(int threads, int queueCapacity, final String threadName) {
        return new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<Runnable>(queueCapacity),
                new ThreadFactory() {
                    @Override public Thread newThread(Runnable r) {
                        Thread t = new Thread(r, threadName);
                        t.setDaemon(true);
                        return t;
                    }
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    /** 纯函数：判断是否为可直接走实时池的纯文本实时请求（无图片字节、有文本、非首轮 AI 分类）。 */
    static boolean isPureTextRealtimeRequest(Request req) {
        if (req == null) return false;
        if (req.imageBytes != null && req.imageBytes.length > 0) return false;
        String raw = req.rawText == null ? "" : req.rawText.trim();
        if (raw.isEmpty()) return false;
        if (req.allowAiClassification) return false;
        return req.realtime || (req.normalizedTransaction != null
                && req.normalizedTransaction.requiresRealtimeConfirmation());
    }

    private static boolean hasImagePayload(Request req) {
        return req != null && req.imageBytes != null && req.imageBytes.length > 0;
    }

    /** 纯函数：带图片的待处理任务总数不超过 MAX_QUEUED_IMAGE_TASKS，防大图字节数组在队列里堆积占满内存。 */
    static boolean canAcceptImageTask(boolean hasImage, int queuedImageCount) {
        return !hasImage || queuedImageCount < MAX_QUEUED_IMAGE_TASKS;
    }

    private static boolean tryAcquireImageSlot() {
        while (true) {
            int current = QUEUED_IMAGE_TASKS.get();
            if (!canAcceptImageTask(true, current)) return false;
            if (QUEUED_IMAGE_TASKS.compareAndSet(current, current + 1)) return true;
        }
    }

    private static void releaseImageSlot() {
        int remaining = QUEUED_IMAGE_TASKS.decrementAndGet();
        if (remaining < 0) {
            QUEUED_IMAGE_TASKS.set(0);
        }
    }

    private static void postCallbackSafely(Runnable runnable) {
        try {
            CALLBACK_EXECUTOR.execute(runnable);
        } catch (Throwable rejected) {
            try { runnable.run(); } catch (Throwable ignored) {}
        }
    }

    private static void postBusyFailure(final Callback callback, final String reason) {
        postCallbackSafely(() -> {
            if (callback == null) return;
            List<Result> busy = new ArrayList<>();
            Result r = new Result();
            r.action = "FAILED";
            r.reason = reason;
            busy.add(r);
            try { callback.onFinished(busy); } catch (Throwable ignored) {}
        });
    }
    /**
     * 仅在途（已排队未执行完 / 正在执行）的相同请求去重集合：任务完成即 finally 移除，
     * 绝不使用固定时间窗在出队后拦截随后到达的真实同文本交易。
     */
    private static final java.util.Set<String> INFLIGHT_REQUESTS =
            ConcurrentHashMap.newKeySet();
    private static final int MAX_INFLIGHT_REQUESTS = 512;

    public interface Callback { void onFinished(List<Result> results); }

    /** 入口统一请求。实时自动记账使用本地 OCR/解析；allowAiClassification 仅供用户主动调用 AI 的流程设置。 */
    public static final class Request {
        public String sourceKind = "unknown";
        public String sourceName = "";
        public String packageName = "";
        public String appName = "";
        public String rawText = "";
        public byte[] imageBytes;
        public String imageMime = "image/jpeg";
        /** @deprecated 请优先使用 {@link #normalizedTransaction}。 */
        @Deprecated
        public ParsedBill parsedBill;
        /** Canonical semantic projection; parsedBill remains the compatibility input during migration. */
        public NormalizedTransaction normalizedTransaction;
        public String photoPath = "";
        public String currencySymbol = "¥";
        public long receivedAt = 0L;
        public boolean realtime = true;
        /** 是否允许本次首轮识别调用云端 AI；自动记账来源默认关闭，确认窗 AI 按钮不经过此开关。 */
        public boolean allowAiClassification = false;
        /** 无感 AI 兜底专用：AI 返回空数组或失败时直接静默结束，不再回退 LocalReceiptParser 硬猜低置信草稿。 */
        public boolean skipLocalFallbackWhenAiEmpty = false;
        /** 无感 AI 兜底专用：实时单页最多取焦点单笔交易，禁止一图拆出多笔确认弹窗。 */
        public boolean singleBillOnly = false;
        public boolean affectsAssets = true;
        public boolean showNotification = true;
        public int assetIdHint = -1;
        /** User-owned accessibility rule hints; they never replace amount/status validation. */
        public String fixedCategoryHint = "";
        public String fixedSubCategoryHint = "";
        public String fixedCategorySource = "";
        public int fixedTypeHint = -1;
        public long ledgerId = 0L;
        /** 同一张截图包含多条账单时，禁止复用共享原文提取的订单号/短指纹。 */
        public boolean skipShortFingerprint = false;
        /** 批量条目没有独立订单号证据时，最终确认/保存不写入可能冲突的共享来源指纹。 */
        public boolean disableSourceFingerprint = false;
        /** 当前请求内的条目序号，用于区分同截图中的同额同方向流水。 */
        public int batchIndex = -1;
        /** 快捷截屏瞬间同步采集的主窗口快照（包含同源遮挡框、节点框与时间戳），禁止延迟现抓。 */
        public SelectToSpeakService.PrimaryScreenSnapshot primaryScreenSnapshot;
    }

    public static final class Result {
        public String action = "IGNORED"; // CONFIRM_POPUP / AUTO_POSTED / SKIPPED / IGNORED / DUPLICATE / FAILED
        public double confidence = 0d;
        public String tier = "";
        public String reason = "";
        public String category = "";
        public String subCategory = "";
        public int type = -1;
        public double amount = 0d;
        public String note = "";
        public String summary = "";
        public String merchant = "";
        public long time = 0L;
        public int assetId = 0;
        public String decisionSource = "";
        public List<String> candidates = new ArrayList<>();
        public boolean aiUsed = false;
        public String error = "";
        public Transaction transaction;
        /** 实时入口识别完成后直接弹确认窗时携带的临时条目（仅内存，不落盘）。 */
        public AutoTrackConfirmItem confirmItem;
        public boolean isPosted() { return "AUTO_POSTED".equals(action); }
        public boolean isConfirmPopup() { return "CONFIRM_POPUP".equals(action); }
    }

    static final class LocalRef {
        DecisionEngine.Decision decision;
        TransactionDraft draft;
        long time = -1L;
        boolean dateExplicit = false;
        int timePrecision = TimeRules.PRECISION_NONE;
    }

    static final class Prepared {
        TransactionDraft draft;
        LocalRef local;
        AutoAccountingPolicy.Result policy;
        long time;
        boolean dateExplicit;
        int assetId;
        String note = "";
        String summary = "";
        String merchant = "";
        String paymentInstrument = "";
        String decisionSource = "";
        boolean aiUsed = false;
        NormalizedTransaction normalizedTransaction;
        boolean normalizedProjectionForCurrentDraft = false;
    }

    private AutoAccountingEngine() {}

    /** 同步执行（必须在后台线程调用）：同步路径在执行前认领 inflight，完成后 finally 释放。 */
    public static List<Result> process(Context context, Request request) {
        final String inflightKey = buildInflightKey(request);
        if (!claimInflightRequest(inflightKey)) {
            List<Result> skipped = new ArrayList<>();
            skipped.add(ignored("同一请求正在处理中，已合并在途重复回调"));
            return skipped;
        }
        try {
            return processInternal(context, request);
        } finally {
            releaseInflightRequest(inflightKey);
        }
    }

    /** 内部执行体：由已完成 inflight 认领的 process / processAsync 调用，避免二次 claim 自我拦截。 */
    private static List<Result> processInternal(Context context, Request request) {
        List<Result> results = new ArrayList<>();
        if (context == null || request == null) return results;
        Context app = context.getApplicationContext();
        long now = request.receivedAt > 0L ? request.receivedAt : System.currentTimeMillis();
        Request req = request;
        ensureNormalized(req, now);
        String raw = req.rawText == null ? "" : req.rawText.trim();
        LocalRef local = buildLocalRef(app, req.normalizedTransaction, req.parsedBill, raw, now);
        applyFixedRuleHints(req, local);

        List<TransactionDraft> aiDrafts = null;
        boolean aiUsed = false;
        String aiError = "";

        if (req.imageBytes != null && req.imageBytes.length > 0) {
            if (req.allowAiClassification) {
                AutoAccountingClassifier.Classification vision =
                        AutoAccountingClassifier.classifyImage(
                                app, req.imageBytes, req.imageMime, req.appName, req.singleBillOnly);
                if (vision.aiUsed && !vision.drafts.isEmpty()) {
                    aiDrafts = vision.drafts;
                    aiUsed = true;
                } else if (!TextUtils.isEmpty(vision.error)) {
                    aiError = vision.error;
                }
                if (req.skipLocalFallbackWhenAiEmpty && !aiUsed) {
                    Result r = ignored(TextUtils.isEmpty(aiError)
                            ? "无感 AI 未识别到有效账单，已静默结束" : aiError);
                    results.add(r);
                    return results;
                }
            }
            if (raw.isEmpty() && (!aiUsed || !AutoAccountingClassifier.isTextAiReady(app))) {
                Bitmap bmp = null;
                try {
                    bmp = BitmapFactory.decodeByteArray(req.imageBytes, 0, req.imageBytes.length);
                    if (bmp != null) {
                        List<int[]> overlayRects = null;
                        List<com.example.budgetapp.ai.OcrNodeFusionHelper.NodeTextBox> nodeBoxes = null;
                        String snapshotState = "无快照仅OCR";
                        int screenW = 0;
                        int screenH = 0;
                        if (SOURCE_CAMERA_CAPTURE.equals(req.sourceKind)) {
                            // 仅使用截屏瞬间同步采集的同帧主窗口快照；禁止延迟现抓节点，避免切页串字误触发。
                            SelectToSpeakService.PrimaryScreenSnapshot snap = req.primaryScreenSnapshot;
                            if (snap != null) {
                                overlayRects = snap.overlayRects;
                                long ageMs = System.currentTimeMillis() - snap.capturedAtMs;
                                if (snap.sensitiveBlocked) {
                                    snapshotState = "敏感页已禁用节点校对";
                                } else if (ageMs >= 0L && ageMs <= MAX_NODE_SNAPSHOT_AGE_MS) {
                                    nodeBoxes = snap.nodeTextBoxes;
                                    snapshotState = "同帧(" + ageMs + "ms)";
                                } else {
                                    snapshotState = "已过期丢弃(" + ageMs + "ms)";
                                }
                            } else {
                                overlayRects = SelectToSpeakService.getCurrentScreenOverlayRects();
                            }
                            int[] realSize = getRealScreenSize(app, bmp.getWidth(), bmp.getHeight());
                            screenW = realSize[0];
                            screenH = realSize[1];
                        }
                        OfflineScreenshotRecognizer.TextOutcome ocr =
                                OfflineScreenshotRecognizer.extractTextBlocking(app, bmp,
                                        overlayRects, screenW, screenH, nodeBoxes);
                        raw = ocr.rawText == null ? "" : ocr.rawText.trim();
                        if (TextUtils.isEmpty(raw) && !TextUtils.isEmpty(ocr.error)) aiError = ocr.error;
                        if (SOURCE_CAMERA_CAPTURE.equals(req.sourceKind)) {
                            log(app, "快捷截屏 OCR 取字[" + ocr.engineLabel + "]：遮挡过滤="
                                    + (ocr.overlayFiltered ? "生效" : "未生效")
                                    + "，剔除行数=" + ocr.overlayFilteredOutLines
                                    + "，校对=" + ocr.fusionKeptNodes
                                    + "，冲突拒收=" + ocr.fusionRejectedConflict
                                    + "，孤立跳过=" + ocr.fusionRejectedOrphan
                                    + "，过大框=" + ocr.fusionRejectedOversized
                                    + "，低对比度=" + ocr.fusionRejectedLowContrast
                                    + "，快照=" + snapshotState
                                    + "，剩余字符=" + raw.length());
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "OCR failed", t);
                } finally {
                    if (bmp != null) { try { bmp.recycle(); } catch (Throwable ignored) {} }
                }
            }
            if (local == null && !raw.isEmpty()) {
                local = buildLocalRef(app, null, null, raw, now);
                applyFixedRuleHints(req, local);
            }
            if (req.allowAiClassification && !aiUsed && !raw.isEmpty()) {
                String localMerchant = local != null && local.decision != null ? local.decision.merchant : "";
                int localType = local != null && local.decision != null ? local.decision.type : -1;
                AutoAccountingClassifier.Classification textAi =
                        AutoAccountingClassifier.classifyText(app, raw, req.appName, localMerchant, localType,
                                buildLocalHint(local));
                if (textAi.aiUsed && !textAi.drafts.isEmpty()) {
                    aiDrafts = textAi.drafts;
                    aiUsed = true;
                } else if (!TextUtils.isEmpty(textAi.error)) {
                    aiError = textAi.error;
                }
            }
        } else {
            String canonicalMerchant = canonicalMerchantName(req);
            String canonicalRemark = canonicalRemark(req);
            double canonicalAmount = canonicalSuggestedAmount(req);
            long canonicalTime = canonicalTimeMillis(req);
            int canonicalType = canonicalTxType(req);
            if (raw.isEmpty() && req.normalizedTransaction != null) {
                raw = ((canonicalMerchant == null ? "" : canonicalMerchant) + "\n"
                        + (canonicalRemark == null ? "" : canonicalRemark)).trim();
            }
            if (raw.isEmpty() && req.normalizedTransaction == null && req.parsedBill == null) {
                Result r = ignored("没有可识别的凭证内容");
                results.add(r);
                return results;
            }
            // 前置屏蔽：在调用云端 AI 之前先拦掉本地绝对屏蔽词，避免白等网络与浪费 Token
            boolean isCloudAiSource = "cloud_ai".equals(req.sourceKind);
            if (!isCloudAiSource && local != null && local.decision != null && local.decision.blocked) {
                Result r = ignored("命中屏蔽规则");
                results.add(r);
                return results;
            }
            if (req.allowAiClassification && !raw.isEmpty()) {
                String knownMerchant = canonicalMerchant;
                int knownType = canonicalType;
                if (local != null && local.decision != null) {
                    if (TextUtils.isEmpty(knownMerchant)) knownMerchant = local.decision.merchant;
                    if (knownType != 0 && knownType != 1 && knownType != 2) knownType = local.decision.type;
                }
                String aiInput = raw;
                // 结构化账单只发核心字段给 ModelScope，大幅减少输入 Token、加快首字与返回速度
                if (canonicalAmount > 0) {
                    StringBuilder compact = new StringBuilder();
                    compact.append("金额: ").append(String.format(Locale.CHINA, "%.2f", canonicalAmount));
                    if (knownType == 0) compact.append(" (支出)");
                    else if (knownType == 1) compact.append(" (收入)");
                    else if (knownType == 2) compact.append(" (转账)");
                    if (!TextUtils.isEmpty(knownMerchant)) compact.append("\n商户: ").append(knownMerchant.trim());
                    if (!TextUtils.isEmpty(canonicalRemark)) {
                        String rem = canonicalRemark.trim();
                        if (rem.length() > 120) rem = rem.substring(0, 120);
                        compact.append("\n备注: ").append(rem);
                    }
                    if (canonicalTime > 0) {
                        compact.append("\n时间: ").append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                                .format(new java.util.Date(canonicalTime)));
                    }
                    aiInput = compact.toString();
                }
                AutoAccountingClassifier.Classification textAi =
                        AutoAccountingClassifier.classifyText(app, aiInput, req.appName, knownMerchant, knownType,
                                buildLocalHint(local));
                if (textAi.aiUsed && !textAi.drafts.isEmpty()) {
                    aiDrafts = textAi.drafts;
                    aiUsed = true;
                } else if (!TextUtils.isEmpty(textAi.error)) {
                    aiError = textAi.error;
                }
            }
        }

        boolean imageMulti = req.imageBytes != null && req.imageBytes.length > 0 && !req.singleBillOnly;
        if (aiUsed && aiDrafts != null && !aiDrafts.isEmpty()) {
            List<TransactionDraft> chosen = imageMulti ? aiDrafts : Collections.singletonList(
                    pickMatchingDraft(aiDrafts, local, req));
            if (chosen.size() > 1) {
                req.skipShortFingerprint = true;
                req.disableSourceFingerprint = true;
            }
            int batchIndex = 0;
            for (TransactionDraft d : chosen) {
                if (d == null) continue;
                req.batchIndex = chosen.size() > 1 ? batchIndex++ : -1;
                results.add(processOne(app, req, d, local, raw, aiUsed, now));
            }
        } else {
            // AI 不可用/失败：保留离线解析结果，但只能靠本地强证据自动入账；普通规则留给用户确认。
            List<TransactionDraft> fallbackDrafts = new ArrayList<>();
            if (local != null && local.draft != null) fallbackDrafts.add(local.draft);
            if (fallbackDrafts.isEmpty() && !raw.isEmpty()) {
                try {
                    fallbackDrafts.addAll(LocalReceiptParser.parse(app, raw));
                } catch (Throwable ignored) {
                }
            }
            if (fallbackDrafts.isEmpty()) {
                Result r = ignored(TextUtils.isEmpty(aiError) ? "未识别到有效账单" : aiError);
                results.add(r);
                return results;
            }
            List<TransactionDraft> chosenFallbacks = imageMulti
                    ? fallbackDrafts : fallbackDrafts.subList(0, 1);
            if (chosenFallbacks.size() > 1) {
                req.skipShortFingerprint = true;
                req.disableSourceFingerprint = true;
            }
            int batchIndex = 0;
            for (TransactionDraft d : chosenFallbacks) {
                req.batchIndex = chosenFallbacks.size() > 1 ? batchIndex++ : -1;
                results.add(processOne(app, req, d, local, raw, false, now));
            }
        }
        return results;
    }

    public static void processAsync(Context context, Request request, Callback callback) {
        final Context app = context == null ? null : context.getApplicationContext();
        final String inflightKey = buildInflightKey(request);
        // 入队前（投递线程）做在途去重：只有同 key 请求仍在排队或执行中才合并；
        // 一旦前一任务完成并释放 inflight，后续真实同文本交易立即放行，绝不在出队后按时间窗误杀。
        if (!claimInflightRequest(inflightKey)) {
            postCallbackSafely(() -> {
                if (callback != null) {
                    List<Result> skipped = new ArrayList<>();
                    skipped.add(ignored("同一请求正在处理中，已合并在途重复回调"));
                    try { callback.onFinished(skipped); } catch (Throwable ignored) {}
                }
            });
            return;
        }
        final boolean hasImage = hasImagePayload(request);
        // 带图请求先检查图片任务配额（最多 4 个待处理带图任务）：满额立即释放 inflight 并回调繁忙，不占队列也不漏释放占位。
        if (hasImage && !tryAcquireImageSlot()) {
            releaseInflightRequest(inflightKey);
            postBusyFailure(callback, "图片识别任务繁忙，请稍后重试");
            return;
        }
        final ThreadPoolExecutor targetExecutor = isPureTextRealtimeRequest(request)
                ? REALTIME_EXECUTOR : BACKGROUND_EXECUTOR;
        try {
            targetExecutor.execute(() -> {
                List<Result> results;
                try {
                    results = processInternal(app, request);
                } catch (Throwable t) {
                    Log.e(TAG, "processAsync failed", t);
                    results = new ArrayList<>();
                    Result r = new Result();
                    r.action = "FAILED";
                    r.reason = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                    results.add(r);
                } finally {
                    if (hasImage) releaseImageSlot();
                    releaseInflightRequest(inflightKey);
                }
                if (callback != null) {
                    try { callback.onFinished(results); } catch (Throwable ignored) {}
                }
            });
        } catch (RejectedExecutionException rejected) {
            // 队列满时绝不回退到调用方（可能主线程）执行；务必释放 inflight 与图片占位，否则后续同 key 会被永久误合并。
            if (hasImage) releaseImageSlot();
            releaseInflightRequest(inflightKey);
            Log.w(TAG, "engine pool queue saturated, task rejected without CallerRuns");
            postBusyFailure(callback, "自动记账任务繁忙，请稍后重试");
        }
    }

    /**
     * 处理已经由 AiAccountingClient / 离线解析器生成的草稿（AI 对话文本、相册图片、语音转写等）。
     * 仍然走同一套分类树校验、交叉校验与置信度闸门，不再把草稿交给用户逐张点保存。
     */
    public static List<Result> processDrafts(Context context, Request request, List<TransactionDraft> drafts) {
        List<Result> results = new ArrayList<>();
        if (context == null || drafts == null || drafts.isEmpty()) return results;
        Context app = context.getApplicationContext();
        long now = request != null && request.receivedAt > 0L ? request.receivedAt : System.currentTimeMillis();
        String raw = request != null && request.rawText != null ? request.rawText : "";
        ensureNormalized(request, now);
        Request activeRequest = request == null ? new Request() : request;
        if (drafts.size() > 1) {
            // One request-level normalized object and one source text cannot identify every
            // item. Disable shared-source fingerprints and keep each item index distinct.
            activeRequest.skipShortFingerprint = true;
            activeRequest.disableSourceFingerprint = true;
        }
        int batchIndex = 0;
        for (TransactionDraft d : drafts) {
            if (d == null) continue;
            activeRequest.batchIndex = drafts.size() > 1 ? batchIndex++ : -1;
            boolean aiUsed = d.aiGenerated;
            LocalRef local = null;
            if (!aiUsed || d.userRuleApplied) local = localFromDraft(d);
            if (aiUsed) AutoAccountingClassifier.prepareDraft(app, d, -1);
            results.add(processOne(app, activeRequest, d, local, raw, aiUsed, now));
        }
        return results;
    }

    public static void processDraftsAsync(Context context, Request request,
                                          List<TransactionDraft> drafts, Callback callback) {
        final Context app = context == null ? null : context.getApplicationContext();
        final List<TransactionDraft> snapshot = drafts == null ? new ArrayList<>() : new ArrayList<>(drafts);
        try {
            BACKGROUND_EXECUTOR.execute(() -> {
                List<Result> results;
                try {
                    results = processDrafts(app, request, snapshot);
                } catch (Throwable t) {
                    Log.e(TAG, "processDraftsAsync failed", t);
                    results = new ArrayList<>();
                }
                if (callback != null) {
                    try { callback.onFinished(results); } catch (Throwable ignored) {}
                }
            });
        } catch (RejectedExecutionException rejected) {
            Log.w(TAG, "background pool queue saturated, processDraftsAsync rejected");
            postBusyFailure(callback, "草稿处理任务繁忙，请稍后重试");
        }
    }

    private static LocalRef localFromDraft(TransactionDraft d) {
        LocalRef ref = new LocalRef();
        DecisionEngine.Decision dec = new DecisionEngine.Decision();
        dec.amount = d.amount;
        dec.type = d.type;
        dec.category = d.category == null ? "" : d.category;
        dec.subCategory = d.subCategory == null ? "" : d.subCategory;
        dec.merchant = d.merchant == null ? "" : d.merchant;
        dec.remark = d.summary == null ? "" : d.summary;
        dec.time = d.date;
        dec.assetId = d.assetId;
        dec.excludeFromStats = d.excludeFromStats;
        dec.excludeFromBudget = d.excludeFromBudget;
        dec.specialTag = d.specialTag == null ? "" : d.specialTag;
        dec.confidence = d.userRuleApplied ? 0.95d : d.confidence;
        dec.decisionSource = d.userRuleApplied ? "用户分类规则"
                : (!TextUtils.isEmpty(d.decisionSource) ? d.decisionSource : "本地识别");
        ref.decision = dec;
        ref.draft = d;
        ref.time = d.date;
        ref.dateExplicit = d.dateExplicit;
        ref.timePrecision = d.dateExplicit ? TimeRules.PRECISION_MINUTE : TimeRules.PRECISION_NONE;
        return ref;
    }

    private static Result processOne(Context app, Request req, TransactionDraft d,
                                     LocalRef local, String raw, boolean aiUsed, long now) {
        Prepared p = prepare(app, req, d, local, aiUsed, now, raw);
        Result result = toResult(p);
        if (p == null || p.policy == null) {
            result.action = "IGNORED";
            return result;
        }
        if (p.policy.action == AutoAccountingPolicy.Action.IGNORE) {
            result.action = "IGNORED";
            result.reason = p.policy.reason;
            return result;
        }
        if (p.normalizedTransaction != null
                && p.normalizedTransaction.blocksConfirmationByStatus()) {
            result.action = "IGNORED";
            result.reason = "交易状态未完成或已失败，已阻止生成确认弹窗";
            log(app, (req.sourceName == null ? "" : req.sourceName) + " 跳过："
                    + result.reason + " / " + p.normalizedTransaction.status);
            return result;
        }

        int precision = local != null && local.dateExplicit
                ? local.timePrecision : normalizedTimePrecision(p.normalizedTransaction);
        if (precision == TimeRules.PRECISION_NONE && p.dateExplicit) {
            precision = TimeRules.PRECISION_MINUTE;
        }
        double fingerprintAmount = p.draft.amount;
        boolean sharedProjectionAcrossBatch = req.skipShortFingerprint
                && !p.normalizedProjectionForCurrentDraft;
        if (p.normalizedTransaction != null && !sharedProjectionAcrossBatch) {
            NormalizedTransaction.Money canonicalSettlement =
                    p.normalizedTransaction.suggestedSettlementAmount();
            if (canonicalSettlement != null && canonicalSettlement.getMinorUnits() > 0L) {
                try {
                    fingerprintAmount = Double.parseDouble(canonicalSettlement.toMajorString());
                } catch (RuntimeException ignored) {
                }
            }
        }
        String normalizedOrderId = resolvedOrderId(p);
        String normalizedTransactionId = resolvedTransactionId(p);
        boolean hasPerItemIdentity = !TextUtils.isEmpty(normalizedOrderId)
                || !TextUtils.isEmpty(normalizedTransactionId);
        TransactionFingerprintStore.Fingerprint fp;
        if (req.disableSourceFingerprint && !hasPerItemIdentity) {
            // The raw page belongs to the whole batch. Without a per-item ID, using its text
            // would assign the same order key to every sibling transaction.
            fp = new TransactionFingerprintStore.Fingerprint("", "", "", "");
        } else if (hasPerItemIdentity) {
            String fpAccount = p.assetId > 0 ? "" : (p.paymentInstrument == null ? "" : p.paymentInstrument);
            fp = TransactionFingerprintStore.buildWithIdentifiers(
                    fingerprintAmount, p.draft.type, p.merchant, p.summary, fpAccount, p.assetId,
                    p.time, precision, normalizedOrderId, normalizedTransactionId,
                    req.currencySymbol, req.packageName == null ? "" : req.packageName);
            if (req.skipShortFingerprint) {
                fp = new TransactionFingerprintStore.Fingerprint(
                        fp.exactKeySpec(), "", fp.orderId, fp.counterparty);
            }
        } else {
            String fpAccount = p.assetId > 0 ? "" : (p.paymentInstrument == null ? "" : p.paymentInstrument);
            fp = TransactionFingerprintStore.buildWithIdentifiers(
                    fingerprintAmount, p.draft.type, p.merchant, p.summary, fpAccount, p.assetId,
                    p.time, precision,
                    TransactionFingerprintStore.extractOrderId(raw),
                    TransactionFingerprintStore.extractTransactionId(raw),
                    req.currencySymbol, req.packageName == null ? "" : req.packageName);
            if (req.skipShortFingerprint) {
                fp = new TransactionFingerprintStore.Fingerprint(
                        fp.exactKeySpec(), "", fp.orderId, fp.counterparty);
            }
        }
        long fpNow = System.currentTimeMillis();
        // A successful transaction writes its Room fingerprint in the same database commit.
        // Check this durable ledger before the preference reservation so a process death between
        // Room commit and the legacy preference mirror cannot reopen the same payment.
        try {
            if (TransactionFingerprintStore.isPersistedDuplicate(app, fp, fpNow)) {
                result.action = "DUPLICATE";
                result.reason = "该交易已在数据库中确认入账，已跳过重复候选";
                return result;
            }
        } catch (Throwable fingerprintReadError) {
            Log.w(TAG, "Room fingerprint lookup failed; continue with legacy reservation", fingerprintReadError);
        }
        // 产品规则：自动识别（实时入口：无障碍/截图/短信/小爱等）只负责给出建议，
        // 一律弹出确认窗由用户决定是否入账，绝不静默落库；用户显式导入/对话的高置信草稿按原策略写入账本，
        // 需要人工确认但不属于实时弹窗的结果直接跳过，不再进入任何待确认队列。
        // An unknown/live normalized source fails safe to confirmation even if a legacy caller
        // accidentally clears req.realtime. Only explicit statement/manual workflows may opt out.
        boolean realtimeConfirm = req.realtime || (p.normalizedTransaction != null
                && p.normalizedTransaction.requiresRealtimeConfirmation());
        if (p.policy.action == AutoAccountingPolicy.Action.PENDING
                || (realtimeConfirm && p.policy.action == AutoAccountingPolicy.Action.AUTO_POST)) {
            // 弹确认窗或跳过的分支绝不落库：不在此处 reserve() 写 SP 预留再立刻 release() 删除，
            // 消除每次弹窗两次 SP 写锁与 JSON 序列化空转。已入账账单的拦截由上方只读
            // isPersistedDuplicate(Room 指纹) 负责；在途并发由 INFLIGHT_REQUESTS 与确认窗 bizKey 队列去重负责。
            boolean invalidA11yAmount = SOURCE_ACCESSIBILITY.equals(req.sourceKind)
                    && (p.draft.amount <= 0d || Double.isNaN(p.draft.amount) || Double.isInfinite(p.draft.amount));
            if (realtimeConfirm && !invalidA11yAmount) {
                AutoTrackConfirmItem item = buildConfirmItem(app, req, p, raw);
                result.amount = item.amount;
                result.action = "CONFIRM_POPUP";
                result.confirmItem = item;
                result.reason = p.policy.action == AutoAccountingPolicy.Action.AUTO_POST
                        ? "识别完成，等待确认入账" : p.policy.reason;
                log(app, (req.sourceName == null ? "" : req.sourceName) + " 弹窗确认："
                        + String.format(Locale.CHINA, "%.2f", p.draft.amount) + " 元 / "
                        + p.draft.category + " / 置信度 " + String.format(Locale.CHINA, "%.2f", p.policy.confidence)
                        + " / " + result.reason);
                return result;
            }
            result.action = "SKIPPED";
            result.reason = p.policy.reason;
            log(app, (req.sourceName == null ? "" : req.sourceName) + " 跳过："
                    + String.format(Locale.CHINA, "%.2f", p.draft.amount) + " 元 / "
                    + p.draft.category + " / 置信度 " + String.format(Locale.CHINA, "%.2f", p.policy.confidence)
                    + " / " + p.policy.reason);
            return result;
        }

        // 仅真正执行非实时自动落库的路径才申请 SP 指纹预留，防并发导入/自动落库双写。
        boolean reserved = false;
        try {
            if (fp.isUsable()) {
                if (!TransactionFingerprintStore.reserve(app, fp, fpNow)) {
                    result.action = "DUPLICATE";
                    result.reason = "重复账单，已跳过";
                    return result;
                }
                reserved = true;
            }
        } catch (Throwable ignored) {
        }

        // 非实时入口（显式导入/对话草稿）的高置信入账。
        try {
            Transaction tx = SelectToSpeakService.persistTransactionSync(
                    app, p.draft.amount, p.draft.type, p.draft.category, p.draft.subCategory,
                    p.note, p.summary, p.assetId, req.currencySymbol == null ? "¥" : req.currencySymbol,
                    req.photoPath == null ? "" : req.photoPath, p.time, null, -1,
                    p.draft.excludeFromBudget, p.draft.ledgerId > 0L ? p.draft.ledgerId : req.ledgerId, -1, p.draft.category, p.draft.subCategory,
                    p.draft.excludeFromStats, "", false, false, fp);
            if (tx == null) throw new IllegalStateException("账单未写入数据库");
            com.example.budgetapp.metrics.AutoTrackAccuracyMetrics.recordUnreviewedAutoPost(app);
            result.transaction = tx;
            result.action = "AUTO_POSTED";
            try { TransactionFingerprintStore.record(app, fp, System.currentTimeMillis()); } catch (Throwable ignored) {}
            if (req.showNotification) {
                try {
                    BookkeepingToastHelper.show(app, "自动记账", p.draft.type, p.draft.amount,
                            p.draft.category, p.draft.subCategory, p.note);
                } catch (Throwable ignored) {}
            }
            log(app, (req.sourceName == null ? "" : req.sourceName) + " 自动入账："
                    + p.draft.amount + " 元 / " + p.draft.category
                    + (TextUtils.isEmpty(p.draft.subCategory) ? "" : "/" + p.draft.subCategory)
                    + " / 置信度 " + String.format(Locale.CHINA, "%.2f", p.policy.confidence));
            return result;
        } catch (com.example.budgetapp.util.autotrack.DuplicateFingerprintException duplicate) {
            releaseQuietly(app, fp, fpNow, reserved);
            result.action = "DUPLICATE";
            result.reason = "交易已由其他通道在数据库事务中提交，已跳过重复入账";
            log(app, (req.sourceName == null ? "" : req.sourceName) + " 跳过并发重复交易");
            return result;
        } catch (Throwable t) {
            Log.e(TAG, "auto post failed, skip instead", t);
            releaseQuietly(app, fp, fpNow, reserved);
            result.action = "FAILED";
            result.reason = "自动入账失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            result.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            log(app, (req.sourceName == null ? "" : req.sourceName) + " " + result.reason);
            return result;
        }
    }

    /** 统一校验与门控，供单条处理和批量导入复用。 */
    static Prepared prepare(Context app, Request req, TransactionDraft d, LocalRef local,
                            boolean aiUsed, long now, String raw) {
        Prepared p = new Prepared();
        p.local = local;
        p.aiUsed = aiUsed;
        p.normalizedTransaction = req == null ? null : req.normalizedTransaction;
        if (d == null) return p;
        if (aiUsed) AutoAccountingClassifier.prepareDraft(app, d, local != null && local.decision != null ? local.decision.type : -1);
        TransactionDraft out = d;
        if (!aiUsed) {
            out = d;
        }
        // A single screenshot/ParsedBill may expand into multiple AI drafts. Re-project the
        // semantic envelope from each draft's own fields and documentStatus; never let the
        // first transaction's direction, merchant, time or terminal state leak into siblings.
        if (req != null && req.skipShortFingerprint) {
            String statusEvidence = statusEvidenceForDraft(out.documentStatus);
            long draftTime = out.dateExplicit && out.date > 0L ? out.date : -1L;
            int draftTimePrecision = draftTime > 0L
                    ? TimeRules.PRECISION_MINUTE : TimeRules.PRECISION_NONE;
            String sourceLabel = !isBlank(req.sourceName) ? req.sourceName : req.appName;
            p.normalizedTransaction = NormalizedTransactionAdapter.fromRecognizedFields(
                    out.amount,
                    out.type,
                    out.merchant,
                    out.summary,
                    draftTime,
                    draftTimePrecision,
                    statusEvidence,
                    req.sourceKind,
                    req.packageName,
                    sourceLabel,
                    now,
                    out.orderId,
                    out.transactionId);
            p.normalizedProjectionForCurrentDraft = true;
        }
        // Keep stronger source-extracted identifiers, but fill omissions from this individual
        // OCR/AI draft. Never promote an entire batch's shared raw text into every item's ID.
        if (p.normalizedTransaction != null
                && (!TextUtils.isEmpty(out.orderId) || !TextUtils.isEmpty(out.transactionId))) {
            p.normalizedTransaction = NormalizedTransactionAdapter.withIdentifiers(
                    p.normalizedTransaction, out.orderId, out.transactionId);
        }

        // Canonical direction is the transaction-type authority. A user-owned rule hint may
        // override it, but legacy draft parsing may not silently flip a structured channel event.
        int normalizedType = normalizedType(p.normalizedTransaction);
        if (normalizedType >= 0) out.type = normalizedType;
        if (req != null && req.fixedTypeHint >= 0 && req.fixedTypeHint <= 2) {
            out.type = req.fixedTypeHint;
            out.userRuleApplied = true;
        }
        if (req != null && !TextUtils.isEmpty(req.fixedCategoryHint)) {
            out.category = req.fixedCategoryHint.trim();
            out.subCategory = req.fixedSubCategoryHint == null ? "" : req.fixedSubCategoryHint.trim();
            out.userRuleApplied = true;
            out.categoryFallback = false;
            out.confidence = Math.max(out.confidence, 0.95d);
            out.decisionSource = TextUtils.isEmpty(req.fixedCategorySource)
                    ? "用户分类规则" : req.fixedCategorySource;
        }
        // 过滤 UI 标签（如「支付时间」）和订单号/单号噪声，避免污染确认窗标题和备注。
        out.merchant = sanitizeTitle(out.merchant);
        out.note = sanitizeTitle(out.note);
        out.summary = sanitizeTitle(out.summary);
        // 用本地字段补齐 AI 遗漏或被过滤掉的商户/摘要，但不覆盖 AI 已明确给出的有效值。
        if (local != null && local.decision != null) {
            if (isBlank(out.merchant)) {
                out.merchant = sanitizeTitle(local.decision.merchant);
            }
        }
        if (isBlank(out.merchant) && p.normalizedTransaction != null
                && p.normalizedTransaction.merchant != null) {
            String canonicalCounterparty = p.normalizedTransaction.merchant.counterpartyName;
            if (isBlank(canonicalCounterparty)) {
                canonicalCounterparty = p.normalizedTransaction.merchant.displayName;
            }
            out.merchant = sanitizeTitle(canonicalCounterparty);
        }
        if (isBlank(out.merchant) && req.parsedBill != null && !req.skipShortFingerprint) {
            out.merchant = sanitizeTitle(req.parsedBill.merchant);
        }
        if (isBlank(out.merchant) && !isBlank(out.note)) out.merchant = out.note;
        if (isBlank(out.summary) && p.normalizedTransaction != null
                && p.normalizedTransaction.merchant != null) {
            out.summary = sanitizeTitle(p.normalizedTransaction.merchant.productTitle);
        }
        if (isBlank(out.note)) out.note = !isBlank(out.merchant) ? out.merchant : out.summary;
        if (isBlank(out.summary) && local != null && local.draft != null) {
            out.summary = sanitizeTitle(local.draft.summary);
        }

        boolean localExplicit = local != null && local.dateExplicit;
        boolean aiExplicit = aiUsed && out.dateExplicit && out.date > 0L;
        boolean normalizedTimeExplicit = p.normalizedTransaction != null
                && p.normalizedTransaction.transactionTime != null
                && p.normalizedTransaction.transactionTime.isExplicit();
        p.dateExplicit = aiExplicit || localExplicit || normalizedTimeExplicit;
        p.time = aiExplicit ? out.date
                : (localExplicit ? local.time
                : (normalizedTimeExplicit ? p.normalizedTransaction.transactionTime.epochMillis : now));
        if (p.time <= 0L) p.time = now;

        // Create per-draft semantic projection before policy evaluation so OCR/AI evidence
        // participates in the same conflict and confidence gate as channel ParsedBill inputs.
        if (p.normalizedTransaction == null) {
            String label = !isBlank(req.sourceName) ? req.sourceName : req.appName;
            p.normalizedTransaction = NormalizedTransactionAdapter.fromRecognizedFields(
                    out.amount,
                    out.type,
                    out.merchant,
                    out.summary,
                    p.time,
                    out.dateExplicit ? TimeRules.PRECISION_MINUTE : TimeRules.PRECISION_NONE,
                    raw,
                    req.sourceKind,
                    req.packageName,
                    label,
                    now,
                    out.orderId,
                    out.transactionId);
            p.normalizedProjectionForCurrentDraft = true;
        }

        boolean amountConflict = false;
        boolean dateConflict = false;
        if (local != null && local.decision != null && local.decision.amount > 0d) {
            amountConflict = Math.abs(local.decision.amount - out.amount) > 0.011d;
        }
        boolean sharedNormalizedProjection = req.skipShortFingerprint
                && !p.normalizedProjectionForCurrentDraft;
        if (p.normalizedTransaction != null && !sharedNormalizedProjection) {
            NormalizedTransaction.AmountBreakdown normalizedAmounts = p.normalizedTransaction.amounts;
            amountConflict = amountConflict || normalizedAmounts.conflict;
            NormalizedTransaction.Money normalizedAmount =
                    p.normalizedTransaction.suggestedSettlementAmount();
            if (normalizedAmount != null) {
                try {
                    double resolvedAmount = Double.parseDouble(normalizedAmount.toMajorString());
                    amountConflict = amountConflict || Math.abs(resolvedAmount - out.amount) > 0.005d;
                } catch (RuntimeException ignored) {
                    amountConflict = true;
                }
            } else {
                // A legacy positive number is not enough when the semantic model has no
                // settlement amount (e.g. only amount-due/original-price/discount evidence).
                amountConflict = true;
            }
        }
        if (localExplicit && aiExplicit && Math.abs(local.time - out.date) > 24L * 60L * 60L * 1000L) {
            dateConflict = true;
        }

        int type = out.type;
        String category = trim(out.category);
        String subCategory = trim(out.subCategory);
        Map<String, List<String>> tree = null;
        boolean categoryValid = false;
        if (type == 2 || (out.isTransfer && "内部转账".equals(category))) {
            categoryValid = true;
        } else if (type == 0 || type == 1) {
            try {
                tree = DefaultCategoryRules.buildActiveTree(app, type);
                categoryValid = AutoAccountingClassifier.isCategoryInTree(tree, category);
                if (!categoryValid && tree != null && !tree.isEmpty()) {
                    String[] mapped = CategoryTreeMapper.map(type, category, subCategory, tree);
                    if (mapped != null && mapped.length >= 2
                            && AutoAccountingClassifier.isCategoryInTree(tree, mapped[0])) {
                        category = mapped[0];
                        subCategory = mapped[1] == null ? "" : mapped[1].trim();
                        out.category = category;
                        out.subCategory = subCategory;
                        categoryValid = true;
                    } else {
                        String[] fb = DecisionEngine.chooseFallbackCategory(type, tree);
                        if (fb != null && fb.length >= 1
                                && AutoAccountingClassifier.isCategoryInTree(tree, fb[0])) {
                            category = fb[0];
                            subCategory = fb.length >= 2 && fb[1] != null ? fb[1].trim() : "";
                            out.category = category;
                            out.subCategory = subCategory;
                            out.categoryFallback = true;
                            categoryValid = true;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        boolean fallback = out.categoryFallback || (type != 2 && AutoAccountingClassifier.isFallbackBucket(app, type, category, subCategory));
        boolean specialFlow = type == 2 || out.isTransfer || out.refundInflow || out.excludeFromStats || out.excludeFromBudget
                || (local != null && local.decision != null && (local.decision.excludeFromStats
                || local.decision.excludeFromBudget || local.decision.refundInflow
                || !TextUtils.isEmpty(local.decision.specialTag)));
        boolean dateInvalid = p.dateExplicit && (p.time > now + 24L * 60L * 60L * 1000L
                || p.time < 946684800000L); // 2000-01-01
        boolean realtimeStale = req.realtime && p.dateExplicit
                && (localExplicit ? local.timePrecision >= TimeRules.PRECISION_MINUTE : true)
                && DecisionEngine.isStaleBill(p.time, now, true);

        boolean isCloudAiSource = "cloud_ai".equals(req.sourceKind);
        AutoAccountingPolicy.Input in = new AutoAccountingPolicy.Input();
        in.blocked = !isCloudAiSource && local != null && local.decision != null && local.decision.blocked;
        in.aiUsed = aiUsed;
        in.aiSkipped = !aiUsed && !req.allowAiClassification;
        in.aiConfidence = out.confidence;
        in.aiType = type;
        in.aiCategory = category;
        in.aiSubCategory = subCategory;
        in.categoryValid = categoryValid;
        in.dateExplicit = p.dateExplicit;
        in.dateInvalid = dateInvalid;
        in.merchantPresent = !TextUtils.isEmpty(trim(out.merchant));
        in.summaryPresent = !TextUtils.isEmpty(trim(out.summary));
        in.amountConflict = amountConflict;
        in.dateConflict = dateConflict;
        in.fallbackCategory = fallback;
        in.specialFlow = specialFlow;
        in.realtimeStale = !isCloudAiSource && realtimeStale;
        in.amount = out.amount;
        in.localConfidence = local != null && local.decision != null ? local.decision.confidence
                : (local != null && local.draft != null ? local.draft.confidence : 0d);
        in.localType = local != null && local.decision != null ? local.decision.type : -1;
        in.localCategory = local != null && local.decision != null ? trim(local.decision.category) : "";
        in.localSubCategory = local != null && local.decision != null ? trim(local.decision.subCategory) : "";
        in.localSource = local != null && local.decision != null ? trim(local.decision.decisionSource) : "";
        if (out.documentStatus != null && ("failed".equals(out.documentStatus) || "cancelled".equals(out.documentStatus))) {
            in.failedStatus = true;
        } else if ("non_bill".equals(out.documentStatus)) {
            in.nonBill = true;
        }
        AutoAccountingPolicy.Result pr = AutoAccountingPolicy.evaluate(in);

        // 特殊流转字段优先采用本地规则（如退款/还款），避免 AI 误把中性流水当消费。
        if (local != null && local.decision != null && specialFlow) {
            out.excludeFromStats = out.excludeFromStats || local.decision.excludeFromStats;
            out.excludeFromBudget = out.excludeFromBudget || local.decision.excludeFromBudget;
            if (TextUtils.isEmpty(out.specialTag)) out.specialTag = local.decision.specialTag;
        }
        p.draft = out;
        p.policy = pr;
        String rawForMerchant = req.skipShortFingerprint ? ""
                : ((!isBlank(req.rawText) && req.rawText.indexOf('\n') >= 0)
                ? req.rawText
                : (req.parsedBill != null && !isBlank(req.parsedBill.rawText) ? req.parsedBill.rawText : req.rawText));
        List<String> rawMerchantLines = isBlank(rawForMerchant)
                ? Collections.emptyList() : Arrays.asList(rawForMerchant.split("\\r?\\n"));
        String acquirerName = p.normalizedTransaction != null
                && p.normalizedTransaction.merchant != null
                && !isBlank(p.normalizedTransaction.merchant.acquirerName)
                ? p.normalizedTransaction.merchant.acquirerName
                : LabelValueExtractor.extractAcquirerName(rawMerchantLines);
        String paymentInstrument = p.normalizedTransaction != null
                && p.normalizedTransaction.instrument != null
                && !isBlank(p.normalizedTransaction.instrument.label)
                ? p.normalizedTransaction.instrument.label
                : LabelValueExtractor.extractPaymentInstrument(rawMerchantLines);
        p.paymentInstrument = paymentInstrument == null ? "" : paymentInstrument.trim();
        String sourceInstitution = p.normalizedTransaction != null
                ? sanitizeTitle(p.normalizedTransaction.sourceInstitutionName)
                : "";
        if (isBlank(sourceInstitution) && req.parsedBill != null) {
            sourceInstitution = sanitizeTitle(req.parsedBill.sourceInstitutionName);
        }
        String productTitle = p.normalizedTransaction != null
                && p.normalizedTransaction.merchant != null
                && !isBlank(p.normalizedTransaction.merchant.productTitle)
                ? sanitizeTitle(p.normalizedTransaction.merchant.productTitle)
                : sanitizeTitle(LabelValueExtractor.extractProductTitle(rawMerchantLines));

        p.merchant = sanitizeTitle(out.merchant);
        if (equalsField(p.merchant, acquirerName) || equalsField(p.merchant, paymentInstrument)
                || equalsField(p.merchant, sourceInstitution)
                || equalsField(p.merchant, productTitle)
                || (!isBlank(productTitle) && !isBlank(p.merchant)
                && (productTitle.contains(p.merchant) || p.merchant.contains(productTitle)))
                || MerchantNameFilter.isChannelName(p.merchant)) {
            p.merchant = "";
        }
        if (isBlank(p.merchant) && !rawMerchantLines.isEmpty()) {
            String labelMerchant = sanitizeTitle(LabelValueExtractor.extractMerchantIdentity(rawMerchantLines));
            if (MerchantNameFilter.isChannelName(labelMerchant)
                    || equalsField(labelMerchant, acquirerName)
                    || equalsField(labelMerchant, paymentInstrument)
                    || equalsField(labelMerchant, sourceInstitution)) labelMerchant = "";
            if (isBlank(labelMerchant)) {
                labelMerchant = sanitizeTitle(LabelValueExtractor.extractStoreName(rawMerchantLines));
                if (MerchantNameFilter.isChannelName(labelMerchant)
                        || equalsField(labelMerchant, acquirerName)
                        || equalsField(labelMerchant, paymentInstrument)) labelMerchant = "";
            }
            String titleMerchant = sanitizeTitle(MerchantRules.extractFromLines(rawMerchantLines));
            if (MerchantNameFilter.isChannelName(titleMerchant)
                    || equalsField(titleMerchant, acquirerName)
                    || equalsField(titleMerchant, paymentInstrument)
                    || equalsField(titleMerchant, sourceInstitution)
                    || (!isBlank(productTitle) && !isBlank(titleMerchant)
                    && (productTitle.equals(titleMerchant)
                        || productTitle.contains(titleMerchant)
                        || titleMerchant.contains(productTitle)))) {
                titleMerchant = "";
            }
            if (!isBlank(labelMerchant)
                    && (isBlank(titleMerchant) || !ParsedBill.Parser.isCorporateEntityName(labelMerchant))) {
                p.merchant = labelMerchant;
            } else if (!isBlank(titleMerchant)) {
                p.merchant = titleMerchant;
            }
        }
        p.summary = sanitizeTitle(out.summary);
        String candidateNote = !isBlank(out.note) ? sanitizeTitle(out.note) : p.summary;
        if (equalsField(candidateNote, acquirerName) || equalsField(candidateNote, paymentInstrument)
                || equalsField(candidateNote, sourceInstitution)
                || MerchantNameFilter.isChannelName(candidateNote)) {
            candidateNote = p.summary;
        }
        p.note = !isBlank(p.merchant) ? p.merchant : candidateNote;
        if (isBlank(p.note)) p.note = "";
        p.assetId = req.affectsAssets ? resolveAsset(app, req, out, local, p.paymentInstrument) : 0;
        p.decisionSource = aiUsed ? "AI·" + (TextUtils.isEmpty(out.classificationReason) ? p.policy.reason : out.classificationReason)
                : (local != null && local.decision != null && !TextUtils.isEmpty(local.decision.decisionSource)
                ? local.decision.decisionSource : "本地识别");
        return p;
    }

    static AutoTrackConfirmItem buildConfirmItem(Context app, Request req, Prepared p, String raw) {
        AutoTrackConfirmItem item = new AutoTrackConfirmItem();
        item.packageName = req.packageName == null ? "" : req.packageName;
        item.appName = TextUtils.isEmpty(req.appName) ? (req.sourceName == null ? "" : req.sourceName) : req.appName;
        item.amount = p.draft.amount;
        // Do not let a legacy parser amount hide a semantically labeled settlement amount.
        // For a multi-bill image backed by one ParsedBill, that projection is shared and must
        // not be copied onto every draft.
        boolean sharedProjectionAcrossBatch = req.skipShortFingerprint
                && !p.normalizedProjectionForCurrentDraft;
        if (p.normalizedTransaction != null && !sharedProjectionAcrossBatch) {
            NormalizedTransaction.AmountBreakdown breakdown = p.normalizedTransaction.amounts;
            NormalizedTransaction.Money suggested = p.normalizedTransaction.suggestedSettlementAmount();
            if (suggested != null) {
                double suggestedAmount = 0d;
                try {
                    suggestedAmount = Double.parseDouble(suggested.toMajorString());
                } catch (RuntimeException ignored) {
                }
                if (suggestedAmount > 0d) {
                    double legacyAmount = item.amount;
                    boolean differs = Math.abs(suggestedAmount - legacyAmount) > 0.005d;
                    item.amount = suggestedAmount;
                    if (differs || breakdown.conflict) {
                        item.requiresAmountReview = true;
                        item.amountReviewWarning = breakdown.conflict
                                ? String.format(Locale.CHINA,
                                    "页面金额证据存在冲突：结算候选 ¥%.2f，旧解析结果 ¥%.2f。已优先预填页面结算候选，请核对原文后再保存。",
                                    suggestedAmount, legacyAmount)
                                : String.format(Locale.CHINA,
                                    "页面结算金额 ¥%.2f 与旧解析结果 ¥%.2f 不一致，已预填页面结算金额，请核对后再保存。",
                                    suggestedAmount, legacyAmount);
                    }
                }
            } else {
                // No defensible settlement candidate: never carry a possibly wrong legacy
                // amount into a confirmation form. The user can enter the amount manually.
                item.amount = 0d;
                item.requiresAmountReview = true;
                item.amountReviewWarning = breakdown.conflict
                        ? "页面金额证据存在冲突，未能确定实付/实收金额。请根据页面原文手动填写金额，再确认保存。"
                        : "未找到明确的实付、实收或退款金额。请根据页面原文手动填写金额，再确认保存。";
            }
        }
        // UNKNOWN is allowed to reach the live confirmation flow (for example bank SMS
        // templates that report a debit without a terminal success phrase), but it must never
        // look like a verified settlement. Reuse the existing review-warning surface so every
        // realtime source, including user-defined accessibility rules, gets the same safeguard.
        boolean structuredXiaoAi = SOURCE_XIAOAI.equals(req.sourceKind)
                && (req.imageBytes == null || req.imageBytes.length == 0);
        if (!structuredXiaoAi
                && p.normalizedTransaction != null
                && p.normalizedTransaction.status == NormalizedTransaction.Status.UNKNOWN) {
            item.requiresAmountReview = true;
            String statusWarning = "来源未明确标记这笔交易已成功。请核对交易状态以及实际扣款/收款结果后再保存。";
            if (TextUtils.isEmpty(item.amountReviewWarning)) {
                item.amountReviewWarning = statusWarning;
            } else {
                item.amountReviewWarning = statusWarning + "；" + item.amountReviewWarning;
            }
        }
        if (!sharedProjectionAcrossBatch && raw != null && !raw.trim().isEmpty()) {
            TransactionContextClassifier.Classification ctx = TransactionContextClassifier.classify(
                    raw, p.dateExplicit ? p.time : 0L, System.currentTimeMillis());
            if (ctx.isHistorical) {
                item.requiresAmountReview = true;
                String historyWarning = "疑似历史账单（" + ctx.reason + "），请确认并非重复记录后再保存。";
                if (TextUtils.isEmpty(item.amountReviewWarning)) {
                    item.amountReviewWarning = historyWarning;
                } else if (!item.amountReviewWarning.contains(historyWarning)) {
                    item.amountReviewWarning = historyWarning + "；" + item.amountReviewWarning;
                }
            }
        }

        item.type = p.draft.type;
        item.category = trim(p.draft.category);
        item.subCategory = trim(p.draft.subCategory);
        item.note = p.note;
        item.merchant = p.merchant;
        item.summary = p.summary;
        item.remark = p.summary;
        item.assetId = p.assetId;
        item.currencySymbol = req.currencySymbol == null ? "¥" : req.currencySymbol;
        item.transactionTime = p.time;
        int precision = p.local != null && p.local.dateExplicit
                ? p.local.timePrecision : normalizedTimePrecision(p.normalizedTransaction);
        if (precision == TimeRules.PRECISION_NONE && p.dateExplicit) {
            precision = TimeRules.PRECISION_MINUTE;
        }
        item.fingerprintTimePrecision = precision;
        item.confidence = p.policy.confidence;
        item.decisionSource = p.decisionSource;
        item.confirmReason = p.policy.reason;
        item.candidates = p.draft.candidates == null ? new ArrayList<>() : new ArrayList<>(p.draft.candidates);
        if (item.candidates.isEmpty() && !TextUtils.isEmpty(item.category)) {
            item.candidates.add(item.subCategory.isEmpty() ? item.category : item.category + "/" + item.subCategory);
        }
        item.payMethodRaw = p.paymentInstrument == null ? "" : p.paymentInstrument;
        item.sourceText = raw == null ? "" : raw;
        item.batchIndex = req.batchIndex;
        item.fingerprintTransactionId = resolvedTransactionId(p);
        item.excludeFromStats = p.draft.excludeFromStats;
        item.excludeFromBudget = p.draft.excludeFromBudget;
        item.refundInflow = p.draft.refundInflow || (p.local != null && p.local.decision != null && p.local.decision.refundInflow);
        item.affectsAssets = req.affectsAssets;
        item.aiUsed = p.aiUsed;
        item.sourceKind = req.sourceKind == null ? "" : req.sourceKind;
        item.photoPath = req.photoPath == null ? "" : req.photoPath;
        item.ledgerId = p.draft.ledgerId > 0L ? p.draft.ledgerId : req.ledgerId;
        try {
            TransactionFingerprintStore.Fingerprint fp;
            String orderId = resolvedOrderId(p);
            String transactionId = resolvedTransactionId(p);
            if (req.disableSourceFingerprint && TextUtils.isEmpty(orderId)
                    && TextUtils.isEmpty(transactionId)) {
                fp = new TransactionFingerprintStore.Fingerprint("", "", "", "");
            } else if (!TextUtils.isEmpty(orderId) || !TextUtils.isEmpty(transactionId)) {
                String fpAccount = item.assetId > 0 ? "" : item.payMethodRaw;
                fp = TransactionFingerprintStore.buildWithIdentifiers(
                        item.amount, item.type, item.merchant, item.summary, fpAccount, item.assetId,
                        item.transactionTime,
                        item.fingerprintTimePrecision,
                        orderId, transactionId, item.currencySymbol,
                        req.packageName == null ? "" : req.packageName);
                if (req.skipShortFingerprint) {
                    fp = new TransactionFingerprintStore.Fingerprint(
                            fp.exactKeySpec(), "", fp.orderId, fp.counterparty);
                }
            } else {
                String fpAccount = item.assetId > 0 ? "" : item.payMethodRaw;
                fp = TransactionFingerprintStore.buildWithIdentifiers(
                        item.amount, item.type, item.merchant, item.summary, fpAccount, item.assetId,
                        item.transactionTime,
                        precision,
                        TransactionFingerprintStore.extractOrderId(raw == null ? "" : raw),
                        TransactionFingerprintStore.extractTransactionId(raw == null ? "" : raw),
                        item.currencySymbol,
                        req.packageName == null ? "" : req.packageName);
                if (req.skipShortFingerprint) {
                    fp = new TransactionFingerprintStore.Fingerprint(
                            fp.exactKeySpec(), "", fp.orderId, fp.counterparty);
                }
            }
            item.disableFingerprint = req.disableSourceFingerprint && !fp.isUsable();
            item.fingerprintExact = fp.exactKeySpec();
            item.fingerprintShort = fp.shortKey;
            item.fingerprintOrderId = fp.orderId;
            item.fingerprintCounterparty = fp.counterparty;
        } catch (Throwable ignored) {}
        return item;
    }

    private static Result toResult(Prepared p) {
        Result r = new Result();
        if (p == null) return r;
        r.aiUsed = p.aiUsed;
        if (p.draft != null) {
            r.category = trim(p.draft.category);
            r.subCategory = trim(p.draft.subCategory);
            r.type = p.draft.type;
            r.amount = p.draft.amount;
            r.candidates = p.draft.candidates == null ? new ArrayList<>() : new ArrayList<>(p.draft.candidates);
        }
        r.note = p.note;
        r.merchant = p.merchant;
        r.summary = p.summary;
        r.time = p.time;
        r.assetId = p.assetId;
        r.decisionSource = p.decisionSource;
        if (p.policy != null) {
            r.confidence = p.policy.confidence;
            r.tier = p.policy.tier;
            r.reason = p.policy.reason;
        }
        return r;
    }

    private static void ensureNormalized(Request req, long now) {
        if (req != null && req.normalizedTransaction == null && req.parsedBill != null) {
            req.normalizedTransaction = NormalizedTransactionAdapter.fromParsedBill(
                    req.parsedBill, req.sourceKind, req.packageName, req.sourceName, now);
        }
    }

    private static String canonicalMerchantName(Request req) {
        if (req == null) return "";
        if (req.normalizedTransaction != null && req.normalizedTransaction.merchant != null) {
            NormalizedTransaction.MerchantIdentity m = req.normalizedTransaction.merchant;
            if (!TextUtils.isEmpty(m.shortName)) return m.shortName;
            if (!TextUtils.isEmpty(m.displayName)) return m.displayName;
            if (!TextUtils.isEmpty(m.legalName)) return m.legalName;
            if (!TextUtils.isEmpty(m.storeName)) return m.storeName;
            if (!TextUtils.isEmpty(m.counterpartyName)) return m.counterpartyName;
            if (!TextUtils.isEmpty(m.raw)) return m.raw;
        }
        return req.parsedBill != null && req.parsedBill.merchant != null ? req.parsedBill.merchant : "";
    }

    private static String canonicalRemark(Request req) {
        if (req == null) return "";
        if (req.normalizedTransaction != null && req.normalizedTransaction.merchant != null
                && !TextUtils.isEmpty(req.normalizedTransaction.merchant.productTitle)) {
            return req.normalizedTransaction.merchant.productTitle;
        }
        return req.parsedBill != null && req.parsedBill.remark != null ? req.parsedBill.remark : "";
    }

    private static double canonicalSuggestedAmount(Request req) {
        if (req == null) return 0d;
        if (req.normalizedTransaction != null) {
            NormalizedTransaction.Money m = req.normalizedTransaction.suggestedSettlementAmount();
            if (m != null) {
                try {
                    double parsed = Double.parseDouble(m.toMajorString());
                    if (parsed > 0d) return parsed;
                } catch (RuntimeException ignored) {
                }
            }
        }
        return req.parsedBill != null ? req.parsedBill.amount : 0d;
    }

    private static long canonicalTimeMillis(Request req) {
        if (req == null) return 0L;
        if (req.normalizedTransaction != null && req.normalizedTransaction.transactionTime != null
                && req.normalizedTransaction.transactionTime.epochMillis > 0L) {
            return req.normalizedTransaction.transactionTime.epochMillis;
        }
        return req.parsedBill != null ? req.parsedBill.time : 0L;
    }

    private static int canonicalTxType(Request req) {
        if (req == null) return -1;
        if (req.normalizedTransaction != null && req.normalizedTransaction.direction != null) {
            switch (req.normalizedTransaction.direction) {
                case EXPENSE: return 0;
                case INCOME: return 1;
                case INTERNAL_TRANSFER: return 2;
                default: break;
            }
        }
        return req.parsedBill != null ? req.parsedBill.type : -1;
    }

    private static String resolvedOrderId(Prepared p) {
        if (p == null) return "";
        if (p.normalizedTransaction != null && !TextUtils.isEmpty(p.normalizedTransaction.orderId)) {
            return p.normalizedTransaction.orderId;
        }
        return p.draft != null && p.draft.orderId != null ? p.draft.orderId : "";
    }

    private static String resolvedTransactionId(Prepared p) {
        if (p == null) return "";
        if (p.normalizedTransaction != null && !TextUtils.isEmpty(p.normalizedTransaction.transactionId)) {
            return p.normalizedTransaction.transactionId;
        }
        return p.draft != null && p.draft.transactionId != null ? p.draft.transactionId : "";
    }

    private static Result ignored(String reason) {
        Result r = new Result();
        r.action = "IGNORED";
        r.reason = reason == null ? "" : reason;
        return r;
    }

    /** 构造仅在途生命周期内使用的请求键（纯字符串比较，绝不单独用 hashCode 判等）。 */
    static String buildInflightKey(Request req) {
        if (req == null) return "";
        String orderId = "";
        if (req.normalizedTransaction != null && req.normalizedTransaction.orderId != null) {
            orderId = req.normalizedTransaction.orderId.trim();
        }
        if (orderId.isEmpty() && req.parsedBill != null && req.parsedBill.orderId != null) {
            orderId = req.parsedBill.orderId.trim();
        }
        String raw = req.rawText == null ? "" : req.rawText.trim();
        if (raw.isEmpty() && orderId.isEmpty()) {
            if (req.imageBytes != null && req.imageBytes.length > 0) {
                raw = "img:" + req.imageBytes.length + ":" + Arrays.hashCode(req.imageBytes);
            } else {
                return "";
            }
        }
        return (req.sourceKind == null ? "" : req.sourceKind) + "|"
                + (req.packageName == null ? "" : req.packageName) + "|"
                + orderId.length() + ":" + orderId + "|" + raw;
    }

    static boolean claimInflightRequest(String key) {
        if (key == null || key.isEmpty()) return true;
        try {
            // 异常积压过载时降级为不去重（不漏记优先），remove 未存在的 key 为安全 no-op。
            if (INFLIGHT_REQUESTS.size() >= MAX_INFLIGHT_REQUESTS && !INFLIGHT_REQUESTS.contains(key)) {
                return true;
            }
            return INFLIGHT_REQUESTS.add(key);
        } catch (Throwable ignored) {
            return true;
        }
    }

    static void releaseInflightRequest(String key) {
        if (key == null || key.isEmpty()) return;
        try {
            INFLIGHT_REQUESTS.remove(key);
        } catch (Throwable ignored) {
        }
    }

    private static void releaseQuietly(Context app, TransactionFingerprintStore.Fingerprint fp,
                                       long now, boolean reserved) {
        if (!reserved || fp == null) return;
        try { TransactionFingerprintStore.release(app, fp, now); } catch (Throwable ignored) {}
    }

    /**
     * 旧渠道解析器有时会把原价当成交易金额。若页面同时有唯一明确的带负号实扣金额，
     * 且传入金额恰好来自被标为原价/优惠的金额行，则用实扣金额纠正。
     */
    private static boolean reconcileDiscountedPageAmount(ParsedBill bill, String fallbackRaw) {
        if (bill == null || bill.type != 0 || !(bill.amount > 0d)) return false;
        String pageText = !TextUtils.isEmpty(bill.rawText) ? bill.rawText : fallbackRaw;
        if (TextUtils.isEmpty(pageText)) return false;

        List<String> pageLines = Arrays.asList(pageText.split("\\r?\\n"));
        List<AmountRules.AmountCandidate> candidates = AmountRules.findAmountCandidates(pageLines);
        AmountRules.AmountCandidate signedPayment = null;
        int signedPaymentCount = 0;
        boolean inputMatchesDiscountAmount = false;
        for (AmountRules.AmountCandidate candidate : candidates) {
            if (candidate.negativeSign && candidate.priority <= 1) {
                signedPayment = candidate;
                signedPaymentCount++;
            }
            if (candidate.priority >= 6
                    && Math.abs(candidate.value - bill.amount) <= 0.011d) {
                inputMatchesDiscountAmount = true;
            }
        }
        if (!inputMatchesDiscountAmount) return false;
        // 支付宝碰一下全额立减等场景：页面顶部「支付成功」后紧跟无负号的 ¥0.00，
        // 若直接放行会误把原价（如 ¥1.00）当成实付金额。
        if (signedPaymentCount != 1) {
            if (AmountRules.hasZeroPaymentAnchor(pageLines)) {
                double previousAmount = bill.amount;
                bill.amount = 0d;
                Log.i(TAG, String.format(Locale.US,
                        "金额校正：原价/优惠候选金额 %.2f → 页面实付 0.00 元（全额抵扣免单）",
                        previousAmount));
                return true;
            }
            return true;
        }
        if (Math.abs(signedPayment.value - bill.amount) <= 0.005d) return false;

        double previousAmount = bill.amount;
        bill.amount = signedPayment.value;
        Log.i(TAG, String.format(Locale.US,
                "金额校正：解析器候选金额 %.2f → 页面带负号实扣金额 %.2f",
                previousAmount, bill.amount));
        return true;
    }

    private static LocalRef buildLocalRef(Context app, NormalizedTransaction normalized, ParsedBill bill, String raw, long now) {
        try {
            if (bill == null && normalized == null && !TextUtils.isEmpty(raw)) {
                List<NormalizedTransaction> localList =
                        LocalReceiptParser.parseNormalized(app, raw, SOURCE_ACCESSIBILITY, now);
                if (localList == null || localList.isEmpty()) return null;
                normalized = localList.get(0);
            }
            if (bill == null && normalized != null) {
                bill = NormalizedTransactionAdapter.toLegacyParsedBill(normalized);
            }
            if (bill == null) return null;
            fillAccountFromRawIfMissing(bill, raw);
            boolean amountConflict = reconcileDiscountedPageAmount(bill, raw);
            LocalRef ref = new LocalRef();
            ref.time = bill.time > 0 ? bill.time : now;
            ref.timePrecision = bill.time > 0 ? bill.timePrecision : TimeRules.PRECISION_NONE;
            ref.dateExplicit = bill.time > 0 && bill.timePrecision >= TimeRules.PRECISION_DATE;
            ref.decision = DecisionEngine.decide(app, bill, now);
            if (ref.decision == null) return ref;
            if (amountConflict) {
                ref.decision.confidence = Math.min(ref.decision.confidence, 0.59d);
                ref.decision.suggestSilent = false;
                String source = ref.decision.decisionSource == null ? "" : ref.decision.decisionSource;
                ref.decision.decisionSource = source.isEmpty()
                        ? "金额候选冲突，需手动确认"
                        : source + "；金额候选冲突，需手动确认";
                Log.w(TAG, "页面原价/优惠金额与多个实扣候选冲突，已阻止静默入账");
            }
            TransactionDraft ld = new TransactionDraft();
            ld.type = ref.decision.type;
            ld.amount = ref.decision.amount;
            ld.category = ref.decision.category == null ? "" : ref.decision.category;
            ld.subCategory = ref.decision.subCategory == null ? "" : ref.decision.subCategory;
            ld.note = ref.decision.merchant == null ? "" : ref.decision.merchant;
            ld.merchant = ld.note;
            ld.summary = bill.remark == null ? "" : bill.remark;
            ld.date = ref.time;
            ld.dateExplicit = ref.dateExplicit;
            ld.assetId = ref.decision.assetId;
            ld.excludeFromStats = ref.decision.excludeFromStats;
            ld.excludeFromBudget = ref.decision.excludeFromBudget;
            ld.specialTag = ref.decision.specialTag == null ? "" : ref.decision.specialTag;
            ld.confidence = ref.decision.confidence;
            ld.decisionSource = ref.decision.decisionSource == null ? "" : ref.decision.decisionSource;
            ld.classificationReason = ld.decisionSource;
            ld.categoryFallback = "兜底分类".equals(ref.decision.decisionSource);
            ld.candidates = new ArrayList<>(ref.decision.candidates);
            if (bill.amount > 0 && ld.amount <= 0) ld.amount = bill.amount;
            ref.draft = ld;
            return ref;
        } catch (Throwable t) {
            Log.w(TAG, "buildLocalRef failed", t);
            return null;
        }
    }

    /**
     * 截图 OCR 走 LocalReceiptParser 时 bill.account 为空（不像 ParsedBill.Parser 会提取付款方式），
     * 这里从原文的「付款方式 / 支付方式」等标签补提取一次，供 AssetAccountRules 规范匹配已有资产账户。
     */
    private static void fillAccountFromRawIfMissing(ParsedBill bill, String raw) {
        if (bill == null || TextUtils.isEmpty(raw) || !isBlank(bill.account)) return;
        try {
            List<String> lines = Arrays.asList(raw.split("\\r?\\n"));
            String instrument = LabelValueExtractor.extractPaymentInstrument(lines);
            if (!isBlank(instrument)) bill.account = instrument.trim();
        } catch (Throwable ignored) {
        }
    }

    /** Apply explicit user-rule hints without allowing them to replace amount/status evidence. */
    private static void applyFixedRuleHints(Request req, LocalRef local) {
        if (req == null || local == null || local.decision == null) return;
        DecisionEngine.Decision decision = local.decision;
        if (req.fixedTypeHint >= 0 && req.fixedTypeHint <= 2) {
            decision.type = req.fixedTypeHint;
            if (local.draft != null) local.draft.type = req.fixedTypeHint;
        }
        if (!TextUtils.isEmpty(req.fixedCategoryHint)) {
            decision.category = req.fixedCategoryHint.trim();
            decision.subCategory = req.fixedSubCategoryHint == null
                    ? "" : req.fixedSubCategoryHint.trim();
            decision.confidence = Math.max(decision.confidence, 0.95d);
            decision.suggestSilent = false;
            decision.decisionSource = TextUtils.isEmpty(req.fixedCategorySource)
                    ? "用户分类规则" : req.fixedCategorySource;
            if (local.draft != null) {
                local.draft.category = decision.category;
                local.draft.subCategory = decision.subCategory;
                local.draft.userRuleApplied = true;
                local.draft.categoryFallback = false;
                local.draft.confidence = decision.confidence;
                local.draft.decisionSource = decision.decisionSource;
                local.draft.classificationReason = decision.decisionSource;
            }
        }
        if (req.assetIdHint > 0) {
            decision.assetId = req.assetIdHint;
            if (local.draft != null) local.draft.assetId = req.assetIdHint;
        }
    }

    /** Convert the AI draft's per-item status enum into semantic source evidence. */
    private static String statusEvidenceForDraft(String documentStatus) {
        if (documentStatus == null) return "";
        String value = documentStatus.trim();
        if (value.isEmpty()) return "";
        String normalized = value.toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "unknown":
            case "non_bill":
            case "not_bill":
                return "";
            case "success":
            case "paid":
            case "completed":
                return "交易成功";
            case "failed":
            case "failure":
                return "交易失败";
            case "cancelled":
            case "canceled":
            case "closed":
                return "交易关闭";
            case "pending":
                return "待付款";
            case "processing":
            case "in_progress":
                return "交易处理中";
            case "refund_pending":
                return "退款处理中";
            case "refund_success":
                return "退款成功";
            default:
                return value;
        }
    }

    private static int normalizedType(NormalizedTransaction normalized) {
        if (normalized == null || normalized.direction == null) return -1;
        switch (normalized.direction) {
            case EXPENSE: return 0;
            case INCOME: return 1;
            case INTERNAL_TRANSFER: return 2;
            default: return -1;
        }
    }

    private static int normalizedTimePrecision(NormalizedTransaction normalized) {
        if (normalized == null || normalized.transactionTime == null
                || !normalized.transactionTime.isExplicit()) return TimeRules.PRECISION_NONE;
        switch (normalized.transactionTime.precision) {
            case DATE: return TimeRules.PRECISION_DATE;
            case MINUTE: return TimeRules.PRECISION_MINUTE;
            case SECOND: return TimeRules.PRECISION_SECOND;
            default: return TimeRules.PRECISION_NONE;
        }
    }

    private static String buildLocalHint(LocalRef local) {
        if (local == null || local.decision == null) return "";
        DecisionEngine.Decision d = local.decision;
        return AutoAccountingClassifier.buildLocalHint(d.type, d.category, d.subCategory,
                d.confidence, d.decisionSource, d.merchant);
    }

    private static TransactionDraft pickMatchingDraft(List<TransactionDraft> drafts, LocalRef local, Request req) {
        if (drafts == null || drafts.isEmpty()) return null;
        if (local != null && local.decision != null && local.decision.amount > 0d) {
            for (TransactionDraft d : drafts) {
                if (d != null && Math.abs(d.amount - local.decision.amount) <= 0.011d) return d;
            }
        }
        return drafts.get(0);
    }

    private static int resolveAsset(Context app, Request req, TransactionDraft d, LocalRef local,
                                    String paymentInstrument) {
        // 用户明确配置的「包名+关键词」资产规则始终最高优先；其次才是支付方式原文强记忆，
        // 避免 AI 草稿给出的猜测账户覆盖用户已确认过的支付方式→账户映射。
        try {
            String payMethod = paymentInstrument == null ? "" : paymentInstrument.trim();
            String pkg = req != null && req.packageName != null ? req.packageName : "";
            if (com.example.budgetapp.util.AutoAssetManager.isEnabled(app)) {
                if (!pkg.isEmpty()) {
                    if (!payMethod.isEmpty()) {
                        int byAccountRule = com.example.budgetapp.util.AutoAssetManager
                                .matchUserRulesOnly(app, pkg, payMethod);
                        if (byAccountRule > 0) return byAccountRule;
                    }
                    String rawText = req.rawText != null && !req.rawText.isEmpty()
                            ? req.rawText
                            : (req.parsedBill != null && req.parsedBill.rawText != null
                            ? req.parsedBill.rawText : "");
                    if (!rawText.isEmpty()) {
                        int byPageRule = com.example.budgetapp.util.AutoAssetManager
                                .matchUserRulesOnly(app, pkg, rawText);
                        if (byPageRule > 0) return byPageRule;
                    }
                }
                if (!payMethod.isEmpty()) {
                    com.example.budgetapp.util.autotrack.PayMethodAccountMemory.Entry memory =
                            com.example.budgetapp.util.autotrack.PayMethodAccountMemory.lookup(app, payMethod, pkg);
                    if (memory != null && memory.assetId > 0) return memory.assetId;
                }
            }
        } catch (Throwable ignored) {
        }
        if (d != null && d.assetId > 0) return d.assetId;
        if (local != null && local.decision != null && local.decision.assetId > 0) return local.decision.assetId;
        if (req.assetIdHint > 0) return req.assetIdHint;
        try {
            int id = new AssistantConfig(app).getDefaultAssetId();
            return Math.max(id, 0);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static void log(Context app, String msg) {
        try {
            if (com.example.budgetapp.util.AutoTrackLogManager.isLogEnabled(app)) {
                com.example.budgetapp.util.AutoTrackLogManager.addLog("ai-auto", msg);
            }
        } catch (Throwable ignored) {}
        Log.i(TAG, msg);
    }

    /** 清洗商户名/标题/摘要，拦截「支付时间」等 UI 标签与订单号/商户单号等噪声。 */
    static String sanitizeTitle(String raw) {
        return MerchantNameFilter.sanitize(raw);
    }

    private static boolean equalsField(String candidate, String fieldValue) {
        if (candidate == null || fieldValue == null) return false;
        String a = candidate.trim().replaceAll("\\s+", "");
        String b = fieldValue.trim().replaceAll("\\s+", "");
        return !a.isEmpty() && a.equalsIgnoreCase(b);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** 节点校对快照最大允许时效（超过则丢弃节点文本，仅跑纯 OCR）。 */
    private static final long MAX_NODE_SNAPSHOT_AGE_MS = 1500L;

    /** 读取设备真实屏幕尺寸（px），确保屏幕坐标系下的遮挡框与节点框与缩放截屏准确对齐。 */
    private static int[] getRealScreenSize(Context context, int fallbackW, int fallbackH) {
        try {
            android.view.WindowManager wm = (android.view.WindowManager)
                    context.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    android.graphics.Rect bounds = wm.getCurrentWindowMetrics().getBounds();
                    if (bounds.width() > 0 && bounds.height() > 0) {
                        return new int[]{bounds.width(), bounds.height()};
                    }
                } else {
                    android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
                    wm.getDefaultDisplay().getRealMetrics(dm);
                    if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                        return new int[]{dm.widthPixels, dm.heightPixels};
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return new int[]{fallbackW, fallbackH};
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }
}
