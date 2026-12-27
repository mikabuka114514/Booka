package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.vector.TextNormalizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 商户/摘要级分类记忆：把用户确认保存过的「清洗后摘要 -> 分类」映射持久化，
 * 下次自动记账遇到同一摘要时直接给出上次确认过的分类。
 *
 * <p>不依赖向量模型包；优先级低于用户显式关键词规则，高于向量预测与内置兜底。
 * 只记录具体分类（跳过「其他」「购物」等泛化兜底），只使用能区分商户的摘要，
 * 避免把「美团消费」「抖音购物」这类平台占位符学成一个固定分类。</p>
 */
public final class MerchantCategoryMemory {

    private static final String PREF_NAME = "autotrack_merchant_memory";
    private static final String KEY_ENTRIES = "entries";
    /** 各父分类（按收支类型区分）最近一次确认过的二级分类，用于记忆里的二级分类失效时回退。 */
    private static final String KEY_RECENT_SUBS = "recent_subs";
    private static final int MAX_ENTRIES = 300;
    private static final Pattern WHITESPACE_RUN = Pattern.compile("\\s+");

    /** 旧分支里固定使用的平台占位摘要，不能按摘要学分类，否则会把平台内所有消费都带偏。 */
    private static final Set<String> PLACEHOLDER_CORES = new HashSet<>();
    static {
        PLACEHOLDER_CORES.add("美团消费");
        PLACEHOLDER_CORES.add("美团");
        PLACEHOLDER_CORES.add("抖音购物");
        PLACEHOLDER_CORES.add("抖音");
        PLACEHOLDER_CORES.add("拼多多购物");
        PLACEHOLDER_CORES.add("拼多多");
        PLACEHOLDER_CORES.add("京东购物");
        PLACEHOLDER_CORES.add("京东");
        PLACEHOLDER_CORES.add("抖省省消费");
        PLACEHOLDER_CORES.add("微信红包");
        PLACEHOLDER_CORES.add("支付宝");
        PLACEHOLDER_CORES.add("微信");
        PLACEHOLDER_CORES.add("网上购物");
        for (String p : new String[]{"微信支付", "微信账单", "支付宝账单", "支付宝转账", "微信扫码付款",
                "微信商家转账", "云闪付交易", "云闪付消费", "云闪付", "美团外卖", "饿了么",
                "淘宝", "天猫", "盒马", "千问代下单", "转账", "红包"}) {
            PLACEHOLDER_CORES.add(p);
        }
    }

    public static final class Entry {
        public final String category;
        public final String subCategory;
        public final long updatedAt;
        public final int hitCount;

        Entry(String category, String subCategory, long updatedAt) {
            this(category, subCategory, updatedAt, 1);
        }

        Entry(String category, String subCategory, long updatedAt, int hitCount) {
            this.category = category == null ? "" : category;
            this.subCategory = subCategory == null ? "" : subCategory;
            this.updatedAt = updatedAt;
            this.hitCount = Math.max(1, hitCount);
        }
    }

    private static final Object LOCK = new Object();
    private static Map<String, Entry> cache;
    private static Map<String, String> recentSubCache;
    /** 磁盘读取/解析失败时置位，防止后续 remember/remove 用空内存态覆写原有历史数据。 */
    private static boolean loadCorrupted;

    private MerchantCategoryMemory() {
    }

    /**
     * 纯逻辑：把摘要归一化成记忆键；无意义摘要返回空串。
     * 复用向量链路的清洗（剥时间前缀/金额/模板词），保证历史带时间前缀的摘要
     * 与确认窗摘要「闲鱼惊喜红包」能命中同一个键。
     */
    public static String memoryKey(int type, String note) {
        return memoryKeyFromCore(type, coreOf(note));
    }

    private static String memoryKeyFromCore(int type, String core) {
        if (core.isEmpty() || !isMemorizableCore(core)) return "";
        // 统一剥离聚合收单壳子（如「美团-瑞幸咖啡」→「瑞幸咖啡」），让同一商户跨壳子共享记忆。
        String canonical = com.example.budgetapp.recognition.LocalAutoTrackRulePack.canonicalMerchant(core);
        if (!canonical.isEmpty() && isMemorizableCore(canonical)) core = canonical;
        return type + "|" + core.toLowerCase(Locale.ROOT);
    }

    /** 旧版本未剥离壳子的记忆键，用于兼容读取历史记录。 */
    private static String legacyMemoryKeyFromCore(int type, String core) {
        if (core.isEmpty() || !isMemorizableCore(core)) return "";
        return type + "|" + core.toLowerCase(Locale.ROOT);
    }

    /** 纯逻辑：清洗摘要核心文本；后台直存追加的「(后台)」不算商户信息，直接去掉。 */
    static String coreOf(String note) {
        if (note == null) return "";
        String core = TextNormalizer.clean(note);
        if (core == null) return "";
        core = WHITESPACE_RUN.matcher(core).replaceAll(" ").trim();
        if (core.endsWith(" 后台")) {
            core = core.substring(0, core.length() - 3).trim();
        } else if ("后台".equals(core)) {
            return "";
        }
        return core;
    }

    /** 纯逻辑：摘要是否足够具体、可用于记忆分类。 */
    public static boolean isMemorizableCore(String core) {
        if (core == null) return false;
        String c = core.trim();
        if (c.length() < 2) return false;
        if (PLACEHOLDER_CORES.contains(c)) return false;
        for (int i = 0; i < c.length(); i++) {
            char ch = c.charAt(i);
            if ((ch >= 0x4E00 && ch <= 0x9FFF) || Character.isLetter(ch)) return true;
        }
        return false;
    }

    /**
     * 从摘要中提取品牌词（去掉括号、连字符后的门店信息与常见门店后缀）。
     * 仅当提取结果与原始摘要核心不同、且长度 ≥ 2 时返回，否则返回空串（说明无法拆出更宽的“品牌”）。
     * 用于确认窗「三选一增量学习」中的「该品牌所有商户」选项。
     */
    public static String brandOf(String note) {
        String core = coreOf(note);
        if (core.isEmpty()) return "";
        String brand = core;
        int cut = brand.length();
        for (String d : new String[]{"(", "（", "[", "【", " - ", "-", "—", "–", "·", " "}) {
            int idx = brand.indexOf(d);
            if (idx > 0 && idx < cut) cut = idx;
        }
        brand = brand.substring(0, cut).trim();
        for (String suffix : new String[]{"旗舰店", "专卖店", "专营店", "分店", "门店", "店铺", "店"}) {
            if (brand.length() > suffix.length() + 1 && brand.endsWith(suffix)) {
                brand = brand.substring(0, brand.length() - suffix.length()).trim();
                break;
            }
        }
        if (brand.length() < 2 || brand.equals(core)) return "";
        return brand;
    }

    /** 查询某摘要上次确认过的分类；未命中返回 null。主线程可安全调用（纯内存 + 首次读 prefs）。 */
    public static Entry lookup(Context context, int type, String note) {
        if (context == null || (type != 0 && type != 1)) return null;
        String core = coreOf(note);
        String key = memoryKeyFromCore(type, core);
        if (key.isEmpty()) return null;
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(context);
            Entry e = map.get(key);
            String hitKey = key;
            if (e == null) {
                String legacy = legacyMemoryKeyFromCore(type, core);
                if (!legacy.isEmpty() && !legacy.equals(key)) {
                    e = map.get(legacy);
                    if (e != null) hitKey = legacy;
                }
            }
            if (e != null) {
                // 旧版本可能把「其他」「购物」这类泛化兜底学过：读取时过滤并顺手清理，避免继续误导分类。
                if (!isUsableCategory(e.category)) {
                    map.remove(hitKey);
                    if (!key.equals(hitKey)) map.remove(key);
                    persistLocked(context.getApplicationContext(), map);
                    return null;
                }
                map.put(hitKey, new Entry(e.category, e.subCategory, e.updatedAt, e.hitCount + 1));
            }
            return e;
        }
    }

    /** 保存最终确认的「摘要 -> 分类」；泛化分类、占位摘要不记录。可在后台线程调用。 */
    public static void remember(Context context, int type, String note, String category, String subCategory) {
        if (context == null || (type != 0 && type != 1)) return;
        String cat = category == null ? "" : category.trim();
        if (cat.isEmpty() || "自定义".equals(cat)) return;
        if (DefaultCategoryRules.isGenericCategoryName(cat)) return;
        String key = memoryKey(type, note);
        if (key.isEmpty()) return;
        String sub = subCategory == null ? "" : subCategory.trim();
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(app);
            Entry prev = map.get(key);
            int nextHits = prev != null ? prev.hitCount + 1 : 1;
            map.put(key, new Entry(cat, sub, System.currentTimeMillis(), nextHits));
            if (!sub.isEmpty()) {
                if (recentSubCache == null) recentSubCache = new HashMap<>();
                recentSubCache.put(recentSubKey(type, cat), sub);
            }
            trimLocked(map);
            persistLocked(app, map);
        }
    }

    /** 纯逻辑：记忆里的分类是否具体可用（过滤旧版本遗留的「其他」「购物」「自定义」等泛化值）。 */
    public static boolean isUsableCategory(String category) {
        return !DefaultCategoryRules.isGenericCategoryName(category);
    }

    /** 查询某父分类最近一次确认过的二级分类；未记录返回空串。 */
    public static String recentSubCategory(Context context, int type, String category) {
        if (context == null || (type != 0 && type != 1)) return "";
        String cat = category == null ? "" : category.trim();
        if (cat.isEmpty()) return "";
        synchronized (LOCK) {
            loadLocked(context.getApplicationContext());
            String sub = recentSubCache == null ? null : recentSubCache.get(recentSubKey(type, cat));
            return sub == null ? "" : sub;
        }
    }

    private static String recentSubKey(int type, String category) {
        return type + "|" + (category == null ? "" : category.trim());
    }

    /** 移除某摘要的记忆（如对应分类已被用户删除）。 */
    public static void remove(Context context, int type, String note) {
        if (context == null || (type != 0 && type != 1)) return;
        String core = coreOf(note);
        String key = memoryKeyFromCore(type, core);
        if (key.isEmpty()) return;
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            Map<String, Entry> map = loadLocked(app);
            boolean changed = map.remove(key) != null;
            String legacy = legacyMemoryKeyFromCore(type, core);
            if (!legacy.isEmpty() && !legacy.equals(key)) {
                changed |= map.remove(legacy) != null;
            }
            if (changed) {
                persistLocked(app, map);
            }
        }
    }

    /** 清空全部记忆（测试或数据清理用）。 */
    public static void clear(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext();
        synchronized (LOCK) {
            cache = new HashMap<>();
            recentSubCache = new HashMap<>();
            loadCorrupted = false;
            try {
                app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                        .edit().remove(KEY_ENTRIES).remove(KEY_RECENT_SUBS).apply();
            } catch (Exception ignored) {
            }
        }
    }

    private static Map<String, Entry> loadLocked(Context context) {
        if (cache != null) return cache;
        Map<String, Entry> map = new HashMap<>();
        Map<String, String> subs = new HashMap<>();
        try {
            Context app = context.getApplicationContext();
            SharedPreferences sp = app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(sp.getString(KEY_ENTRIES, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String k = o.optString("k", "");
                String c = o.optString("c", "");
                if (k.isEmpty() || c.isEmpty()) continue;
                map.put(k, new Entry(c, o.optString("s", ""), o.optLong("t", 0L), o.optInt("h", 1)));
            }
            JSONObject subObj = new JSONObject(sp.getString(KEY_RECENT_SUBS, "{}"));
            java.util.Iterator<String> it = subObj.keys();
            while (it.hasNext()) {
                String k = it.next();
                String v = subObj.optString(k, "");
                if (!k.isEmpty() && !v.isEmpty()) subs.put(k, v);
            }
            trimLocked(map);
            loadCorrupted = false;
        } catch (Exception ignored) {
            // 解析失败按空记忆处理，并禁止后续增量写回覆写磁盘历史数据
            loadCorrupted = true;
        }
        cache = map;
        recentSubCache = subs;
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
                o.put("c", v.category);
                o.put("s", v.subCategory);
                o.put("t", v.updatedAt);
                o.put("h", v.hitCount);
                arr.put(o);
            }
            JSONObject subObj = new JSONObject();
            if (recentSubCache != null) {
                for (Map.Entry<String, String> e : recentSubCache.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                        subObj.put(e.getKey(), e.getValue());
                    }
                }
            }
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_ENTRIES, arr.toString())
                    .putString(KEY_RECENT_SUBS, subObj.toString()).apply();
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