package com.example.budgetapp.automation;

import android.content.Context;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.vector.TextNormalizer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 只读历史账目检索器：把用户已有账单中「商户 -> 科目」的稳定对应关系整理成 AI 提示词参考。
 *
 * <p>不写库、不改分类体系、不发送原始金额/备注，只提供脱敏后的商户摘要与科目名称。
 * 历史参考只用于提高一致性，是否采信仍由 AI 输出、分类树校验和置信度门控共同决定。</p>
 */
public final class AccountingHistoryProvider {
    private static final int MAX_SCAN = 2000;
    private static final int MAX_HINTS = 12;

    private AccountingHistoryProvider() {}

    private static final class Stat {
        final String typeKey;
        final String merchant;
        final String category;
        final String subCategory;
        int count;
        long lastAt;
        Stat(String typeKey, String merchant, String category, String subCategory, long lastAt) {
            this.typeKey = typeKey;
            this.merchant = merchant;
            this.category = category;
            this.subCategory = subCategory;
            this.lastAt = lastAt;
        }
    }

    /** 返回可直接拼到用户提示词里的历史参考；无历史或无有效匹配时返回空串。 */
    public static String buildPromptHints(Context context, String rawText, int type) {
        if (context == null) return "";
        try {
            List<Transaction> all = AppDatabase.getDatabase(context.getApplicationContext())
                    .transactionDao().getAllTransactionsSync();
            if (all == null || all.isEmpty()) return "";
            Map<String, Stat> stats = new HashMap<>();
            int scanned = 0;
            for (Transaction t : all) {
                if (t == null || scanned >= MAX_SCAN) break;
                scanned++;
                if (t.type != 0 && t.type != 1) continue;
                if (t.isSettled == false || t.excludeFromStats) continue;
                String cat = trim(t.category);
                String sub = trim(t.subCategory);
                if (cat.isEmpty() || "自定义".equals(cat) || DefaultCategoryRules.isGenericCategoryName(cat)) continue;
                String merchant = cleanMerchant(t.note);
                if (merchant.length() < 2) continue;
                String key = t.type + "|" + merchant.toLowerCase(Locale.ROOT) + "|" + cat + "|" + sub;
                Stat s = stats.get(key);
                if (s == null) {
                    s = new Stat(t.type + "|" + merchant.toLowerCase(Locale.ROOT), merchant, cat, sub, t.date);
                    stats.put(key, s);
                }
                s.count++;
                if (t.date > s.lastAt) s.lastAt = t.date;
            }
            if (stats.isEmpty()) return "";
            String query = normalize(rawText);
            List<Stat> ranked = new ArrayList<>();
            for (Stat s : stats.values()) {
                int match = matchScore(query, s.typeKey, type);
                if (match > 0) {
                    s.count += match; // 临时排序加权，不落库
                    ranked.add(s);
                }
            }
            ranked.sort(Comparator.comparingInt((Stat s) -> s.count).reversed()
                    .thenComparing(Comparator.comparingLong((Stat s) -> s.lastAt).reversed()));
            if (ranked.size() > MAX_HINTS) ranked = new ArrayList<>(ranked.subList(0, MAX_HINTS));
            if (ranked.isEmpty()) {
                // 没有同商户历史时，仅提供最近稳定使用的分类示例，帮助模型保持命名口径一致。
                ranked = new ArrayList<>(stats.values());
                ranked.sort(Comparator.comparingLong((Stat s) -> s.lastAt).reversed());
                if (ranked.size() > 6) ranked = new ArrayList<>(ranked.subList(0, 6));
            }
            StringBuilder sb = new StringBuilder();
            sb.append("【历史账目参考（来自本机已有账目；同商户/同用途优先沿用，冲突或不足时降低置信度）】");
            for (Stat s : ranked) {
                if (s == null) continue;
                sb.append("\n- ").append("1|".equals(s.typeKey.substring(0, 2)) ? "收入" : "支出")
                        .append(" · ").append(com.example.budgetapp.ai.AiPrivacySanitizer.sanitizeForCloudAi(s.merchant))
                        .append(" -> ").append(com.example.budgetapp.ai.AiPrivacySanitizer.sanitizeForCloudAi(s.category));
                if (!s.subCategory.isEmpty()) {
                    sb.append("/").append(com.example.budgetapp.ai.AiPrivacySanitizer.sanitizeForCloudAi(s.subCategory));
                }
                sb.append("（历史 ").append(s.count).append(" 笔）");
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static int matchScore(String query, String typeKey, int type) {
        if (query.isEmpty()) return 0;
        int sep = typeKey.indexOf('|');
        if (sep <= 0) return 0;
        if (type == 0 || type == 1) {
            String wanted = type + "|";
            if (!typeKey.startsWith(wanted)) return 0;
        }
        String merchantKey = typeKey.substring(sep + 1);
        if (merchantKey.length() < 2) return 0;
        if (query.contains(merchantKey)) return 3;
        // 长文本中的商户简称：至少两个连续字符重叠，避免只凭单字乱匹配。
        if (query.length() >= 2 && merchantKey.length() >= 2) {
            for (int i = 0; i + 1 < merchantKey.length(); i++) {
                String gram = merchantKey.substring(i, i + 2);
                if (query.contains(gram)) return 1;
            }
        }
        return 0;
    }

    private static String cleanMerchant(String note) {
        if (note == null) return "";
        try {
            String core = TextNormalizer.clean(note);
            if (core == null) return "";
            core = core.replaceAll("\\s+", " ").trim();
            if (core.length() > 24) core = core.substring(0, 24);
            return core;
        } catch (Throwable ignored) {
            String s = note.trim();
            return s.length() > 24 ? s.substring(0, 24) : s;
        }
    }

    private static String normalize(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Punct}，。：；、（）【】]+", "");
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
