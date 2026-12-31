package com.example.budgetapp.automation;

import android.content.Context;
import android.text.TextUtils;

import com.example.budgetapp.ai.AiAccountingClient;
import com.example.budgetapp.ai.AiConfig;
import com.example.budgetapp.ai.AiPrivacySanitizer;
import com.example.budgetapp.ai.TransactionDraft;
import com.example.budgetapp.importbatch.BankStatementRuleClassifier;
import com.example.budgetapp.recognition.CategoryTreeMapper;
import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.autotrack.DecisionEngine;
import com.example.budgetapp.util.autotrack.NormalizedTransaction;
import com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AI 账单分类器：统一调用文本/视觉模型，把结果约束到项目当前启用的分类树，并保留可解释字段。
 *
 * <p>这里不做“信不信”的最终决定，只负责产出经分类树校验的草稿、置信度、候选与失败信息；
 * 自动入账还是进待确认队列由 {@link AutoAccountingPolicy} 和 {@link AutoAccountingEngine} 决定。</p>
 */
public final class AutoAccountingClassifier {
    private static final int CONNECT_TIMEOUT_MS = 6000;
    private static final int READ_TIMEOUT_MS = 12000;
    private static final int BATCH_SIZE = 20;
    private static final int BATCH_CONCURRENCY = 2;

    public static final class Classification {
        public final List<TransactionDraft> drafts = new ArrayList<>();
        public final List<NormalizedTransaction> normalizedTransactions = new ArrayList<>();
        public boolean aiUsed = false;
        public String error = "";
        public String rawReply = "";
    }

    public static final class BatchRequest {
        public String id;
        public String merchant;
        public String summary;
        public double amount;
        public long time;
        public int type;
        public String sourceCategory = "";
        public String rawText = "";
        BatchRequest(String id, String merchant, String summary, double amount, long time, int type, String sourceCategory) {
            this.id = id;
            this.merchant = merchant == null ? "" : merchant;
            this.summary = summary == null ? "" : summary;
            this.amount = amount;
            this.time = time;
            this.type = type;
            this.sourceCategory = sourceCategory == null ? "" : sourceCategory;
            this.rawText = (this.merchant + " " + this.summary).trim();
        }
    }

    private AutoAccountingClassifier() {}

    public static boolean isTextAiReady(Context context) {
        try {
            AiConfig cfg = AiConfig.load(context);
            return cfg != null && cfg.enabled && cfg.isTextReady();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isVisionAiReady(Context context) {
        try {
            AiConfig cfg = AiConfig.load(context);
            return cfg != null && cfg.enabled && cfg.isVisionReady();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Classification classifyText(Context context, String rawText, String sourceApp,
                                              String knownMerchant, int knownType) {
        return classifyText(context, rawText, sourceApp, knownMerchant, knownType, "");
    }

    /**
     * 把本地规则/历史记忆的初步判断随账单一起交给 AI 复核。
     * 本地判断只作为参考证据，最终仍以 AI 输出经过分类树校验与置信度门控后的结果为准。
     */
    public static Classification classifyText(Context context, String rawText, String sourceApp,
                                              String knownMerchant, int knownType, String localHint) {
        Classification out = new Classification();
        if (!isTextAiReady(context)) {
            out.error = "文本 AI 未配置";
            return out;
        }
        try {
            String text = rawText == null ? "" : rawText.trim();
            if (text.isEmpty()) {
                out.error = "没有可识别的文本";
                return out;
            }
            if (text.length() > 1200) text = text.substring(0, 1200);
            StringBuilder prompt = new StringBuilder();
            prompt.append("提取并分类以下账单；若附带本地规则初步判断，请把它当作复核参考，而不是直接照抄。");
            if (!TextUtils.isEmpty(sourceApp)) prompt.append("来源：").append(sourceApp.trim()).append("。");
            if (!TextUtils.isEmpty(knownMerchant)) prompt.append("商户：").append(knownMerchant.trim()).append("。");
            if (knownType == 0 || knownType == 1) prompt.append("方向：").append(knownType == 1 ? "收入" : "支出").append("。");
            String hint = localHint == null ? "" : localHint.trim();
            if (!hint.isEmpty()) {
                prompt.append("\n【本地规则的初步判断（仅作复核参考，不是最终答案）】\n").append(hint);
                prompt.append("\n请核实本地判断：若同意，沿用该分类并在 reason 中说明“与本地一致”；");
                prompt.append("若不同意，必须依据原文中的具体商户、商品或交易类型证据改判，并在 reason 中说明分歧原因；");
                prompt.append("没有明确证据时不要仅凭猜测推翻本地判断，应降低 confidence。");
            }
            prompt.append("\n仅输出精简 JSON 数组（非账单返回[]），含 merchant、summary、amount、time、dateExplicit、type、category、subCategory、confidence、reason、candidates、status、orderId、transactionId；有明确标签才返回订单号/流水号。\n<<<\n").append(text).append("\n>>>");
            appendHistory(prompt, context, text, knownMerchant, knownType);
            AiAccountingClient client = new AiAccountingClient();
            client.setConfig(AiConfig.load(context));
            List<TransactionDraft> drafts = client.parseTextWithTimeout(context, prompt.toString(),
                    CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
            out.drafts.addAll(drafts);
            out.aiUsed = true;
            long capturedAt = System.currentTimeMillis();
            for (TransactionDraft d : out.drafts) {
                prepareDraft(context, d, knownType);
                NormalizedTransaction tx = NormalizedTransactionAdapter
                        .fromTransactionDraft(d, "AI_TEXT", capturedAt);
                if (tx != null) out.normalizedTransactions.add(tx);
            }
            return out;
        } catch (Throwable t) {
            out.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            return out;
        }
    }

    /** 把本地判断格式化为送给 AI 复核的一行说明；无有效内容时返回空串。 */
    public static String buildLocalHint(int type, String category, String subCategory,
                                        double confidence, String source, String merchant) {
        StringBuilder sb = new StringBuilder();
        if (type == 0) sb.append("方向：支出；");
        else if (type == 1) sb.append("方向：收入；");
        else if (type == 2) sb.append("方向：转账；");
        String cat = trimToEmpty(category);
        if (!cat.isEmpty()) {
            sb.append("分类：").append(cat);
            String sub = trimToEmpty(subCategory);
            if (!sub.isEmpty()) sb.append(" / ").append(sub);
            sb.append("；");
        }
        if (confidence > 0d) sb.append("置信度：").append(String.format(Locale.CHINA, "%.2f", Math.min(1d, confidence))).append("；");
        String src = trimToEmpty(source);
        if (!src.isEmpty()) sb.append("依据：").append(src).append("；");
        String merch = trimToEmpty(merchant);
        if (!merch.isEmpty()) sb.append("商户：").append(merch).append("；");
        String out = sb.toString().trim();
        return out.isEmpty() ? "" : out;
    }

    private static String trimToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    public static Classification classifyImage(Context context, byte[] imageBytes, String mimeType,
                                               String sourceApp) {
        return classifyImage(context, imageBytes, mimeType, sourceApp, false);
    }

    public static Classification classifyImage(Context context, byte[] imageBytes, String mimeType,
                                               String sourceApp, boolean singleBillOnly) {
        Classification out = new Classification();
        if (!isVisionAiReady(context)) {
            out.error = "视觉 AI 未配置";
            return out;
        }
        try {
            if (imageBytes == null || imageBytes.length == 0) {
                out.error = "图片为空";
                return out;
            }
            StringBuilder prompt = new StringBuilder(buildImagePrompt(sourceApp, singleBillOnly));
            appendHistory(prompt, context, "", "", -1);
            AiAccountingClient client = new AiAccountingClient();
            client.setConfig(AiConfig.load(context));
            List<TransactionDraft> drafts = client.parseVisionImage(context, prompt.toString(), imageBytes,
                    TextUtils.isEmpty(mimeType) ? "image/jpeg" : mimeType);
            out.drafts.addAll(drafts);
            out.aiUsed = true;
            long capturedAt = System.currentTimeMillis();
            for (TransactionDraft d : out.drafts) {
                prepareDraft(context, d, -1);
                NormalizedTransaction tx = NormalizedTransactionAdapter
                        .fromTransactionDraft(d, "SCREENSHOT", capturedAt);
                if (tx != null) out.normalizedTransactions.add(tx);
            }
            return out;
        } catch (Throwable t) {
            out.error = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
            return out;
        }
    }

    /** 构建视觉识别提示词（包内可见，便于 JVM 单测）。 */
    static String buildImagePrompt(String sourceApp, boolean singleBillOnly) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("请识别这张截图或凭证中的账单并分类。");
        if (sourceApp != null && !sourceApp.trim().isEmpty()) {
            prompt.append(" 来源：").append(sourceApp.trim()).append("。");
        }
        if (singleBillOnly) {
            prompt.append("\n只识别当前页面焦点的一笔已完成交易，返回单元素数组；若无法确认焦点实付金额、存在多笔混杂流水无法区分焦点，或不是已完成账单，返回 []。");
        } else {
            prompt.append("\n若截图含多条完整交易，逐条返回 JSON；若只是一条账单，返回单元素数组；非账单返回 []。");
        }
        prompt.append("\n硬约束：amount 必须取真实成交/实付/实收/退款金额，绝不能把原价/划线价/优惠前金额/立减抵扣/账户余额/可用额度/累计收益/积分/订单号/流水号/手机号/车次号/商户编号/12306 当作 amount。");
        prompt.append("\n聊天/广告/新闻/商品详情/首页卡片/账单列表/历史汇总/待付款/支付中/已取消/未确认完成页一律返回 []。");
        prompt.append("\n必须给出 merchant、summary、amount、time、dateExplicit、type、category、subCategory、confidence、reason、candidates、status、orderId、transactionId；有明确标签才填写每笔交易对应的 ID，无法区分时留空。");
        prompt.append("\n无法看清的字段不要编造，降低 confidence。");
        return prompt.toString();
    }

    public interface ProgressListener {
        void onProgress(int processed, int total);
    }

    /**
     * 批量分类（账单文件导入使用）：把最多 20 条记录打包给同一个文本模型请求，显著降低耗时与费用。
     * 返回 id -> 已校验草稿；调用失败或遗漏的记录不在 map 中，由调用方回退本地证据/待确认。
     */
    public static Map<String, TransactionDraft> classifyBatch(Context context, List<BatchRequest> requests) {
        return classifyBatch(context, requests, null, null);
    }

    public static Map<String, TransactionDraft> classifyBatch(Context context, List<BatchRequest> requests,
                                                              ProgressListener progressListener) {
        return classifyBatch(context, requests, null, progressListener);
    }

    public static Map<String, TransactionDraft> classifyBatch(
            Context context, List<BatchRequest> requests, String userHint) {
        return classifyBatch(context, requests, userHint, null);
    }

    /**
     * 带用户补充说明（如校园/机构统一抬头提示）与进度回调的去重批量分类。
     * 相同 (type, 清洗后商户, 清洗后摘要) 仅发送一次代表记录，返回后按原 id 回填。
     */
    public static Map<String, TransactionDraft> classifyBatch(
            Context context, List<BatchRequest> requests, String userHint, ProgressListener progressListener) {
        Map<String, TransactionDraft> out = new LinkedHashMap<>();
        if (context == null || requests == null || requests.isEmpty() || !isTextAiReady(context)) return out;

        Map<String, List<BatchRequest>> grouped = new LinkedHashMap<>();
        List<BatchRequest> representatives = new ArrayList<>();
        for (BatchRequest r : requests) {
            if (r == null) continue;
            String key = BankStatementRuleClassifier.buildDedupeKey(r.type, r.merchant, r.summary);
            List<BatchRequest> bucket = grouped.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                grouped.put(key, bucket);
                representatives.add(r);
            }
            bucket.add(r);
        }
        int total = representatives.size();
        if (total == 0) return out;

        String sanitizedHint = AiPrivacySanitizer.sanitizeForCloudAi(userHint == null ? "" : userHint.trim());
        AiAccountingClient client = new AiAccountingClient();
        client.setConfig(AiConfig.load(context));
        String systemPrompt = client.buildSystemPrompt(context);
        List<List<BatchRequest>> chunks = new ArrayList<>();
        for (int start = 0; start < total; start += BATCH_SIZE) {
            chunks.add(new ArrayList<>(representatives.subList(start, Math.min(total, start + BATCH_SIZE))));
        }
        AtomicInteger processedCounter = new AtomicInteger(0);
        if (chunks.size() == 1) {
            classifyChunk(context, client, systemPrompt, sanitizedHint, chunks.get(0), grouped, out, processedCounter, total, progressListener);
            return out;
        }
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(BATCH_CONCURRENCY, chunks.size()));
        List<Future<?>> futures = new ArrayList<>(chunks.size());
        try {
            for (List<BatchRequest> chunk : chunks) {
                futures.add(pool.submit(() ->
                        classifyChunk(context, client, systemPrompt, sanitizedHint, chunk, grouped, out, processedCounter, total, progressListener)));
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Throwable ignored) {
                }
            }
        } finally {
            pool.shutdown();
        }
        return out;
    }

    private static void classifyChunk(
            Context context,
            AiAccountingClient client,
            String systemPrompt,
            String sanitizedHint,
            List<BatchRequest> chunk,
            Map<String, List<BatchRequest>> grouped,
            Map<String, TransactionDraft> out,
            AtomicInteger processedCounter,
            int total,
            ProgressListener progressListener) {
        try {
            JSONArray input = new JSONArray();
            StringBuilder historySeed = new StringBuilder();
            for (BatchRequest r : chunk) {
                String key = BankStatementRuleClassifier.buildDedupeKey(r.type, r.merchant, r.summary);
                List<BatchRequest> bucket = grouped.get(key);
                String safeMerchant = AiPrivacySanitizer.sanitizeForCloudAi(r.merchant);
                String safeSummary = AiPrivacySanitizer.sanitizeForCloudAi(r.summary);
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("merchant", safeMerchant);
                o.put("summary", safeSummary);
                o.put("amount", r.amount);
                if (bucket != null && bucket.size() > 1) {
                    o.put("count", bucket.size());
                }
                o.put("time", r.time > 0 ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new java.util.Date(r.time)) : "");
                o.put("type", r.type);
                o.put("sourceCategory", r.sourceCategory);
                input.put(o);
                if (historySeed.length() < 500) historySeed.append(' ').append(safeMerchant).append(' ').append(safeSummary);
            }
            StringBuilder prompt = new StringBuilder();
            prompt.append("下面是一批已经从账单文件中解析出的去重记录。请逐条结合商户、摘要、金额、频次(count)、时间与来源平台分类提示，重新判断最准确的当前启用科目。");
            prompt.append("\n银行流水专项规则：");
            prompt.append("\n1. 活期/定期理财本金申赎（如朝朝宝、代销理财快赎、申购/赎回）、同名互转、数字人民币兑换、信用还款（花呗/支付宝信贷待还款/京东白条/信用卡还款）属于内部流转，必须判为 type=2、category=\"资产互转\"、isTransfer=true。");
            prompt.append("\n2. 银行鼓励金、活动现金红包、体验金收益、理财分红属于真实收入（type=1）。");
            prompt.append("\n3. 遇到学校/学院/单位统一收款抬头时，优先按后缀场所词分类（食堂→餐饮，体育馆/游泳馆→运动，校医院→医疗，超市→购物/日用百货）；无后缀时结合金额与频次判断（高频小额偏向餐饮，大额请降低 confidence）。");
            prompt.append("\n4. 尽量穿透工商主体名称还原实际消费场景（如“XX餐饮管理”“XX电子商务”“XX交运信息”）。");
            if (!TextUtils.isEmpty(sanitizedHint)) {
                prompt.append("\n用户补充说明 / 分类纠正要求（请优先遵循）：").append(sanitizedHint);
            }
            prompt.append("\n必须原样返回相同数量的 JSON 数组，每项包含 id，并给出 merchant、summary、amount、time、dateExplicit、type、category、subCategory、confidence、reason、candidates、status、orderId、transactionId；每笔 ID 必须属于该记录，无法区分时留空。");
            prompt.append("\n不要合并或遗漏记录；无法判断的记录降低 confidence；只能使用系统提示词中列出的分类。");
            appendHistory(prompt, context, historySeed.toString(), "", -1);
            prompt.append("\n待分类记录：\n").append(input.toString());
            String reply = client.completeTextFast(systemPrompt, prompt.toString(), 0);
            List<TransactionDraft> drafts = client.parseDrafts(context, reply);
            boolean sameCount = drafts.size() == chunk.size();
            synchronized (out) {
                for (int i = 0; i < drafts.size(); i++) {
                    TransactionDraft d = drafts.get(i);
                    prepareDraft(context, d, -1);
                    String id = d.externalId;
                    // 只有返回数量与请求一致时才允许按顺序兜底对齐；否则宁可缺失进待确认，也不能把分类错配给另一条账单。
                    if (TextUtils.isEmpty(id) && sameCount && i < chunk.size()) id = chunk.get(i).id;
                    if (!TextUtils.isEmpty(id)) {
                        BatchRequest rep = null;
                        for (BatchRequest cr : chunk) {
                            if (id.equals(cr.id)) { rep = cr; break; }
                        }
                        if (rep != null) {
                            String key = BankStatementRuleClassifier.buildDedupeKey(rep.type, rep.merchant, rep.summary);
                            List<BatchRequest> bucket = grouped.get(key);
                            if (bucket != null) {
                                for (BatchRequest member : bucket) {
                                    out.put(member.id, d);
                                }
                                continue;
                            }
                        }
                        out.put(id, d);
                    }
                }
            }
        } catch (Throwable t) {
            // 单批失败不阻塞其他批次；记录日志便于排查网络/鉴权/解析问题，缺失项由调用方进入待确认队列。
            android.util.Log.w("AutoAccountingClassifier",
                    "classifyBatch chunk failed (size=" + chunk.size() + "): "
                            + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage()));
        }
        int processed = Math.min(total, processedCounter.addAndGet(chunk.size()));
        if (progressListener != null) {
            try { progressListener.onProgress(processed, total); } catch (Throwable ignored) {}
        }
    }

    private static void appendHistory(StringBuilder prompt, Context context, String rawText,
                                      String knownMerchant, int knownType) {
        try {
            String hints = AccountingHistoryProvider.buildPromptHints(context, rawText, knownType);
            if (!TextUtils.isEmpty(hints)) prompt.append("\n").append(hints);
            if (!TextUtils.isEmpty(knownMerchant)) {
                com.example.budgetapp.util.autotrack.MerchantCategoryMemory.Entry mem =
                        com.example.budgetapp.util.autotrack.MerchantCategoryMemory.lookup(context, knownType, knownMerchant);
                if (mem != null && !TextUtils.isEmpty(mem.category)) {
                    prompt.append("\n用户确认过的同商户分类：").append(mem.category);
                    if (!TextUtils.isEmpty(mem.subCategory)) prompt.append("/").append(mem.subCategory);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** 分类树硬校验：不在启用树中的分类不保留；无有效科目时使用既有兜底桶并压低置信度。 */
    public static void prepareDraft(Context context, TransactionDraft d, int knownType) {
        if (d == null) return;
        if (d.type < 0 || d.type > 2) {
            if (knownType == 0 || knownType == 1) d.type = knownType;
        }
        d.confidence = clamp(d.confidence);
        if (TextUtils.isEmpty(d.merchant)) d.merchant = d.note == null ? "" : d.note;
        if (TextUtils.isEmpty(d.summary)) d.summary = "";
        if (TextUtils.isEmpty(d.note)) d.note = !TextUtils.isEmpty(d.merchant) ? d.merchant : d.summary;
        if (d.type != 0 && d.type != 1) return;

        try {
            Map<String, List<String>> tree = DefaultCategoryRules.buildActiveTree(context, d.type);
            String cat = d.category == null ? "" : d.category.trim();
            String sub = d.subCategory == null ? "" : d.subCategory.trim();
            boolean inTree = isCategoryInTree(tree, cat);
            if (!inTree) {
                String[] mapped = CategoryTreeMapper.map(d.type, cat, sub, tree);
                if (mapped != null && mapped.length >= 2 && isCategoryInTree(tree, mapped[0])) {
                    cat = mapped[0];
                    sub = mapped[1] == null ? "" : mapped[1].trim();
                    d.categoryFallback = false;
                    inTree = true;
                } else {
                    String[] fallback = DecisionEngine.chooseFallbackCategory(d.type, tree);
                    cat = fallback == null ? "" : fallback[0];
                    sub = fallback == null || fallback.length < 2 ? "" : fallback[1];
                    d.categoryFallback = true;
                    d.confidence = Math.min(d.confidence, 0.49d);
                    inTree = isCategoryInTree(tree, cat);
                }
            }
            if (inTree) {
                List<String> subs = tree.get(cat);
                boolean subEnabled = CategoryManager.isSubCategoryEnabled(context);
                if (!subEnabled) sub = "";
                else if (!sub.isEmpty() && (subs == null || !subs.contains(sub))) sub = "";
            } else {
                sub = "";
            }
            d.category = cat;
            d.subCategory = sub;
        } catch (Throwable ignored) {
            d.categoryFallback = true;
            d.confidence = Math.min(d.confidence, 0.49d);
        }
    }

    public static boolean isCategoryInTree(Map<String, List<String>> tree, String category) {
        if (tree == null || category == null) return false;
        String c = category.trim();
        return !c.isEmpty() && !"自定义".equals(c) && tree.containsKey(c);
    }

    public static boolean isFallbackBucket(Context context, int type, String category, String subCategory) {
        String c = category == null ? "" : category.trim();
        String s = subCategory == null ? "" : subCategory.trim();
        if ("其他".equals(c) || "其他收入".equals(c) || "杂项".equals(c)) return true;
        try {
            Map<String, List<String>> tree = DefaultCategoryRules.buildActiveTree(context, type);
            String[] fb = DecisionEngine.chooseFallbackCategory(type, tree);
            if (fb != null && fb.length > 0 && c.equals(fb[0])) {
                return fb.length < 2 || fb[1] == null || fb[1].isEmpty() || fb[1].equals(s);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static BatchRequest batchRequest(String id, String merchant, String summary, double amount,
                                            long time, int type, String sourceCategory) {
        return new BatchRequest(id, merchant, summary, amount, time, type, sourceCategory);
    }

    private static double clamp(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return 0d;
        return Math.max(0d, Math.min(1d, v));
    }
}
