package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 轻量级识别修正统计。
 *
 * <p>仅在本地 SharedPreferences 记录用户手动修正分类/字段的频次，
 * 用于后续排查高频误识别商户与规则调优，不上传云端。</p>
 */
public final class CorrectionStatsStore {

    private static final String PREFS_NAME = "autotrack_correction_stats";
    private static final String KEY_COUNTS_JSON = "counts_json";
    private static final int MAX_ENTRIES = 200;
    private static final int MAX_MERCHANT_LEN = 32;
    private static final Set<String> ALLOWED_FIELDS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("category", "asset", "amount", "type", "merchant", "remark")));

    private static final Object LOCK = new Object();
    private static final WeakHashMap<SharedPreferences, LinkedHashMap<String, Integer>> CACHE = new WeakHashMap<>();

    private CorrectionStatsStore() {
    }

    /**
     * 记录一次用户对识别结果的手动修正。
     *
     * @param context  上下文
     * @param field    被修正的字段名（白名单："category" / "asset" / "amount" / "type" / "merchant" / "remark"）
     * @param merchant 商户/摘要关键词（可为空）
     */
    public static void recordCorrection(Context context, String field, String merchant) {
        String key = buildKey(field, merchant);
        if (context == null || key == null) return;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            synchronized (LOCK) {
                LinkedHashMap<String, Integer> map = loadLocked(sp);
                if (map == null) return; // 磁盘读取损坏时不覆写原数据
                Integer prev = map.get(key);
                map.put(key, (prev == null ? 0 : prev) + 1);
                while (map.size() > MAX_ENTRIES) {
                    Iterator<String> it = map.keySet().iterator();
                    if (!it.hasNext()) break;
                    it.next();
                    it.remove();
                }
                JSONObject obj = new JSONObject();
                for (Map.Entry<String, Integer> e : map.entrySet()) {
                    obj.put(e.getKey(), e.getValue());
                }
                sp.edit().putString(KEY_COUNTS_JSON, obj.toString()).apply();
            }
        } catch (Exception ignored) {
        }
    }

    /**
     * 获取某个字段+商户的累计修正次数。
     */
    public static int getCorrectionCount(Context context, String field, String merchant) {
        String key = buildKey(field, merchant);
        if (context == null || key == null) return 0;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            synchronized (LOCK) {
                LinkedHashMap<String, Integer> map = loadLocked(sp);
                if (map == null) return 0;
                Integer count = map.get(key);
                return count == null ? 0 : count;
            }
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static String buildKey(String field, String merchant) {
        if (field == null) return null;
        String cleanField = field.trim();
        if (!ALLOWED_FIELDS.contains(cleanField)) return null;
        String cleanMerchant = merchant == null ? "" : merchant.trim();
        if (cleanMerchant.length() > MAX_MERCHANT_LEN) {
            cleanMerchant = cleanMerchant.substring(0, MAX_MERCHANT_LEN);
        }
        return cleanField + "|" + cleanMerchant;
    }

    private static LinkedHashMap<String, Integer> loadLocked(SharedPreferences sp) {
        LinkedHashMap<String, Integer> cached = CACHE.get(sp);
        if (cached != null) return cached;
        LinkedHashMap<String, Integer> map = new LinkedHashMap<>(64, 0.75f, true);
        try {
            String raw = sp.getString(KEY_COUNTS_JSON, "{}");
            JSONObject obj = new JSONObject(raw == null || raw.isEmpty() ? "{}" : raw);
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                int v = obj.optInt(k, 0);
                if (v > 0) map.put(k, v);
            }
        } catch (Exception ignored) {
            return null;
        }
        CACHE.put(sp, map);
        return map;
    }
}
