package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Iterator;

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

    private CorrectionStatsStore() {
    }

    /**
     * 记录一次用户对识别结果的手动修正。
     *
     * @param context  上下文
     * @param field    被修正的字段名（如 "category" / "asset" / "amount"）
     * @param merchant 商户/摘要关键词（可为空）
     */
    public static void recordCorrection(Context context, String field, String merchant) {
        if (context == null || field == null || field.trim().isEmpty()) return;
        String cleanMerchant = merchant == null ? "" : merchant.trim();
        if (cleanMerchant.length() > 32) {
            cleanMerchant = cleanMerchant.substring(0, 32);
        }
        String key = field.trim() + "|" + cleanMerchant;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_COUNTS_JSON, "{}");
            JSONObject obj = new JSONObject(raw == null || raw.isEmpty() ? "{}" : raw);
            if (obj.length() >= MAX_ENTRIES && !obj.has(key)) {
                Iterator<String> it = obj.keys();
                if (it.hasNext()) {
                    obj.remove(it.next());
                }
            }
            obj.put(key, obj.optInt(key, 0) + 1);
            sp.edit().putString(KEY_COUNTS_JSON, obj.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    /**
     * 获取某个字段+商户的累计修正次数。
     */
    public static int getCorrectionCount(Context context, String field, String merchant) {
        if (context == null || field == null) return 0;
        String cleanMerchant = merchant == null ? "" : merchant.trim();
        if (cleanMerchant.length() > 32) {
            cleanMerchant = cleanMerchant.substring(0, 32);
        }
        String key = field.trim() + "|" + cleanMerchant;
        try {
            SharedPreferences sp = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY_COUNTS_JSON, "{}");
            JSONObject obj = new JSONObject(raw == null || raw.isEmpty() ? "{}" : raw);
            return obj.optInt(key, 0);
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
