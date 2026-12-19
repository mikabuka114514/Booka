package com.example.budgetapp.recognition;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 本地版本化识别热修包加载器（原创最小实现）。
 *
 * <p>从 {@code assets/recognition_hotfix_pack.json} 读取 OCR 纠偏、详情页转交词与全局排除词，
 * 通过 {@code schemaVersion} 和 {@code minEngineVersion} 做版本门控；读取失败时安全退回空集合。</p>
 */
public final class RecognitionHotfixPack {

    public static final int SUPPORTED_SCHEMA_VERSION = 1;
    public static final int ENGINE_VERSION = 1;
    private static final String ASSET_NAME = "recognition_hotfix_pack.json";

    private static volatile RecognitionHotfixPack instance;

    public final int schemaVersion;
    public final String packVersion;
    public final int minEngineVersion;
    public final Map<String, String> ocrConfusables;
    public final Set<String> detailDelegateKeywords;
    public final Set<String> excludeKeywords;

    private RecognitionHotfixPack(int schemaVersion, String packVersion, int minEngineVersion,
                                  Map<String, String> ocrConfusables,
                                  Set<String> detailDelegateKeywords,
                                  Set<String> excludeKeywords) {
        this.schemaVersion = schemaVersion;
        this.packVersion = packVersion;
        this.minEngineVersion = minEngineVersion;
        this.ocrConfusables = Collections.unmodifiableMap(ocrConfusables);
        this.detailDelegateKeywords = Collections.unmodifiableSet(detailDelegateKeywords);
        this.excludeKeywords = Collections.unmodifiableSet(excludeKeywords);
    }

    public static RecognitionHotfixPack empty() {
        return new RecognitionHotfixPack(0, "", 0,
                new LinkedHashMap<>(), new LinkedHashSet<>(), new LinkedHashSet<>());
    }

    public static RecognitionHotfixPack load(Context context) {
        RecognitionHotfixPack cached = instance;
        if (cached != null) return cached;
        synchronized (RecognitionHotfixPack.class) {
            if (instance != null) return instance;
            instance = loadInternal(context);
            return instance;
        }
    }

    private static RecognitionHotfixPack loadInternal(Context context) {
        if (context == null) return empty();
        try (InputStream is = context.getAssets().open(ASSET_NAME);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            JSONObject obj = new JSONObject(sb.toString());

            int schema = obj.optInt("schemaVersion", 0);
            int minEngine = obj.optInt("minEngineVersion", Integer.MAX_VALUE);
            String version = obj.optString("packVersion", "");
            if (schema != SUPPORTED_SCHEMA_VERSION || minEngine > ENGINE_VERSION) {
                return empty();
            }

            Map<String, String> confusables = new LinkedHashMap<>();
            JSONObject confObj = obj.optJSONObject("ocrConfusables");
            if (confObj != null) {
                Iterator<String> keys = confObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String v = confObj.optString(k, "");
                    if (!k.isEmpty() && !v.isEmpty()) confusables.put(k, v);
                }
            }

            Set<String> delegate = readStringSet(obj.optJSONArray("detailDelegateKeywords"));
            Set<String> exclude = readStringSet(obj.optJSONArray("excludeKeywords"));
            return new RecognitionHotfixPack(schema, version, minEngine, confusables, delegate, exclude);
        } catch (Throwable ignored) {
            return empty();
        }
    }

    private static Set<String> readStringSet(JSONArray arr) {
        Set<String> out = new LinkedHashSet<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            String v = arr.optString(i, "").trim();
            if (!v.isEmpty()) out.add(v);
        }
        return out;
    }
}
