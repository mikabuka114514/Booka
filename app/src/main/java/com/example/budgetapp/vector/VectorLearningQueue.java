package com.example.budgetapp.vector;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.CategoryVector;
import com.example.budgetapp.database.CategoryVectorDao;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 学习入队器（需求文档 FR-5.5 / FR-5.7 / FR-6）。
 *
 * 记账保存、应用内改分类、删除账单都往这里投递，由单线程异步消费：
 *   - 队列持久化在 SharedPreferences，进程被杀不丢
 *   - 60 秒内同文本只入队一次，避免无障碍高频触发造成重复学习
 *   - 任何失败都静默，绝不影响记账主流程
 */
public final class VectorLearningQueue {

    private static final String TAG = "VectorLearningQueue";
    private static final String PREF = "vector_queue_prefs";
    private static final String KEY_PENDING = "pending";
    private static final int MAX_PENDING = 200;

    private static volatile VectorLearningQueue INSTANCE;

    private final Context ctx;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vector-learn");
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    /** 最近入队的文本 hash → 时间戳 */
    private final Map<String, Long> recent = new HashMap<>();

    private VectorLearningQueue(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public static VectorLearningQueue get(Context ctx) {
        if (INSTANCE == null) {
            synchronized (VectorLearningQueue.class) {
                if (INSTANCE == null) {
                    INSTANCE = new VectorLearningQueue(ctx);
                }
            }
        }
        return INSTANCE;
    }

    /** 一条待学习样本 */
    public static final class Sample {
        public String note;
        public int type;
        public String category;
        public String subCategory;
        public int source;
        public int transactionId;
        /** 系统当时建议的分类，用于判断用户是否修正 */
        public String suggestedCategory;
        public String suggestedSub;

        public Sample(String note, int type, String category, String subCategory,
                      int source, int transactionId) {
            this.note = note;
            this.type = type;
            this.category = category;
            this.subCategory = subCategory;
            this.source = source;
            this.transactionId = transactionId;
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("n", note == null ? "" : note);
                o.put("t", type);
                o.put("c", category == null ? "" : category);
                o.put("s", subCategory == null ? "" : subCategory);
                o.put("src", source);
                o.put("tx", transactionId);
                o.put("sc", suggestedCategory == null ? "" : suggestedCategory);
                o.put("ss", suggestedSub == null ? "" : suggestedSub);
            } catch (Exception ignored) {
            }
            return o;
        }

        static Sample fromJson(JSONObject o) {
            Sample s = new Sample(o.optString("n"), o.optInt("t"), o.optString("c"),
                    o.optString("s"), o.optInt("src"), o.optInt("tx"));
            s.suggestedCategory = o.optString("sc");
            s.suggestedSub = o.optString("ss");
            return s;
        }
    }

    // ==================== 投递 ====================

    /** 保存账单后调用 */
    public void enqueueSaved(String note, int type, String category, String subCategory,
                             int source, int transactionId,
                             String suggestedCategory, String suggestedSub) {
        if (!VectorConfig.isEnabled(ctx)) return;
        if (type != 0 && type != 1) return;
        try {
            Sample s = new Sample(note, type, category, subCategory, source, transactionId);
            s.suggestedCategory = suggestedCategory;
            s.suggestedSub = suggestedSub;
            submit(s);
        } catch (Throwable e) {
            Log.w(TAG, "enqueue failed", e);
        }
    }

    /** 应用内修改分类后调用（FR-6） */
    public void enqueueRelabel(int transactionId, String note, int type,
                               String category, String subCategory, boolean textChanged) {
        // 强纠正：先安置目标分类幸存样本，再清理冲突旧样本并加权，避免上游先删后改导致样本丢失
        if (transactionId <= 0) return;
        if (!VectorConfig.isEnabled(ctx)) return;
        if (type != 0 && type != 1) return;
        worker.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(ctx);
                CategoryVectorDao dao = db.categoryVectorDao();
                String cat = StrongCorrectionPlan.normalizeCategory(category);
                String core = TextNormalizer.clean(note);
                String safeNote = note == null ? "" : note;

                // 支付渠道词、固定场景（转账/借还等）、泛化占位分类或失效分类不参与消费向量学习，只清理该账单旧样本
                if (cat.isEmpty() || "自定义".equals(cat)
                        || com.example.budgetapp.recognition.DefaultCategoryRules.isGenericCategoryName(cat)
                        || SampleFilter.isExcludedChannelCategory(cat)
                        || SampleFilter.isFixedScene(cat)
                        || !SampleFilter.isCategoryValid(ctx, cat, type)
                        || !TextNormalizer.isUsable(core)) {
                    db.runInTransaction(() -> dao.deleteByTransactionId(transactionId));
                    CategoryVectorStore.get(ctx).invalidate(type);
                    return;
                }

                String sub = SampleFilter.normalizeSub(ctx, cat, subCategory);
                String hash = CategoryVectorStore.sha1(core);
                long now = System.currentTimeMillis();
                double strongWeight = VectorConfig.weightForSource(CategoryVector.SOURCE_MANUAL_FIX);

                // 向量推理放在 Room 写事务之外执行，避免 ONNX 推理长时间占用数据库写锁
                float[] vec = BgeEmbedder.get(ctx).embedSync(core);
                byte[] freshVecBytes = vec != null ? VectorCodec.encode(vec) : null;

                final boolean[] applied = {false};
                db.runInTransaction(() -> {
                    applied[0] = StrongCorrectionPlan.apply(
                            new StrongCorrectionPlan.Store() {
                                @Override
                                public CategoryVector findTarget(String h, int t, String c, String s) {
                                    return dao.find(h, t, c, s);
                                }

                                @Override
                                public List<CategoryVector> findByTransaction(int txId) {
                                    return dao.findAllByTransactionId(txId);
                                }

                                @Override
                                public void update(CategoryVector row) {
                                    dao.update(row);
                                }

                                @Override
                                public long insert(CategoryVector row) {
                                    return dao.insert(row);
                                }

                                @Override
                                public void deleteByIds(List<Integer> ids) {
                                    dao.deleteByIds(ids);
                                }

                                @Override
                                public void deleteConflictingByHash(String h, int t, String keepC, String keepS) {
                                    dao.deleteConflictingByHash(h, t, keepC, keepS);
                                }

                                @Override
                                public void boostStrongCorrection(int id, double weight, int source, int minHits, long time) {
                                    dao.boostStrongCorrection(id, weight, source, minHits, time);
                                }
                            },
                            transactionId, safeNote, type, cat, sub, hash, core,
                            freshVecBytes, strongWeight, CategoryVector.SOURCE_MANUAL_FIX,
                            VectorConfig.modelVersion(ctx), now);
                });

                if (applied[0]) {
                    CategoryVectorStore.get(ctx).invalidate(type);
                }
            } catch (Throwable e) {
                Log.w(TAG, "relabel failed", e);
            }
        });
    }

    /** 账单被删除后调用（FR-6.5） */
    public void enqueueDelete(int transactionId) {
        if (transactionId <= 0) return;
        worker.execute(() -> {
            try {
                AppDatabase.getDatabase(ctx).categoryVectorDao().deleteByTransactionId(transactionId);
                CategoryVectorStore.get(ctx).invalidateAll();
            } catch (Throwable e) {
                Log.w(TAG, "delete sample failed", e);
            }
        });
    }

    // ==================== 消费 ====================

    private void submit(Sample s) {
        String core = TextNormalizer.clean(s.note);
        if (!TextNormalizer.isUsable(core)) return;
        String hash = CategoryVectorStore.sha1(core);
        String recentKey = s.type + "|" + (s.category == null ? "" : s.category)
                + "|" + (s.subCategory == null ? "" : s.subCategory) + "|" + hash;

        synchronized (recent) {
            Long last = recent.get(recentKey);
            long now = System.currentTimeMillis();
            if (last != null && now - last < VectorConfig.LEARN_DEDUP_WINDOW_MS) {
                return;
            }
            recent.put(recentKey, now);
            if (recent.size() > 500) {
                long cutoff = now - VectorConfig.LEARN_DEDUP_WINDOW_MS;
                recent.entrySet().removeIf(e -> e.getValue() < cutoff);
            }
        }

        persist(s);
        worker.execute(this::drain);
    }

    private final Object pendingLock = new Object();

    private void persist(Sample s) {
        synchronized (pendingLock) {
            try {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                JSONArray arr = new JSONArray(sp.getString(KEY_PENDING, "[]"));
                if (arr.length() >= MAX_PENDING) {
                    // 队列满时淘汰最旧样本，保留新样本
                    JSONArray trimmed = new JSONArray();
                    int start = arr.length() - MAX_PENDING + 1;
                    for (int i = start; i < arr.length(); i++) {
                        trimmed.put(arr.opt(i));
                    }
                    arr = trimmed;
                }
                arr.put(s.toJson());
                sp.edit().putString(KEY_PENDING, arr.toString()).apply();
            } catch (Throwable e) {
                Log.w(TAG, "persist failed", e);
            }
        }
    }

    /** 进程重启后把遗留队列继续消费 */
    public void resumePending() {
        worker.execute(this::drain);
    }

    private void drain() {
        try {
            JSONArray snapshot;
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            synchronized (pendingLock) {
                String raw = sp.getString(KEY_PENDING, "[]");
                snapshot = new JSONArray(raw);
                if (snapshot.length() == 0) return;
            }

            BgeEmbedder embedder = BgeEmbedder.get(ctx);
            if (!embedder.isReady()) {
                embedder.warmUpAsync();
                return; // 模型未就绪，保留队列等下次
            }

            JSONArray remain = new JSONArray();
            int ok = 0;
            int processedCount = snapshot.length();
            for (int i = 0; i < processedCount; i++) {
                JSONObject o = snapshot.optJSONObject(i);
                if (o == null) continue;
                Sample s = Sample.fromJson(o);
                boolean done = process(embedder, s);
                if (done) ok++; else remain.put(o);
            }
            synchronized (pendingLock) {
                // 合并 drain 期间其他线程新入队的尾部样本，避免被覆盖丢失
                JSONArray latest = new JSONArray(sp.getString(KEY_PENDING, "[]"));
                if (latest.length() > processedCount) {
                    for (int i = processedCount; i < latest.length(); i++) {
                        JSONObject appended = latest.optJSONObject(i);
                        if (appended != null) remain.put(appended);
                    }
                }
                sp.edit().putString(KEY_PENDING, remain.toString()).apply();
            }
            if (ok > 0) {
                Log.i(TAG, "learned " + ok + " samples, " + remain.length() + " pending");
                CategoryVectorStore.get(ctx).trimToLimit(VectorConfig.MAX_SAMPLES);
            }
        } catch (Throwable e) {
            Log.w(TAG, "drain failed", e);
        }
    }

    private boolean process(BgeEmbedder embedder, Sample s) {
        StringBuilder core = new StringBuilder();
        SampleFilter.Reason reason = SampleFilter.check(ctx, s.note, s.category, s.type, core);
        if (reason != SampleFilter.Reason.OK) {
            return true; // 无效样本直接丢弃，不再重试
        }
        String sub = SampleFilter.normalizeSub(ctx, s.category, s.subCategory);
        float[] vec = embedder.embedSync(core.toString());
        if (vec == null) return false; // 推理失败，留待重试

        CategoryVector v = new CategoryVector(
                CategoryVectorStore.sha1(core.toString()),
                s.note, core.toString(), s.type, s.category, sub,
                VectorCodec.encode(vec),
                VectorConfig.weightForSource(s.source),
                s.source, VectorConfig.modelVersion(ctx),
                System.currentTimeMillis());
        v.transactionId = s.transactionId;

        CategoryVectorStore.get(ctx).addOrMerge(ctx, v);
        return true;
    }

    private static boolean eq(String a, String b) {
        return (a == null ? "" : a).equals(b == null ? "" : b);
    }
}
