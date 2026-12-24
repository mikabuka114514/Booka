package com.example.budgetapp.xiaoai;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.util.autotrack.AutoTrackConfirmItem;
import com.google.gson.Gson;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 轻量本地存储：
 * 1. 维护小米 bill_id -> 本地 Transaction.id 映射（防重 + 支持钱包详情原地补全）
 * 2. 维护基于「用户实时分类树指纹」的 AI 分类对齐缓存（分类一改自动失效）
 */
public final class XiaoAiBillStore {
    private static final String PREF_NAME = "xiaoai_bill_store";
    private static final String KEY_BILL_MAP = "bill_id_to_tx_id_json";
    private static final String KEY_CAT_CACHE_HASH = "cat_tree_hash";
    private static final String KEY_CAT_CACHE_MAP = "cat_align_cache_json";
    private static final String KEY_PENDING_CONFIRM_MAP = "pending_confirm_items_json";
    private static final int MAX_BILL_MAP_SIZE = 400;
    private static final int MAX_CAT_CACHE_SIZE = 200;
    private static final int MAX_PENDING_CONFIRM_SIZE = 30;
    private static final long PENDING_CONFIRM_TTL_MS = 30L * 60L * 1000L;
    private static final Gson GSON = new Gson();
    private static final Map<String, PendingConfirmEntry> PENDING_MEMORY = new LinkedHashMap<>();
    private static final Map<String, Long> RECENT_POPPED_BILL_IDS = new LinkedHashMap<String, Long>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
            return size() > 50;
        }
    };

    private static final class PendingConfirmEntry {
        long savedAt;
        AutoTrackConfirmItem item;

        PendingConfirmEntry(long savedAt, AutoTrackConfirmItem item) {
            this.savedAt = savedAt;
            this.item = item;
        }
    }

    private XiaoAiBillStore() {}

    public static synchronized int getLocalTxId(Context context, String billId) {
        if (context == null || billId == null || billId.isEmpty()) return -1;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONObject obj = new JSONObject(prefs.getString(KEY_BILL_MAP, "{}"));
            return obj.optInt(billId, -1);
        } catch (Exception e) {
            return -1;
        }
    }

    public static synchronized void bindBillId(Context context, String billId, int localTxId) {
        if (context == null || billId == null || billId.isEmpty() || localTxId <= 0) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONObject obj = new JSONObject(prefs.getString(KEY_BILL_MAP, "{}"));
            if (obj.length() >= MAX_BILL_MAP_SIZE) {
                Iterator<String> it = obj.keys();
                int removeCount = obj.length() - MAX_BILL_MAP_SIZE + 50;
                while (it.hasNext() && removeCount > 0) {
                    it.next();
                    it.remove();
                    removeCount--;
                }
            }
            obj.put(billId, localTxId);
            prefs.edit().putString(KEY_BILL_MAP, obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static synchronized JSONObject getCachedCategoryAlignment(Context context, String treeHash, String cacheKey) {
        if (context == null || treeHash == null || cacheKey == null || cacheKey.isEmpty()) return null;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String savedHash = prefs.getString(KEY_CAT_CACHE_HASH, "");
        if (!treeHash.equals(savedHash)) {
            // 用户修改了自定义分类树，自动失效旧缓存
            prefs.edit().putString(KEY_CAT_CACHE_HASH, treeHash).putString(KEY_CAT_CACHE_MAP, "{}").apply();
            return null;
        }
        try {
            JSONObject map = new JSONObject(prefs.getString(KEY_CAT_CACHE_MAP, "{}"));
            return map.optJSONObject(cacheKey);
        } catch (Exception e) {
            return null;
        }
    }

    public static synchronized void putCachedCategoryAlignment(Context context, String treeHash, String cacheKey,
                                                               String category, String subCategory) {
        if (context == null || treeHash == null || cacheKey == null || cacheKey.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            String savedHash = prefs.getString(KEY_CAT_CACHE_HASH, "");
            JSONObject map = treeHash.equals(savedHash)
                    ? new JSONObject(prefs.getString(KEY_CAT_CACHE_MAP, "{}"))
                    : new JSONObject();
            if (map.length() >= MAX_CAT_CACHE_SIZE) {
                Iterator<String> it = map.keys();
                int removeCount = map.length() - MAX_CAT_CACHE_SIZE + 30;
                while (it.hasNext() && removeCount > 0) {
                    it.next();
                    it.remove();
                    removeCount--;
                }
            }
            JSONObject entry = new JSONObject();
            entry.put("category", category != null ? category : "");
            entry.put("subCategory", subCategory != null ? subCategory : "");
            map.put(cacheKey, entry);
            prefs.edit()
                    .putString(KEY_CAT_CACHE_HASH, treeHash)
                    .putString(KEY_CAT_CACHE_MAP, map.toString())
                    .apply();
        } catch (Exception ignored) {}
    }

    /**
     * 暂存待确认的小爱卡片账单（点击卡片「查看」jump 到 budgetapp://xiaoai/open?bill_id=... 后弹出确认窗）。
     */
    public static synchronized void savePendingConfirmItem(Context context, String billId, AutoTrackConfirmItem item) {
        if (context == null || billId == null || billId.isEmpty() || item == null) return;
        long now = System.currentTimeMillis();
        PENDING_MEMORY.put(billId, new PendingConfirmEntry(now, item));
        while (PENDING_MEMORY.size() > MAX_PENDING_CONFIRM_SIZE) {
            Iterator<String> it = PENDING_MEMORY.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            } else {
                break;
            }
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONObject map = new JSONObject(prefs.getString(KEY_PENDING_CONFIRM_MAP, "{}"));
            pruneExpiredPendingJson(map, now);
            while (map.length() >= MAX_PENDING_CONFIRM_SIZE) {
                Iterator<String> it = map.keys();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            // 持久化副本不保存 sourceText / photoPath，仅保留结构化确认字段
            String savedSourceText = item.sourceText;
            String savedPhotoPath = item.photoPath;
            String json;
            try {
                item.sourceText = "";
                item.photoPath = "";
                json = GSON.toJson(item);
            } finally {
                item.sourceText = savedSourceText;
                item.photoPath = savedPhotoPath;
            }
            JSONObject wrapper = new JSONObject();
            wrapper.put("savedAt", now);
            wrapper.put("item", json);
            map.put(billId, wrapper);
            prefs.edit().putString(KEY_PENDING_CONFIRM_MAP, map.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static synchronized AutoTrackConfirmItem peekPendingConfirmItem(Context context, String billId) {
        if (context == null || billId == null || billId.isEmpty()) return null;
        long now = System.currentTimeMillis();
        PendingConfirmEntry mem = PENDING_MEMORY.get(billId);
        if (mem != null) {
            if (now - mem.savedAt <= PENDING_CONFIRM_TTL_MS && mem.item != null) {
                return mem.item;
            }
            PENDING_MEMORY.remove(billId);
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONObject map = new JSONObject(prefs.getString(KEY_PENDING_CONFIRM_MAP, "{}"));
            JSONObject wrapper = map.optJSONObject(billId);
            if (wrapper == null) return null;
            long savedAt = wrapper.optLong("savedAt", 0L);
            if (savedAt <= 0L || now - savedAt > PENDING_CONFIRM_TTL_MS) {
                map.remove(billId);
                prefs.edit().putString(KEY_PENDING_CONFIRM_MAP, map.toString()).apply();
                return null;
            }
            String json = wrapper.optString("item", "");
            if (json.isEmpty()) return null;
            return GSON.fromJson(json, AutoTrackConfirmItem.class);
        } catch (Exception e) {
            return null;
        }
    }

    public static synchronized AutoTrackConfirmItem popPendingConfirmItem(Context context, String billId) {
        if (context == null || billId == null || billId.isEmpty()) return null;
        AutoTrackConfirmItem found = peekPendingConfirmItem(context, billId);
        PENDING_MEMORY.remove(billId);
        RECENT_POPPED_BILL_IDS.put(billId, System.currentTimeMillis());
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        try {
            JSONObject map = new JSONObject(prefs.getString(KEY_PENDING_CONFIRM_MAP, "{}"));
            if (map.remove(billId) != null) {
                prefs.edit().putString(KEY_PENDING_CONFIRM_MAP, map.toString()).apply();
            }
        } catch (Exception ignored) {}
        return found;
    }

    public static synchronized boolean wasRecentlyPopped(String billId) {
        if (billId == null || billId.isEmpty()) return false;
        Long poppedAt = RECENT_POPPED_BILL_IDS.get(billId);
        return poppedAt != null && (System.currentTimeMillis() - poppedAt) <= PENDING_CONFIRM_TTL_MS;
    }

    private static void pruneExpiredPendingJson(JSONObject map, long now) {
        Iterator<String> it = map.keys();
        while (it.hasNext()) {
            String key = it.next();
            JSONObject wrapper = map.optJSONObject(key);
            long savedAt = wrapper != null ? wrapper.optLong("savedAt", 0L) : 0L;
            if (savedAt <= 0L || now - savedAt > PENDING_CONFIRM_TTL_MS) {
                it.remove();
            }
        }
    }
}
