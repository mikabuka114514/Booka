package com.example.budgetapp.automation;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import com.example.budgetapp.BackupData;
import com.example.budgetapp.BackupManager;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.importbatch.BankStatementRuleClassifier;
import com.example.budgetapp.importbatch.ImportBatchManager;
import com.example.budgetapp.util.autotrack.DecisionEngine;
import com.example.budgetapp.util.autotrack.ParsedBill;
import com.example.budgetapp.util.autotrack.TimeRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 账单文件自动导入处理器：已解析出的逐条流水批量交给 AI 分类，再按同一置信度闸门分流。
 * 高置信度写入正式账本并保留导入批次可撤销；低置信度不写入账本也不进入待确认队列，直接跳过。
 */
public final class AutoAccountingBatchProcessor {
    private static final String TAG = "AutoImport";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "auto-import-classify");
            t.setDaemon(true);
            return t;
        }
    });

    public interface Callback { void onFinished(Outcome outcome); }

    public static final class Outcome {
        public int posted;
        public int skipped;
        public int duplicate;
        public String message = "";
        public BackupManager.ImportResult importResult;
    }

    private AutoAccountingBatchProcessor() {}

    public static void processAsync(Context context, BackupData data, String sourceName,
                                    ImportBatchManager.SourceInfo sourceInfo, Callback callback) {
        final Context app = context == null ? null : context.getApplicationContext();
        final BackupData snapshot = data;
        EXECUTOR.execute(() -> {
            Outcome out;
            try {
                out = process(app, snapshot, sourceName, sourceInfo);
            } catch (Throwable t) {
                Log.e(TAG, "batch auto accounting failed", t);
                out = new Outcome();
                out.message = "自动导入失败：" + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            }
            if (callback != null) {
                try { callback.onFinished(out); } catch (Throwable ignored) {}
            }
        });
    }

    /** 同步执行（后台线程）。 */
    public static Outcome process(Context context, BackupData data, String sourceName,
                                  ImportBatchManager.SourceInfo sourceInfo) {
        Outcome outcome = new Outcome();
        if (context == null || data == null || data.records == null || data.records.isEmpty()) {
            outcome.message = "没有可导入的账单";
            return outcome;
        }
        Context app = context.getApplicationContext();
        long now = System.currentTimeMillis();
        String source = TextUtils.isEmpty(sourceName) ? "账单文件" : sourceName;

        List<BatchItem> items = new ArrayList<>();
        List<AutoAccountingClassifier.BatchRequest> requests = new ArrayList<>();
        for (Transaction t : data.records) {
            if (t == null) { outcome.skipped++; continue; }
            if (t.type < 0 || t.type > 2) { outcome.skipped++; continue; }
            if (t.amount <= 0d || t.date <= 0L) { outcome.skipped++; continue; }
            BatchItem item = new BatchItem();
            item.source = t;
            item.id = String.valueOf(items.size());
            item.raw = (trim(t.note) + " " + trim(t.remark) + " " + trim(t.category)).trim();
            BankStatementRuleClassifier.MatchResult ruleHit =
                    BankStatementRuleClassifier.classify(t, "", null);
            if (ruleHit.isMatched()) {
                BankStatementRuleClassifier.applyToTransaction(t, ruleHit);
            }
            item.local = buildLocal(app, t, now);
            items.add(item);
            if (!ruleHit.shouldSkipAi()) {
                requests.add(AutoAccountingClassifier.batchRequest(item.id, trim(t.note), trim(t.remark),
                        t.amount, t.date, t.type, trim(t.category)));
            }
        }
        Map<String, TransactionDraft> aiByItem = AutoAccountingClassifier.classifyBatch(app, requests);

        List<Transaction> highRecords = new ArrayList<>();
        List<HighRef> highRefs = new ArrayList<>();
        int skippedByPolicy = 0;
        for (BatchItem item : items) {
            Transaction t = item.source;
            TransactionDraft draft = aiByItem.get(item.id);
            boolean aiUsed = draft != null;
            if (draft == null) {
                draft = new TransactionDraft();
                draft.amount = t.amount;
                draft.type = t.type;
                draft.date = t.date;
                draft.dateExplicit = true;
                draft.merchant = trim(t.note);
                draft.summary = trim(t.remark);
                draft.note = !draft.merchant.isEmpty() ? draft.merchant : draft.summary;
                draft.category = item.local.decision.category;
                draft.subCategory = item.local.decision.subCategory;
                draft.confidence = item.local.decision.confidence;
                draft.decisionSource = item.local.decision.decisionSource;
                draft.classificationReason = item.local.decision.decisionSource;
                draft.categoryFallback = "兜底分类".equals(item.local.decision.decisionSource);
                draft.candidates = new ArrayList<>(item.local.decision.candidates);
                draft.aiGenerated = false;
            } else {
                // 文件解析出的金额/日期/方向是结构化事实，AI 只负责分类与摘要，不允许改写原始金额。
                draft.amount = t.amount;
                if (draft.type != 2) {
                    draft.type = t.type;
                }
                draft.date = t.date;
                draft.dateExplicit = true;
                if (TextUtils.isEmpty(draft.merchant)) draft.merchant = trim(t.note);
                if (TextUtils.isEmpty(draft.summary)) draft.summary = trim(t.remark);
                draft.aiGenerated = true;
                boolean transfer = (draft.type == 2 || t.type == 2 || draft.isTransfer);
                draft.isTransfer = transfer;
                draft.excludeFromStats = transfer || t.excludeFromStats || draft.excludeFromStats;
                draft.excludeFromBudget = transfer || t.excludeFromBudget || draft.excludeFromBudget;
            }
            AutoAccountingEngine.Request req = new AutoAccountingEngine.Request();
            req.sourceKind = AutoAccountingEngine.SOURCE_STATEMENT_IMPORT;
            req.sourceName = source;
            req.appName = source;
            req.realtime = false;
            req.affectsAssets = false;
            req.rawText = item.raw;
            req.receivedAt = now;
            AutoAccountingEngine.Prepared p = AutoAccountingEngine.prepare(app, req, draft, item.local, aiUsed, now);
            if (p.policy == null) { outcome.skipped++; continue; }
            if (p.policy.action == AutoAccountingPolicy.Action.IGNORE) {
                if ("重复账单".equals(p.policy.reason)) outcome.duplicate++;
                else outcome.skipped++;
                continue;
            }
            if (p.policy.action == AutoAccountingPolicy.Action.PENDING) {
                // 已移除待确认队列：非实时导入遇到需要人工确认的条目直接跳过，不落库也不留存。
                outcome.skipped++;
                continue;
            }
            if (p.draft.type == 2 || p.draft.isTransfer) {
                t.type = 2;
                t.excludeFromStats = true;
                t.excludeFromBudget = true;
            }
            t.category = p.draft.category;
            t.subCategory = p.draft.subCategory;
            highRecords.add(t);
            HighRef ref = new HighRef();
            ref.prepared = p;
            ref.request = req;
            ref.raw = item.raw;
            highRefs.add(ref);
        }

        if (!highRecords.isEmpty()) {
            try {
                BackupData high = new BackupData(highRecords, data.assets);
                // 不改写用户当前分类体系；文件中的原始类型只作分类信号，不污染科目树。
                high.expenseCategories = null;
                high.incomeCategories = null;
                high.subCategoryMap = null;
                high.importSummary = data.importSummary;
                BackupManager.ImportResult result = BackupManager.importBackupDataToDb(app, high, true, sourceInfo);
                outcome.importResult = result;
                outcome.posted = result.recordCount;
                outcome.duplicate += Math.max(0, highRecords.size() - result.recordCount);
            } catch (Throwable t) {
                Log.e(TAG, "write high-confidence imports failed", t);
                outcome.skipped += highRefs.size();
            }
        }
        outcome.skipped += skippedByPolicy;
        StringBuilder sb = new StringBuilder();
        sb.append(source).append("：自动入账 ").append(outcome.posted).append(" 笔");
        if (outcome.duplicate > 0) sb.append("，重复跳过 ").append(outcome.duplicate).append(" 笔");
        if (outcome.skipped > 0) sb.append("，忽略/跳过 ").append(outcome.skipped).append(" 笔");
        outcome.message = sb.toString();
        return outcome;
    }

    private static AutoAccountingEngine.LocalRef buildLocal(Context app, Transaction t, long now) {
        ParsedBill bill = new ParsedBill();
        bill.amount = t.amount;
        bill.type = t.type;
        bill.merchant = trim(t.note);
        bill.remark = trim(t.remark);
        bill.rawText = (trim(t.note) + " " + trim(t.remark) + " " + trim(t.category)).trim();
        bill.time = t.date;
        bill.timePrecision = TimeRules.PRECISION_MINUTE;
        AutoAccountingEngine.LocalRef ref = new AutoAccountingEngine.LocalRef();
        ref.decision = DecisionEngine.decide(app, bill, now);
        ref.time = t.date;
        ref.dateExplicit = true;
        ref.timePrecision = TimeRules.PRECISION_MINUTE;
        TransactionDraft ld = new TransactionDraft();
        ld.type = ref.decision.type;
        ld.amount = t.amount;
        ld.category = ref.decision.category == null ? "" : ref.decision.category;
        ld.subCategory = ref.decision.subCategory == null ? "" : ref.decision.subCategory;
        ld.note = trim(t.note);
        ld.merchant = trim(t.note);
        ld.summary = trim(t.remark);
        ld.date = t.date;
        ld.dateExplicit = true;
        ld.confidence = ref.decision.confidence;
        ld.decisionSource = ref.decision.decisionSource == null ? "" : ref.decision.decisionSource;
        ld.classificationReason = ld.decisionSource;
        ld.categoryFallback = "兜底分类".equals(ld.decisionSource);
        ld.excludeFromStats = t.excludeFromStats;
        ld.excludeFromBudget = t.excludeFromBudget;
        ld.candidates = new ArrayList<>(ref.decision.candidates);
        ref.draft = ld;
        return ref;
    }

    private static String trim(String s) { return s == null ? "" : s.trim(); }

    private static final class BatchItem {
        String id;
        String raw;
        Transaction source;
        AutoAccountingEngine.LocalRef local;
    }

    private static final class HighRef {
        AutoAccountingEngine.Prepared prepared;
        AutoAccountingEngine.Request request;
        String raw;
    }
}
