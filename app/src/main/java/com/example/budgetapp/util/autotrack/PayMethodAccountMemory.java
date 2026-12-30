package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.recognition.AssetAccountRules;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 「支付方式原文 → 资产账户」强记忆：把用户在自动记账确认窗里手动改过的账户选择持久化，
 * 下次遇到同一支付方式时优先给出上次确认过的账户。
 *
 * <p>键为经 {@link AssetAccountRules} 规范后的支付方式（剔除红包/立减/券等营销片段），
 * 纯优惠串与占位词不记忆；只在用户主动改选账户（与自动匹配结果不同）时写入，
 * 避免把默认资产兜底学成固定映射。</p>
 */
public final class PayMethodAccountMemory {

    private static final String PREF_NAME = "autotrack_pay_method_memory";
    private static final String KEY_ENTRIES = "entries";
    private static final int MAX_ENTRIES = 200;
    private static final int MAX_PAY_TEXT_LEN = 80;

    public static final class Entry {
        public final String key;
        public final String payText;
        public final int assetId;
        public final long updatedAt;
        public final int hitCount;

        Entry(String key, String payText, int assetId, long updatedAt, int hitCount) {
            this.key = key == null ? "" : key;
            this.payText = payText == null ? "" : payText;
            this.assetId = assetId;
            this.updatedAt = updatedAt;
            this.hitCount = Math.max(1, hitCount);
        }
    }

    private static final Object LOCK = new Object();
    private static Map<String, Entry> cache;
    /** 磁盘读取/解析失败时置位，防止后续写入用空内存态覆写原有历史数据。 */
    private static boolean loadCorrupted;

    private PayMethodAccountMemory() {
    }

    /** 纯逻辑：把支付方式原文归一化为记忆键；纯优惠 / 占位 / 无法识别归属时返回空串。 */
    public static String memoryKey(String rawPayMethod, String sourcePackage) {
        String channel = channelOfPackage(sourcePackage);
        String raw = rawPayMethod == null ? "" : rawPayMethod.trim();
        if (raw.isEmpty()) return "";
        // 无渠道上下文时「余额 / 默认资产」这类泛化词无法确定对应哪个账户，不建立记忆避免跨应用串账户。
        if (channel.isEmpty() && ("余额".equals(raw) || "可用余额".equals(raw)
                || "默认资产".equals(raw) || "默认账户".equals(raw))) {
            return "";
        }
        String canonical = AssetAccountRules.canonicalAssetName(raw, channel);
        if (canonical == null || canonical.isEmpty()) return "";
        return canonical.trim().toLowerCase(Locale.ROOT);
    }

    /** 包名 → AssetAccountRules 渠道标识；与 AutoAssetManager 的渠道推断口径保持一致。 */
    static String channelOfPackage(String sourcePackage) {
        if (sourcePackage == null) return "";
        String lower = sourcePackage.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("tencent.mm") || lower.contains("wechat")) {
            return AssetAccountRules.CHANNEL_WECHAT;
        }
        if (lower.contains("alipay")) {
            return AssetAccountRules.CHANNEL_ALIPAY;
        }
        return "";
    }

    /** 查询支付方式对应的已确认账户；未命中返回 null。 */
    public static Entry lookup(Context context, String rawPayMethod, String sourcePackage) {
        if (context == null) return null;
        String key = memoryKey(rawPayMethod, sourcePackage);
        if (key.isEmpty()) return null;
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(context.getApplicationContext());
            Entry e = map.get(key);
            if (e != null) {
                Entry bumped = new Entry(e.key, e.payText, e.assetId, e.updatedAt, e.hitCount + 1);
                map.put(key, bumped);
                if (bumped.hitCount % 5 == 0) {
                    persistLocked(context.getApplicationContext(), map);
                }
                e = bumped;
            }
            return e;
        }
    }

    /** 记录用户确认过的「支付方式 → 账户」映射。 */
    public static void remember(Context context, String rawPayMethod, String sourcePackage, int assetId) {
        if (context == null || assetId <= 0) return;
        String key = memoryKey(rawPayMethod, sourcePackage);
        if (key.isEmpty()) return;
        String payText = rawPayMethod == null ? "" : rawPayMethod.trim();
        if (payText.length() > MAX_PAY_TEXT_LEN) {
            payText = payText.substring(0, MAX_PAY_TEXT_LEN);
        }
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(app);
            Entry prev = map.get(key);
            int nextHits = prev != null ? prev.hitCount + 1 : 1;
            String nextText = payText.isEmpty() && prev != null ? prev.payText : payText;
            map.put(key, new Entry(key, nextText, assetId, System.currentTimeMillis(), nextHits));
            trimLocked(map);
            persistLocked(app, map);
        }
    }

    /** 移除单条记忆（设置页管理用）。 */
    public static void removeByKey(Context context, String key) {
        if (context == null || key == null || key.isEmpty()) return;
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(app);
            if (map.remove(key) != null) {
                persistLocked(app, map);
            }
        }
    }

    /** 列出全部记忆（按最近更新时间倒序）。 */
    public static List<Entry> getAll(Context context) {
        if (context == null) return Collections.emptyList();
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(context.getApplicationContext());
            List<Entry> list = new ArrayList<>(map.values());
            Collections.sort(list, new Comparator<Entry>() {
                @Override
                public int compare(Entry a, Entry b) {
                    if (a.updatedAt != b.updatedAt) return Long.compare(b.updatedAt, a.updatedAt);
                    return a.key.compareTo(b.key);
                }
            });
            return list;
        }
    }

    /** 账户合并/撤销时把指向旧账户的支付方式记忆重映射到新账户。 */
    public static void remapAssetId(Context context, int fromAssetId, int toAssetId) {
        if (context == null || fromAssetId <= 0 || toAssetId <= 0 || fromAssetId == toAssetId) return;
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(app);
            boolean changed = false;
            for (Map.Entry<String, Entry> entry : map.entrySet()) {
                Entry e = entry.getValue();
                if (e != null && e.assetId == fromAssetId) {
                    entry.setValue(new Entry(e.key, e.payText, toAssetId, e.updatedAt, e.hitCount));
                    changed = true;
                }
            }
            if (changed) persistLocked(app, map);
        }
    }

    /** 清空全部记忆（测试或数据清理用）。 */
    public static void clear(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            cache = new HashMap<>();
            loadCorrupted = false;
            try {
                app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                        .edit().remove(KEY_ENTRIES).apply();
            } catch (Exception ignored) {
            }
        }
    }

    private static Map<String, Entry> loadLocked(Context context) {
        if (cache != null) return cache;
        Map<String, Entry> map = new HashMap<>();
        try {
            SharedPreferences sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(sp.getString(KEY_ENTRIES, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = o.optString("k", "");
                int assetId = o.optInt("a", 0);
                if (k.isEmpty() || assetId <= 0) continue;
                map.put(k, new Entry(k, o.optString("p", ""), assetId,
                        o.optLong("t", 0L), o.optInt("h", 1)));
            }
            trimLocked(map);
            loadCorrupted = false;
        } catch (Exception ignored) {
            loadCorrupted = true;
        }
        cache = map;
        return cache;
    }

    private static void persistLocked(Context context, Map<String, Entry> map) {
        if (loadCorrupted) return;
        try {
            JSONArray arr = new JSONArray();
            for (Map.Entry<String, Entry> e : map.entrySet()) {
                Entry v = e.getValue();
                JSONObject o = new JSONObject();
                o.put("k", e.getKey());
                o.put("p", v.payText);
                o.put("a", v.assetId);
                o.put("t", v.updatedAt);
                o.put("h", v.hitCount);
                arr.put(o);
            }
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_ENTRIES, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private static void trimLocked(Map<String, Entry> map) {
        while (map.size() > MAX_ENTRIES) {
            String coldestKey = null;
            int minHits = Integer.MAX_VALUE;
            long oldest = Long.MAX_VALUE;
            for (Map.Entry<String, Entry> e : map.entrySet()) {
                Entry v = e.getValue();
                if (v.hitCount < minHits || (v.hitCount == minHits && v.updatedAt < oldest)) {
                    minHits = v.hitCount;
                    oldest = v.updatedAt;
                    coldestKey = e.getKey();
                }
            }
            if (coldestKey == null) break;
            map.remove(coldestKey);
        }
    }
}
