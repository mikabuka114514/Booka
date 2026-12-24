package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.WeakHashMap;

/**
 * 用户自定义 AutoTag 规则存储与匹配。
 *
 * <p>数据模型依据：附件4 base4_report.md B4-0f，{@code com.wangc.bill.database.entity.AutoTag}
 * 字段为 {@code addressKey}（地址关键词）、{@code remarkKey}（备注关键词）、
 * {@code minNum}/{@code maxNum}（金额区间）、{@code deviceName}，
 * 以及 {@code parentCategoryList}/{@code childCategoryList}/{@code assetList}/
 * {@code accountBookList}/{@code reimbursementList} 映射目标。</p>
 *
 * <p><b>说明</b>：报告未给出 AutoTag 的内置默认值（原 App 中由用户在界面自行配置），
 * 因此本类不预置任何规则，只提供「用户配置 → 匹配」的机制。
 * 规则格式为 JSON 数组，存放在 SharedPreferences，便于后续接入设置界面。</p>
 */
public final class AutoTagStore {

    private static final String PREF_NAME = "auto_track_tag_prefs";
    private static final String KEY_RULES = "auto_tag_rules";
    /** 单字符或纯空白关键词易造成全局误匹配，限制最小长度。 */
    public static final int MIN_KEYWORD_LENGTH = 2;

    private static final Object CACHE_LOCK = new Object();
    private static final WeakHashMap<SharedPreferences, RuleCacheEntry> CACHE = new WeakHashMap<>();

    private static final class RuleCacheEntry {
        final String rawJson;
        final List<Rule> rules;

        RuleCacheEntry(String rawJson, List<Rule> rules) {
            this.rawJson = rawJson;
            this.rules = rules;
        }
    }

    private AutoTagStore() {
    }

    /**
     * 单条 AutoTag 规则。
     */
    public static final class Rule {
        /** 备注/文本关键词，命中即算匹配（对应 AutoTag.remarkKey）。 */
        public String remarkKey = "";
        /** 金额下限（含），对应 AutoTag.minNum。 */
        public double minNum = 0d;
        /** 金额上限（含），对应 AutoTag.maxNum。 */
        public double maxNum = Double.MAX_VALUE;
        /** 命中后映射到的分类（对应 parentCategoryList 的单项）。 */
        public String category = "";

        /** 判断文本与金额是否命中该规则。 */
        public boolean matches(String text, double amount) {
            if (remarkKey == null) return false;
            String key = remarkKey.trim();
            if (key.length() < MIN_KEYWORD_LENGTH) return false;
            if (text == null || !text.contains(key)) return false;
            if (!Double.isFinite(amount) || !Double.isFinite(minNum) || !Double.isFinite(maxNum)) return false;
            if (minNum > maxNum) return false;
            return amount >= minNum && amount <= maxNum;
        }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("remarkKey", remarkKey);
            o.put("minNum", minNum);
            o.put("maxNum", maxNum);
            o.put("category", category);
            return o;
        }

        static Rule fromJson(JSONObject o) {
            if (o == null) return null;
            Rule r = new Rule();
            r.remarkKey = o.optString("remarkKey", "");
            r.minNum = o.optDouble("minNum", 0d);
            r.maxNum = o.optDouble("maxNum", Double.MAX_VALUE);
            r.category = o.optString("category", "");
            if (!Double.isFinite(r.minNum) || !Double.isFinite(r.maxNum) || r.minNum > r.maxNum) {
                return null;
            }
            return r;
        }
    }

    /** 读取全部用户规则（带内存缓存与单条容错）。 */
    public static List<Rule> getRules(Context ctx) {
        if (ctx == null) return new ArrayList<>();
        SharedPreferences p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String json = p.getString(KEY_RULES, "[]");
        if (json == null) json = "[]";
        synchronized (CACHE_LOCK) {
            RuleCacheEntry cached = CACHE.get(p);
            if (cached != null && json.equals(cached.rawJson)) {
                return new ArrayList<>(cached.rules);
            }
            List<Rule> out = new ArrayList<>();
            try {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    Rule r = Rule.fromJson(arr.optJSONObject(i));
                    if (r != null) out.add(r);
                }
            } catch (Exception ignored) {
                // 解析失败按空规则处理，不影响主流程
            }
            List<Rule> frozen = Collections.unmodifiableList(out);
            CACHE.put(p, new RuleCacheEntry(json, frozen));
            return new ArrayList<>(frozen);
        }
    }

    /** 保存全部用户规则。 */
    public static void saveRules(Context ctx, List<Rule> rules) {
        if (ctx == null) return;
        JSONArray arr = new JSONArray();
        List<Rule> valid = new ArrayList<>();
        if (rules != null) {
            for (Rule r : rules) {
                if (r == null || !Double.isFinite(r.minNum) || !Double.isFinite(r.maxNum) || r.minNum > r.maxNum) {
                    continue;
                }
                try {
                    arr.put(r.toJson());
                    valid.add(r);
                } catch (Exception ignored) {
                    // 跳过无法序列化的单条规则
                }
            }
        }
        String raw = arr.toString();
        SharedPreferences p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        synchronized (CACHE_LOCK) {
            CACHE.put(p, new RuleCacheEntry(raw, Collections.unmodifiableList(valid)));
            p.edit().putString(KEY_RULES, raw).apply();
        }
    }

    /**
     * 按文本关键词与金额区间匹配用户规则，返回命中的分类。
     *
     * <p>多条命中时取金额区间更窄的一条（更精确的规则优先）；
     * 区间相同时取先配置的一条。</p>
     *
     * @return 命中的分类，未命中返回 null
     */
    public static String matchCategory(Context ctx, String text, double amount) {
        if (ctx == null || text == null || text.isEmpty()) return null;
        List<Rule> rules = getRules(ctx);
        Rule best = null;
        double bestSpan = Double.MAX_VALUE;
        for (Rule r : rules) {
            if (!r.matches(text, amount)) continue;
            double span = r.maxNum - r.minNum;
            if (best == null || span < bestSpan) {
                best = r;
                bestSpan = span;
            }
        }
        return best != null ? best.category : null;
    }

    /**
     * 匹配命中的规则是否指定了账户（用于 resolveAsset 的扩展）。
     *
     * <p>当前 AutoTag 只用于分类映射，账户仍走 AutoAssetManager；
     * 若后续需要在 AutoTag 中指定账户，在此处扩展。</p>
     *
     * <p>TODO(待验证)：附件4 的 AutoTag 还包含 assetList / accountBookList /
     * reimbursementList，其优先级与内置渠道解析器的关系未确认
     * （见改动清单 V4，验证办法：真机开日志观察 {@code start find node:} /
     * {@code start check pay:} 输出顺序）。</p>
     */
    public static String matchAssetName(Context ctx, String text, double amount) {
        return null;
    }
}
