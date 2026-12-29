package com.example.budgetapp.vector;

import android.content.Context;
import android.util.Log;

import com.example.budgetapp.util.CategoryManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 层级联合打分（需求文档 FR-4）。
 *
 * 候选集是 (一级, 二级) 二元组，一级与二级分别判定：
 *   一级分 = γ × 一级锚点 + (1-γ) × 该一级下所有二级样本的最高分
 *   二级分 = β × 二级锚点 + (1-β) × 样本分,  β 随样本数衰减
 *
 * 一级未达阈值 → 整体走兜底，二级留空（D10：宁空不猜）。
 */
public final class CategoryPredictor {

    private static final String TAG = "CategoryPredictor";

    /** "自定义" 是 UI 占位分类，不作为预测目标 */
    private static final String PLACEHOLDER = "自定义";

    public static final class Prediction {
        public String category;
        public String subCategory;
        public float score;
        public float subScore;
        /** 0=向量 1=兜底 */
        public int source;

        @Override
        public String toString() {
            return category + (subCategory == null || subCategory.isEmpty() ? "" : " > " + subCategory)
                    + " (" + String.format("%.3f", score) + "/" + String.format("%.3f", subScore) + ")";
        }
    }

    private CategoryPredictor() {
    }

    /**
     * 是否具备预测条件。
     *
     * **注意：这里绝对不能查数据库。** 本方法会被无障碍的 showConfirmWindow 调用，
     * 而它在主线程执行；Room 默认禁止主线程访问，会抛异常并导致永远走兜底分类。
     * 向量库是否有样本，交给后台线程里的 {@link #predict} 判断。
     */
    public static boolean isAvailable(Context ctx) {
        try {
            if (!VectorConfig.isEnabled(ctx)) return false;
            BgeEmbedder embedder = BgeEmbedder.get(ctx);
            if (!embedder.isReady()) {
                // 顺手预热，下次记账就能用上
                embedder.warmUpAsync();
                return false;
            }
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "isAvailable check failed", e);
            return false;
        }
    }

    /**
     * 预测。任何异常或条件不足都返回 null，调用方走兜底分类。
     * 必须在后台线程调用（内部含推理，最多阻塞 PREDICT_TIMEOUT_MS）。
     */
    public static Prediction predict(Context ctx, String rawText, int type) {
        if (type != 0 && type != 1) return null;
        try {
            if (!VectorConfig.isEnabled(ctx)) return null;

            String core = TextNormalizer.clean(rawText);
            if (!TextNormalizer.isUsable(core)) return null;

            BgeEmbedder embedder = BgeEmbedder.get(ctx);
            if (!embedder.isReady()) {
                embedder.warmUpAsync();
                return null;
            }

            float[] q = embedder.embedWithTimeout(core, VectorConfig.PREDICT_TIMEOUT_MS);
            if (q == null) {
                Log.w(TAG, "embed timeout/unavailable, fallback");
                return null;
            }

            CategoryVectorStore store = CategoryVectorStore.get(ctx);
            CategoryVectorStore.Index idx = store.index(ctx, type);

            List<String> cats = (type == 1)
                    ? CategoryManager.getIncomeCategories(ctx)
                    : CategoryManager.getExpenseCategories(ctx);

            return decide(ctx, store, idx, q, type, cats, core);
        } catch (Throwable e) {
            Log.e(TAG, "predict failed", e);
            return null;
        }
    }

    private static Prediction decide(Context ctx, CategoryVectorStore store,
                                     CategoryVectorStore.Index idx, float[] q,
                                     int type, List<String> cats, String coreText) {
        float alpha = VectorConfig.alpha(ctx);
        float gamma = VectorConfig.gamma(ctx);
        float tHigh = VectorConfig.high(ctx);
        float tLow = VectorConfig.low(ctx);

        // ---------- 1. 细分类样本分 ----------
        Map<String, Float> pairScore = new HashMap<>();   // key: cat|sub
        Map<String, Integer> pairCount = new HashMap<>();
        Map<String, Float> parentRawSim = new HashMap<>(); // key: cat -> max raw cosine sim
        for (int i = 0; i < idx.size; i++) {
            String cat = idx.cats[i];
            String sub = idx.subs[i];
            float sim = CategoryVectorStore.dot(idx.vectors[i], q);
            if (!Float.isFinite(sim) || sim < 0f) sim = 0f;
            if (sim > 1f) sim = 1f;
            Float oldRaw = parentRawSim.get(cat);
            if (oldRaw == null || sim > oldRaw) parentRawSim.put(cat, sim);
            double weight = Float.isFinite(idx.weights[i]) ? Math.max(0.0, idx.weights[i]) : 0.0;
            double pop = 1.0 + 0.1 * Math.log(1.0 + Math.max(0, idx.hits[i]));
            float s = (float) Math.min(1.0, Math.max(0.0, sim * sim * weight * pop));
            String key = cat + "|" + sub;
            Float old = pairScore.get(key);
            if (old == null || s > old) pairScore.put(key, s);
            Integer c = pairCount.get(key);
            pairCount.put(key, c == null ? 1 : c + 1);
        }

        // ---------- 2. 一级聚合 ----------
        Map<String, Float> parentSample = new HashMap<>();
        for (Map.Entry<String, Float> e : pairScore.entrySet()) {
            String cat = e.getKey().substring(0, e.getKey().indexOf('|'));
            Float old = parentSample.get(cat);
            if (old == null || e.getValue() > old) parentSample.put(cat, e.getValue());
        }

        String bestCat = null;
        float bestCatScore = -1f;
        String secondCat = null;
        float secondCatScore = -1f;

        List<String> candidates = new ArrayList<>();
        if (cats != null) {
            for (String c : cats) {
                if (c == null || c.isEmpty() || PLACEHOLDER.equals(c)) continue;
                candidates.add(c);
            }
        }

        for (String cat : candidates) {
            Float ps = parentSample.get(cat);
            float samplePart = ps == null ? 0f : ps;

            float[] anchor = store.anchor(ctx, type, cat, "");
            float score;
            if (anchor != null) {
                float anchorScore = dotNormalized(anchor, q);
                if (!Float.isFinite(anchorScore) || anchorScore < 0f) anchorScore = 0f;
                if (anchorScore > 1f) anchorScore = 1f;
                if (samplePart <= 0f) {
                    // 本机无历史样本时禁止纯锚点零样本硬猜，避免未平方的锚点分反超真实样本抢答
                    score = 0f;
                } else {
                    score = Math.min(1f, Math.max(0f, gamma * anchorScore + (1 - gamma) * samplePart));
                }
            } else {
                score = Float.isFinite(samplePart) ? Math.min(1f, Math.max(0f, samplePart)) : 0f;
            }

            if (score > bestCatScore) {
                secondCatScore = bestCatScore;
                secondCat = bestCat;
                bestCatScore = score;
                bestCat = cat;
            } else if (score > secondCatScore) {
                secondCatScore = score;
                secondCat = cat;
            }
        }

        if (bestCat == null || bestCatScore <= 0) return null;

        // ---------- 3. 一级阈值判定 ----------
        float bestRawSim = parentRawSim.containsKey(bestCat) ? parentRawSim.get(bestCat) : 0f;
        boolean catAccepted;
        if (bestRawSim < 0.65f) {
            // 要求存在真实高相似历史样本，过滤单字蹭分抢答，未达标时放行给后续规则/AI
            catAccepted = false;
        } else if (bestCatScore >= tHigh) {
            catAccepted = true;
        } else if (bestCatScore >= tLow && (bestCatScore - Math.max(0, secondCatScore)) >= 0.05f) {
            catAccepted = true;
        } else {
            catAccepted = false;
        }

        if (!catAccepted) {
            Log.d(TAG, "reject: best=" + bestCat + " " + bestCatScore + " second=" + secondCat + " " + secondCatScore);
            return null;
        }

        Prediction p = new Prediction();
        p.category = bestCat;
        p.score = bestCatScore;
        p.source = 0;

        // ---------- 4. 二级判定 ----------
        p.subCategory = "";
        p.subScore = 0f;

        if (!VectorConfig.predictSubEnabled(ctx) || !CategoryManager.isSubCategoryEnabled(ctx)) {
            return p;
        }

        List<String> subs = CategoryManager.getSubCategories(ctx, bestCat);
        if (subs == null || subs.isEmpty()) {
            return p;
        }

        float tSubHigh = VectorConfig.subHigh(ctx);
        float tSubLow = VectorConfig.subLow(ctx);

        String bestSub = null;
        float bestSubScore = -1f;
        int bestSubCount = 0;
        String secondSub = null;
        float secondSubScore = -1f;

        for (String sub : subs) {
            if (sub == null || sub.isEmpty()) continue;
            String key = bestCat + "|" + sub;
            Float ps = pairScore.get(key);
            float samplePart = ps == null ? 0f : ps;
            Integer cntObj = pairCount.get(key);
            int cnt = cntObj == null ? 0 : cntObj;

            float[] anchor = store.anchor(ctx, type, bestCat, sub);
            float beta = alpha * Math.min(1f, 3f / (1f + cnt));
            float score;
            if (anchor != null) {
                float anchorScore = dotNormalized(anchor, q);
                if (anchorScore < 0) anchorScore = 0;
                if (cnt == 0) {
                    // 零样本细分类禁止纯锚点硬猜，避免未平方锚点分反超真实样本
                    score = 0f;
                } else {
                    score = beta * anchorScore + (1 - beta) * samplePart;
                }
            } else {
                score = samplePart;
            }

            // 小样本降权：样本 < 5 时随样本数单调递增（1 条低于 4 条），避免单条噪声被放大
            if (cnt > 0 && cnt < 5) {
                score *= (float) Math.sqrt(cnt / 5.0);
            }

            if (score > bestSubScore) {
                secondSubScore = bestSubScore;
                secondSub = bestSub;
                bestSubScore = score;
                bestSub = sub;
                bestSubCount = cnt;
            } else if (score > secondSubScore) {
                secondSubScore = score;
                secondSub = sub;
            }
        }

        if (bestSub == null || bestSubScore <= 0) return p;

        // margin 0.06 来自实测：二级误差多为“高置信错误”（同一商户堂食/外卖标签矛盾），
        // 提高阈值只能牺牲覆盖率、换不来精确率，所以这里只做小幅领先约束。
        com.example.budgetapp.recognition.SubcategoryPolicy.Decision subDecision =
                com.example.budgetapp.recognition.SubcategoryPolicy.decide(
                        type, bestCat, bestSub, bestSubCount, bestSubScore, secondSubScore,
                        tSubHigh, tSubLow, 0.06f);
        boolean subAccepted = subDecision.accepted;

        if (subAccepted) {
            // 分类体系元数据：跨大类子类必须有上下文词，且不能被否定词否决。
            if (!com.example.budgetapp.recognition.CategoryTaxonomy.allowsText(type, bestCat, bestSub, coreText)) {
                subAccepted = false;
                Log.d(TAG, "sub reject by taxonomy: " + bestCat + "/" + bestSub);
            }
        }
        if (subAccepted) {
            p.subCategory = bestSub;
            p.subScore = bestSubScore;
        } else {
            Log.d(TAG, "sub reject: " + bestSub + " " + bestSubScore + " vs " + secondSub + " " + secondSubScore
                    + " samples=" + bestSubCount + " highOnly=" + subDecision.highConfidenceOnly);
        }
        return p;
    }

    private static float dotNormalized(float[] a, float[] b) {
        int n = Math.min(a.length, b.length);
        float sum = 0;
        for (int i = 0; i < n; i++) sum += a[i] * b[i];
        return sum;
    }

    // ==================== 预训练兜底安全门（纯函数，供预训练兜底与测试使用） ====================

    private static final java.util.Set<String> BROAD_NOISE_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "微信支付", "支付宝", "个人转账", "微信转账", "二维码收款", "群收款",
            "淘宝订单", "美团订单", "消费支出", "在线支付", "扫码支付", "收款码"
    ));

    private static final java.util.Set<String> GENERIC_AI_CATEGORIES = new java.util.HashSet<>(java.util.Arrays.asList(
            "其他", "待分类", "杂项"
    ));

    /**
     * 纯支付/平台宽泛短语（不带具体商户）不触发预训练种子；一旦附带具体商户（如「微信支付 肯德基」）则不算纯噪声。
     */
    public static boolean isBroadNoiseForSeed(String note) {
        if (note == null) return false;
        return BROAD_NOISE_WORDS.contains(note.trim());
    }

    /**
     * 预训练兜底分类必须是当前启用的一级分类，且不能是占位分类或支付渠道词。
     */
    public static boolean isAcceptablePresetCategory(String category, java.util.List<String> enabledCategories) {
        if (category == null) return false;
        String c = category.trim();
        if (c.isEmpty() || PLACEHOLDER.equals(c)) return false;
        if (SampleFilter.isExcludedChannelCategory(c)) return false;
        return enabledCategories != null && enabledCategories.contains(c);
    }

    /**
     * 预训练兜底与 AI 具体分类冲突时的让位判定：
     * - 本机向量学习命中（fromPreset=false）绝不让位；
     * - 预训练兜底 + AI 给出启用列表内的具体非泛化分类 + 预训练置信度低于 0.78 时，让位给 AI。
     */
    public static boolean shouldPresetYieldToAi(boolean fromPreset, String aiCategory,
                                                java.util.List<String> enabledCategories, float presetConfidence) {
        if (!fromPreset) return false;
        if (aiCategory == null) return false;
        String c = aiCategory.trim();
        if (c.isEmpty() || GENERIC_AI_CATEGORIES.contains(c)) return false;
        if (enabledCategories == null || !enabledCategories.contains(c)) return false;
        return presetConfidence < 0.78f;
    }
}
