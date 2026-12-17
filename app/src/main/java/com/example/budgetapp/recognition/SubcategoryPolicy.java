package com.example.budgetapp.recognition;

/**
 * 二级分类自动预测的阈值/拒识策略。
 *
 * <p>把原先写死在 CategoryPredictor 里的 high/low/margin 判定抽出来，
 * 并叠加分类体系元数据：兜底二级不自动预测；跨大类子类需要更多样本并提高阈值；
 * 样本数不足时只接受高置信结果，否则回退到一级。</p>
 */
public final class SubcategoryPolicy {

    public static final class Decision {
        public final boolean accepted;
        public final boolean highConfidenceOnly;
        public final int minSamples;
        public final float highThreshold;
        public final float lowThreshold;

        Decision(boolean accepted, boolean highConfidenceOnly, int minSamples,
                 float highThreshold, float lowThreshold) {
            this.accepted = accepted;
            this.highConfidenceOnly = highConfidenceOnly;
            this.minSamples = minSamples;
            this.highThreshold = highThreshold;
            this.lowThreshold = lowThreshold;
        }
    }

    private SubcategoryPolicy() {
    }

    public static Decision decide(int type, String parent, String sub, int sampleCount,
                                  float score, float secondScore,
                                  float baseHigh, float baseLow, float margin) {
        CategoryTaxonomy.Meta meta = CategoryTaxonomy.metaOf(type, parent, sub);
        if (!meta.autoPredict) {
            return new Decision(false, true, meta.minSamplesForAutoSub,
                    baseHigh + meta.thresholdDelta, baseLow + meta.thresholdDelta);
        }
        float high = baseHigh + meta.thresholdDelta;
        float low = baseLow + meta.thresholdDelta;
        boolean highOnly = sampleCount < meta.minSamplesForAutoSub;

        boolean accepted;
        if (score >= high) {
            accepted = true;
        } else if (!highOnly && score >= low && (score - Math.max(0f, secondScore)) >= margin) {
            accepted = true;
        } else {
            accepted = false;
        }
        return new Decision(accepted, highOnly, meta.minSamplesForAutoSub, high, low);
    }
}
