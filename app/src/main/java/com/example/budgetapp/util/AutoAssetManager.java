package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.recognition.AssetAccountRules;
import com.example.budgetapp.recognition.RecognitionRulePack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class AutoAssetManager {

    private static final String PREF_NAME = "auto_asset_prefs";
    private static final String KEY_RULES = "key_auto_asset_rules";

    // 规则实体类
    public static class AssetRule {
        public String packageName;
        public String keyword;
        public int assetId;

        public AssetRule(String packageName, String keyword, int assetId) {
            this.packageName = packageName;
            this.keyword = keyword;
            this.assetId = assetId;
        }

        // 序列化存储: pkg|keyword|id
        public String toString() {
            return packageName + "|" + keyword + "|" + assetId;
        }

        public static AssetRule fromString(String str) {
            String[] parts = str.split("\\|");
            if (parts.length == 3) {
                try {
                    return new AssetRule(parts[0], parts[1], Integer.parseInt(parts[2]));
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            return null;
        }
    }

    public static boolean isEnabled(Context context) {
        // 与「自动记账 → 智能补全 → 自动关联账户」共用同一个开关（app_prefs/key_auto_track_link_account，默认开启），
        // 避免两处开关不一致导致「自动关联账户」打开后仍匹配不到账户。
        return new AssistantConfig(context).isAutoLinkAccountEnabled();
    }

    public static void setEnabled(Context context, boolean enabled) {
        new AssistantConfig(context).setAutoLinkAccountEnabled(enabled);
    }

    /** 账户合并/撤销时把用户规则中指向旧账户的 assetId 重映射到新账户（单次 apply 持久化）。 */
    public static synchronized void remapAssetId(Context context, int fromAssetId, int toAssetId) {
        if (context == null || fromAssetId <= 0 || toAssetId <= 0 || fromAssetId == toAssetId) return;
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> raw = prefs.getStringSet(KEY_RULES, new HashSet<String>());
        if (raw == null || raw.isEmpty()) return;
        boolean changed = false;
        Set<String> next = new HashSet<>();
        for (String s : raw) {
            AssetRule rule = AssetRule.fromString(s);
            if (rule == null) {
                next.add(s);
                continue;
            }
            if (rule.assetId == fromAssetId) {
                rule.assetId = toAssetId;
                changed = true;
            }
            next.add(rule.toString());
        }
        if (changed) {
            prefs.edit().putStringSet(KEY_RULES, next).apply();
        }
    }

    // 用户规则缓存：按原始 StringSet 内容同步判等失效。内部匹配只读遍历不可变缓存列表；
    // 公开 getRules 返回新列表副本，防止设置页/备份恢复等外部调用方增删返回值时污染内部缓存。
    private static volatile Set<String> cachedRulesRawSet = null;
    private static volatile List<AssetRule> cachedRulesInternal = Collections.emptyList();

    private static List<AssetRule> getRulesCached(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> raw = prefs.getStringSet(KEY_RULES, new HashSet<String>());
        Set<String> snapshotSet = raw == null ? new HashSet<String>() : new HashSet<>(raw);
        Set<String> lastSet = cachedRulesRawSet;
        if (lastSet != null && lastSet.equals(snapshotSet)) {
            return cachedRulesInternal;
        }
        synchronized (AutoAssetManager.class) {
            lastSet = cachedRulesRawSet;
            if (lastSet != null && lastSet.equals(snapshotSet)) {
                return cachedRulesInternal;
            }
            List<AssetRule> parsed = new ArrayList<>();
            for (String s : snapshotSet) {
                AssetRule rule = AssetRule.fromString(s);
                if (rule != null) parsed.add(rule);
            }
            List<AssetRule> immutable = Collections.unmodifiableList(parsed);
            cachedRulesRawSet = Collections.unmodifiableSet(snapshotSet);
            cachedRulesInternal = immutable;
            return immutable;
        }
    }

    public static List<AssetRule> getRules(Context context) {
        return new ArrayList<>(getRulesCached(context));
    }

    public static void addRule(Context context, AssetRule rule) {
        if (rule == null) return;
        addRulesBatch(context, java.util.Collections.singletonList(rule));
    }

    /**
     * 批量新增资产规则：一次合并写入 SharedPreferences（仅 1 次 apply），避免导入/恢复时 O(N²) Set 拷贝与 N 次写盘。
     * 忽略 null 规则与空字符串；合并后集合无变化时不写盘。
     */
    public static synchronized void addRulesBatch(Context context, java.util.Collection<AssetRule> rules) {
        if (context == null || rules == null || rules.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> existing = prefs.getStringSet(KEY_RULES, null);
        Set<String> merged = existing == null ? new HashSet<String>() : new HashSet<>(existing);
        boolean changed = false;
        for (AssetRule rule : rules) {
            if (rule == null || rule.keyword == null || rule.keyword.trim().isEmpty()) continue;
            String encoded = rule.toString();
            if (encoded != null && !encoded.isEmpty()) {
                if (merged.add(encoded)) changed = true;
            }
        }
        if (changed || (existing == null && !merged.isEmpty())) {
            prefs.edit().putStringSet(KEY_RULES, merged).apply();
        }
    }

    public static synchronized void removeRule(Context context, AssetRule rule) {
        if (context == null || rule == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        Set<String> set = new HashSet<>(prefs.getStringSet(KEY_RULES, new HashSet<String>()));
        set.remove(rule.toString());
        prefs.edit().putStringSet(KEY_RULES, set).apply();
    }

    /**
     * 核心逻辑：根据当前应用包名和屏幕文字，匹配资产ID
     * 匹配优先级：用户自定义精确规则 > AssetAccountRules 规范匹配（内存资产快照） > 默认资产(未命中返回-1)
     */
    public static int matchAsset(Context context, String packageName, String text) {
        if (!isEnabled(context)) return -1;
        if (text == null || packageName == null || text.trim().isEmpty()) return -1;

        int byUserRule = matchUserRulesOnly(context, packageName, text);
        if (byUserRule > 0) return byUserRule;
        return matchByAssetRulesSnapshot(context, packageName, text);
    }

    /**
     * 仅匹配用户自定义「包名 + 关键词」精确规则（走规则内存缓存，无 SP 重复解析）。
     * 不在本方法内检查总开关，供 DecisionEngine 先匹配明确 account 字段、再匹配页面 rawText（保留用户页面关键词规则覆盖范围）。
     */
    public static int matchUserRulesOnly(Context context, String packageName, String text) {
        if (context == null || text == null || packageName == null || text.trim().isEmpty()) return -1;
        List<AssetRule> rules = getRulesCached(context);
        for (AssetRule rule : rules) {
            if (rule != null && rule.packageName != null && rule.packageName.equals(packageName)
                    && rule.keyword != null && !rule.keyword.trim().isEmpty()
                    && text.contains(rule.keyword)) {
                return rule.assetId;
            }
        }
        return -1;
    }

    /** 预热资产快照：应用启动空闲时调用一次，避免冷启动首笔自动记账因快照为空匹配不到账户。 */
    public static void warmUpAssetSnapshot(Context context) {
        if (context == null) return;
        refreshAssetSnapshotAsync(context.getApplicationContext());
    }

    /**
     * 仅走 AssetAccountRules 规范匹配的内存资产快照模糊层：不查 SQL、不等 CountDownLatch、不做双向 contains。
     * 快照未就绪或到期时后台单飞异步刷新；无快照时立即返回 -1 交由默认资产兜底。
     */
    public static int matchByAssetRulesSnapshot(Context context, String packageName, String paymentText) {
        if (context == null || paymentText == null || packageName == null || paymentText.trim().isEmpty()) return -1;
        AssetSnapshotData data = cachedSnapshotData;
        long nowElapsed = android.os.SystemClock.elapsedRealtime();
        if (data == null || nowElapsed - cachedAssetsLoadedElapsedMs >= ASSET_SNAPSHOT_TTL_MS) {
            refreshAssetSnapshotAsync(context.getApplicationContext());
        }
        if (data == null) return -1;
        return findSnapshotAssetId(paymentText, channelHintForPackage(packageName), data.names, data.ids);
    }

    /** 包名到 AssetAccountRules 渠道标识映射；非微信/支付宝包返回空串，避免银行页「余额」被强制映射为钱包。 */
    static String channelHintForPackage(String packageName) {
        if (packageName == null) return "";
        String lower = packageName.toLowerCase(Locale.ROOT);
        if (lower.contains("tencent.mm") || lower.contains("wechat")) return "wechat";
        if (lower.contains("alipaygphone") || lower.contains("alipay")) return "alipay";
        return "";
    }

    /** 纯函数：通过 AssetAccountRules 在名称列表中找下标并映射回资产 id（保证下标严格对齐）。 */
    static int findSnapshotAssetId(String paymentText, String channelHint, List<String> names, int[] ids) {
        if (names == null || ids == null || names.isEmpty()) return -1;
        int idx = AssetAccountRules.findExistingAssetIndex(paymentText, channelHint, names);
        if (idx < 0 || idx >= ids.length) return -1;
        return ids[idx];
    }

    private static final long ASSET_SNAPSHOT_TTL_MS = 60_000L;

    /** 不可变资产快照视图：names[i] 与 ids[i] 严格一一对应，volatile 引用整体原子替换，杜绝双字段更新窗口错位。 */
    private static final class AssetSnapshotData {
        final List<String> names;
        final int[] ids;

        AssetSnapshotData(List<String> names, int[] ids) {
            this.names = names;
            this.ids = ids;
        }
    }

    private static volatile AssetSnapshotData cachedSnapshotData = null;
    private static volatile long cachedAssetsLoadedElapsedMs = 0L;
    private static final AtomicBoolean assetSnapshotLoading = new AtomicBoolean(false);

    private static void refreshAssetSnapshotAsync(final Context appContext) {
        if (appContext == null) return;
        if (!assetSnapshotLoading.compareAndSet(false, true)) return;
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(appContext);
                List<AssetAccount> allAssets = new ArrayList<>();
                List<AssetAccount> type0 = db.assetAccountDao().getAssetsByTypeSync(0);
                if (type0 != null) allAssets.addAll(type0);
                List<AssetAccount> type1 = db.assetAccountDao().getAssetsByTypeSync(1);
                if (type1 != null) allAssets.addAll(type1);

                List<String> names = new ArrayList<>();
                List<Integer> idList = new ArrayList<>();
                for (AssetAccount asset : allAssets) {
                    // 忽略“不关联资产”(id=0)和名字太短(少于2个字)的资产，防止发生诸如 "宝" 匹配上 "支付宝" 的低级误命中
                    if (asset == null || asset.id == 0 || asset.name == null || asset.name.length() < 2) {
                        continue;
                    }
                    names.add(asset.name);
                    idList.add(asset.id);
                }
                int[] ids = new int[idList.size()];
                for (int i = 0; i < idList.size(); i++) {
                    ids[i] = idList.get(i);
                }
                // 发布整体不可变快照引用后再更新时间戳
                cachedSnapshotData = new AssetSnapshotData(Collections.unmodifiableList(names), ids);
                cachedAssetsLoadedElapsedMs = android.os.SystemClock.elapsedRealtime();
            } catch (Exception e) {
                // 刷新失败时若已有旧快照则沿用旧快照至下个周期重试，不抛向无障碍扫描线程
            } finally {
                assetSnapshotLoading.set(false);
            }
        });
    }
}
