package com.example.budgetapp.ai;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.recognition.CategoryTreeMapper;
import com.example.budgetapp.util.autotrack.DecisionEngine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class TransactionDraftMapper {

    public static TransactionDraft fromJson(Context context, JSONObject object) {
        TransactionDraft draft = new TransactionDraft();
        draft.aiGenerated = true;
        
        // 检查是否为转账
        draft.isTransfer = object.optBoolean("isTransfer", false);
        draft.externalId = object.optString("id", "");
        draft.orderId = sanitizeIdentifier(firstNonEmpty(
                object.optString("orderId", ""), object.optString("order_id", ""),
                object.optString("merchantOrderId", "")));
        draft.transactionId = sanitizeIdentifier(firstNonEmpty(
                object.optString("transactionId", ""), object.optString("transaction_id", ""),
                object.optString("paymentId", "")));
        
        draft.type = normalizeType(object.opt("type"));
        draft.amount = Math.max(0d, object.optDouble("amount", 0d));
        String rawNote = firstNonEmpty(
                object.optString("note", ""),
                object.optString("remark", ""),
                object.optString("description", "")
        );
        String rawMerchant = firstNonEmpty(
                object.optString("merchant", ""),
                object.optString("payee", ""),
                object.optString("counterparty", ""),
                object.optString("shop", ""),
                rawNote
        );
        String rawSummary = firstNonEmpty(
                object.optString("summary", ""),
                object.optString("item", ""),
                object.optString("goods", "")
        );
        // AI 偶尔会把「商品说明」里的客服QQ、订单号等噪声写成商户，统一过滤。
        draft.merchant = sanitize(rawMerchant);
        draft.summary = sanitize(rawSummary);
        draft.note = sanitize(firstNonEmpty(draft.merchant, rawNote, draft.summary));
        draft.confidence = readConfidence(object);
        draft.classificationReason = firstNonEmpty(object.optString("reason", ""),
                object.optString("classificationReason", ""));
        draft.suggestedCategory = sanitize(firstNonEmpty(
                object.optString("suggested_category", ""),
                object.optString("suggestedCategory", "")));
        draft.suggestedSubCategory = sanitize(firstNonEmpty(
                object.optString("suggested_sub_category", ""),
                object.optString("suggestedSubCategory", "")));
        draft.suggestedCategoryReason = sanitize(firstNonEmpty(
                object.optString("suggested_reason", ""),
                object.optString("suggestedCategoryReason", "")));
        draft.candidates = readCandidates(object.optJSONArray("candidates"));
        draft.documentStatus = normalizeStatus(firstNonEmpty(
                object.optString("status", ""), object.optString("documentStatus", "")));

        // === 修改时间解析逻辑开始 ===
        long parsedDate = System.currentTimeMillis(); // 仅在凭证没有可解析日期时作为入账时间，并标记 dateExplicit=false
        String timeStr = firstNonEmpty(object.optString("time", ""), object.optString("date", ""));
        long explicitDate = parseDateTime(timeStr);
        draft.dateExplicit = explicitDate > 0L;
        if (draft.dateExplicit) parsedDate = explicitDate;
        draft.date = parsedDate;
        // === 修改时间解析逻辑结束 ===

        draft.excludeFromBudget = object.optBoolean("excludeFromBudget", false);
        draft.excludeFromStats = object.optBoolean("excludeFromStats", false);
        draft.refundInflow = object.optBoolean("refundInflow", false) || object.optBoolean("isRefund", false);
        draft.specialTag = object.optString("specialTag", "");

        SharedPreferences prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE);
        boolean currencyEnabled = prefs.getBoolean("enable_currency", false);
        draft.currencySymbol = currencyEnabled
                ? prefs.getString("default_currency_symbol", "¥")
                : "¥";

        // 处理转账相关字段（AI 有时只给 type=2 漏给 isTransfer=true，统一归一避免落入普通收支导致 assetId=0）
        if (draft.isTransfer || draft.type == 2) {
            draft.isTransfer = true;
            draft.fromAsset = firstNonEmpty(
                    object.optString("fromAsset", ""),
                    object.optString("sourceAsset", ""),
                    object.optString("from", "")
            );
            draft.toAsset = firstNonEmpty(
                    object.optString("toAsset", ""),
                    object.optString("destinationAsset", ""),
                    object.optString("to", "")
            );
            draft.discount = Math.max(0d, object.optDouble("discount", 0d));
            
            // 解析转出和转入资产ID
            draft.fromAssetId = resolveAssetId(context, draft.fromAsset, "");
            draft.toAssetId = resolveAssetId(context, draft.toAsset, "");
            
            // 转账类型强制为2，分类为"资产互转"
            draft.type = 2;
            draft.category = "资产互转";
            draft.subCategory = "";
            
            // 如果note为空，自动生成
            if (draft.note.isEmpty() && !draft.fromAsset.isEmpty() && !draft.toAsset.isEmpty()) {
                draft.note = draft.fromAsset + " -> " + draft.toAsset;
            }
            
            // 转账不关联单一资产账户
            draft.assetId = 0;
        } else {
            // 普通记账逻辑
            String rawCategory = firstNonEmpty(
                    object.optString("category", ""),
                    object.optString("mainCategory", ""),
                    object.optString("primaryCategory", "")
            );
            String rawSubCategory = firstNonEmpty(
                    object.optString("subCategory", ""),
                    object.optString("subcategory", ""),
                    object.optString("secondaryCategory", "")
            );
            String rawAsset = firstNonEmpty(
                    object.optString("asset", ""),
                    object.optString("assetName", ""),
                    object.optString("account", ""),
                    object.optString("paymentAccount", ""),
                    object.optString("paymentMethod", ""),
                    object.optString("wallet", ""),
                    object.optString("sourceAsset", ""),
                    object.optString("destinationAsset", "")
            );

            normalizeCategories(context, draft, rawCategory, rawSubCategory);
            draft.assetId = resolveAssetId(context, rawAsset, draft.note);

            if (draft.note.isEmpty()) {
                draft.note = firstNonEmpty(rawSubCategory, rawCategory, rawAsset);
            }
            
            // 应用AI分类关键字规则
            String beforeRuleCategory = draft.category;
            com.example.budgetapp.util.AiCategoryRuleManager.applyRules(context, draft);
            if (draft.userRuleApplied) {
                draft.categoryFallback = false;
                if (!beforeRuleCategory.equals(draft.category)) draft.confidence = Math.max(draft.confidence, 0.93d);
            }
        }
        
        return draft;
    }

    /** 将 AI 返回的 JSON 直接投影为统一的 NormalizedTransaction。 */
    public static com.example.budgetapp.util.autotrack.NormalizedTransaction fromJsonNormalized(
            Context context,
            JSONObject object,
            String sourceKind,
            long capturedAtMillis) {
        TransactionDraft draft = fromJson(context, object);
        if (draft == null) return null;
        return com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                .fromTransactionDraft(draft, sourceKind, capturedAtMillis);
    }

    private static void normalizeCategories(Context context, TransactionDraft draft, String rawCategory, String rawSubCategory) {
        List<String> primaryCategories = getAiPrimaryCategories(context, draft.type);

        CategoryMatch preferredPrimary = matchPrimary(primaryCategories, rawCategory);

        // 1. 若 AI 已给出明确的一级分类，仅在该一级分类内部匹配 rawSubCategory，
        //    避免跨大类劫持或拿 rawCategory 本身去凑二级分类。
        if (preferredPrimary != null) {
            draft.category = preferredPrimary.value;
            draft.subCategory = matchSubCategory(context, preferredPrimary.value, rawSubCategory);
            draft.categoryFallback = false;
            return;
        }

        // 2. 仅当 rawCategory 不是有效一级分类时，才跨类查找二级分类。
        CategoryMatch matchedSubCategory = matchSubCategoryAcrossAll(context, primaryCategories, rawSubCategory, null);
        if (matchedSubCategory == null) {
            matchedSubCategory = matchSubCategoryAcrossAll(context, primaryCategories, rawCategory, null);
        }

        if (matchedSubCategory != null) {
            draft.category = matchedSubCategory.parent;
            draft.subCategory = matchedSubCategory.value;
            draft.categoryFallback = false;
            return;
        }

        // AI 可能返回标准细类：只通过项目已有的映射层落到当前启用分类树，不新增科目。
        try {
            java.util.Map<String, List<String>> tree = DefaultCategoryRules.buildActiveTree(context, draft.type);
            String[] mapped = CategoryTreeMapper.map(draft.type, rawCategory, rawSubCategory, tree);
            if (mapped != null && mapped.length >= 2 && mapped[0] != null && !mapped[0].trim().isEmpty()) {
                draft.category = mapped[0];
                draft.subCategory = mapped[1] == null ? "" : mapped[1];
                draft.categoryFallback = false;
                return;
            }
        } catch (Throwable ignored) {
        }

        // 无法匹配：保留当前启用的兜底桶供人工确认，同时强制压低置信度；自动链路不会将兜底当高置信。
        String[] fallback = null;
        try {
            fallback = DecisionEngine.chooseFallbackCategory(draft.type == 1 ? 1 : 0,
                    DefaultCategoryRules.buildActiveTree(context, draft.type == 1 ? 1 : 0));
        } catch (Throwable ignored) {
        }
        draft.category = fallback == null ? "" : fallback[0];
        draft.subCategory = fallback == null || fallback.length < 2 ? "" : fallback[1];
        draft.categoryFallback = true;
        draft.confidence = Math.min(draft.confidence, 0.49d);
    }

    private static int resolveAssetId(Context context, String rawAsset, String note) {
        List<AssetAccount> assets = AppDatabase.getDatabase(context).assetAccountDao().getAllAssetsSync();
        List<AssetAccount> selectableAssets = new ArrayList<>();
        if (assets != null) {
            for (AssetAccount asset : assets) {
                if (asset != null && (asset.type == 0 || asset.type == 1 || asset.type == 2)) {
                    selectableAssets.add(asset);
                }
            }
        }

        String combinedHint = firstNonEmpty(rawAsset, note);
        AssetAccount matchedAsset = matchAsset(selectableAssets, combinedHint);
        if (matchedAsset != null) {
            return matchedAsset.id;
        }

        int defaultAssetId = new AssistantConfig(context).getDefaultAssetId();
        if (defaultAssetId > 0) {
            for (AssetAccount asset : selectableAssets) {
                if (asset.id == defaultAssetId) {
                    return defaultAssetId;
                }
            }
        }
        return 0;
    }

    private static AssetAccount matchAsset(List<AssetAccount> assets, String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String normalizedRaw = normalize(raw);
        for (AssetAccount asset : assets) {
            if (asset.name != null && normalize(asset.name).equals(normalizedRaw)) {
                return asset;
            }
        }
        for (AssetAccount asset : assets) {
            if (asset.name == null) {
                continue;
            }
            String normalizedName = normalize(asset.name);
            if (normalizedRaw.contains(normalizedName) || normalizedName.contains(normalizedRaw)) {
                return asset;
            }
        }
        return null;
    }

    private static List<String> getAiPrimaryCategories(Context context, int type) {
        List<String> source = type == 1
                ? CategoryManager.getIncomeCategories(context)
                : CategoryManager.getExpenseCategories(context);
        List<String> categories = new ArrayList<>();
        if (source != null) {
            for (String category : source) {
                if (category != null && !category.trim().isEmpty()) {
                    categories.add(category.trim());
                }
            }
        }
        categories.remove("自定义");
        return categories;
    }

    private static CategoryMatch matchPrimary(List<String> categories, String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String normalizedRaw = normalize(raw);
        for (String category : categories) {
            if (normalize(category).equals(normalizedRaw)) {
                return new CategoryMatch(category, category);
            }
        }
        for (String category : categories) {
            String normalizedCategory = normalize(category);
            if (normalizedCategory.contains(normalizedRaw) || normalizedRaw.contains(normalizedCategory)) {
                return new CategoryMatch(category, category);
            }
        }
        return null;
    }

    private static CategoryMatch matchSubCategoryAcrossAll(Context context, List<String> primaryCategories, String raw, String preferredPrimary) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        if (preferredPrimary != null) {
            String matchedSub = matchSubCategory(context, preferredPrimary, raw);
            if (!matchedSub.isEmpty()) {
                return new CategoryMatch(preferredPrimary, matchedSub);
            }
        }
        for (String category : primaryCategories) {
            if ("其他".equals(category)) {
                continue;
            }
            String matchedSub = matchSubCategory(context, category, raw);
            if (!matchedSub.isEmpty()) {
                return new CategoryMatch(category, matchedSub);
            }
        }
        return null;
    }

    private static String matchSubCategory(Context context, String primaryCategory, String raw) {
        List<String> subCategories = CategoryManager.getSubCategories(context, primaryCategory);
        if (subCategories == null || raw == null || raw.trim().isEmpty()) {
            return "";
        }
        String normalizedRaw = normalize(raw);
        for (String subCategory : subCategories) {
            if (subCategory != null && normalize(subCategory).equals(normalizedRaw)) {
                return subCategory;
            }
        }
        for (String subCategory : subCategories) {
            if (subCategory == null) {
                continue;
            }
            String normalized = normalize(subCategory);
            if (normalized.contains(normalizedRaw) || normalizedRaw.contains(normalized)) {
                return subCategory;
            }
        }
        return "";
    }

    private static int normalizeType(Object typeValue) {
        if (typeValue == null || typeValue == JSONObject.NULL) return -1;
        if (typeValue instanceof Number) {
            int v = ((Number) typeValue).intValue();
            return (v == 0 || v == 1 || v == 2) ? v : -1;
        }
        String text = normalize(String.valueOf(typeValue));
        if (text.contains("转账") || text.equals("transfer") || text.equals("2")) return 2;
        if (text.contains("收入") || text.contains("income") || text.contains("进账")
                || text.equals("1")) return 1;
        if (text.contains("支出") || text.contains("expense") || text.equals("0")) return 0;
        return -1;
    }

    private static String sanitize(String value) {
        return com.example.budgetapp.util.autotrack.MerchantNameFilter
                .sanitize(value == null ? "" : value.trim());
    }

    private static double readConfidence(JSONObject object) {
        for (String key : new String[]{"confidence", "classificationConfidence", "categoryConfidence"}) {
            if (!object.has(key) || object.isNull(key)) continue;
            Object raw = object.opt(key);
            double value;
            if (raw instanceof Number) {
                value = ((Number) raw).doubleValue();
            } else {
                String text = String.valueOf(raw).trim().replace("%", "");
                try {
                    value = Double.parseDouble(text);
                    if (String.valueOf(raw).contains("%")) value /= 100d;
                } catch (Exception e) {
                    continue;
                }
            }
            if (value > 1d && value <= 100d) value /= 100d;
            return Math.max(0d, Math.min(1d, value));
        }
        return 0d;
    }

    private static List<String> readCandidates(JSONArray array) {
        List<String> out = new ArrayList<>();
        if (array == null) return out;
        for (int i = 0; i < array.length() && out.size() < 3; i++) {
            Object item = array.opt(i);
            String value = "";
            if (item instanceof JSONObject) {
                JSONObject obj = (JSONObject) item;
                String cat = firstNonEmpty(obj.optString("category", ""), obj.optString("mainCategory", ""));
                String sub = firstNonEmpty(obj.optString("subCategory", ""), obj.optString("subcategory", ""));
                value = sub.isEmpty() ? cat : (cat.isEmpty() ? sub : cat + "/" + sub);
            } else if (item != null) {
                value = String.valueOf(item).trim();
            }
            if (!value.isEmpty() && !out.contains(value)) out.add(value);
        }
        return out;
    }

    private static String sanitizeIdentifier(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.length() < 6 || value.length() > 64) return "";
        return value.matches("[A-Za-z0-9_-]+") ? value : "";
    }

    private static String normalizeStatus(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        // Keep refund terminal states ahead of the generic "success" matcher.
        if (s.contains("refund_success") || s.contains("退款成功")) return "refund_success";
        if (s.contains("refund_pending") || s.contains("退款处理中")
                || s.contains("refund_processing")) return "refund_pending";
        if (s.contains("failed") || s.contains("取消") || s.contains("关闭") || s.contains("失败")) return "failed";
        if (s.contains("non_bill") || s.contains("not_bill") || s.contains("非账单")) return "non_bill";
        if (s.contains("success") || s.contains("成功") || s.contains("已完成") || s.contains("paid")) return "success";
        return s.isEmpty() ? "unknown" : s;
    }

    /** 支持 yyyy-MM-dd HH:mm[:ss] / ISO-8601 / yyyy/MM/dd / 中文年月日，无法解析返回 -1。 */
    public static long parseDateTime(String raw) {
        if (raw == null) return -1L;
        String s = raw.trim().replace('年', '-').replace('月', '-').replace('日', ' ')
                .replace('/', '-').replace('T', ' ').replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) return -1L;
        String[] patterns = {"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd HH:mm:ss.SSS",
                "yyyy-MM-dd", "yyyy-M-d H:mm", "yyyy-M-d H:mm:ss", "yyyy-M-d"};
        for (String pattern : patterns) {
            try {
                java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat(pattern, Locale.CHINA);
                sdf.setLenient(false);
                java.util.Date d = sdf.parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {
            }
        }
        return -1L;
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim()
                .replace("：", "")
                .replace(":", "")
                .replace(",", "")
                .replace("-", "")
                .replace("_", "")
                .replace(" ", "")
                .toLowerCase(Locale.ROOT);
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return "";
    }

    private static class CategoryMatch {
        final String parent;
        final String value;

        CategoryMatch(String parent, String value) {
            this.parent = parent;
            this.value = value;
        }
    }
}
