package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 自动记账交易指纹去重闸门（持久化，跨通道生效）。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>有订单号，或页面/短信给出秒级精确交易时间时：
 *       以「订单号 / 秒级时间 + 金额 + 收支方向 + 交易对方」生成精确指纹（7 天 TTL）；</li>
 *   <li>仅日期 / 仅分钟（0 填充）的时间不生成精确指纹，避免同日同价消费被永久吞单；</li>
 *   <li>没有精确时间时：15 秒内「同金额 + 同账户 + 同方向」自动去重合并；</li>
 *   <li>判定时精确指纹与短窗口指纹取并集，任一命中即视为重复；</li>
 *   <li>弹窗/落库前可通过 {@link #reserve} 原子占位，避免跨通道 check-then-act 竞态。</li>
 * </ul>
 */
public final class TransactionFingerprintStore {

    /** 无精确时间时的自动去重窗口：15 秒。 */
    public static final long SHORT_WINDOW_MS = 15_000L;

    /** 精确指纹有效期：7 天（避免永久表无限增长与跨日误杀）。 */
    public static final long EXACT_TTL_MS = 7L * 24L * 60L * 60L * 1000L;

    private static final String PREF_NAME = "auto_track_fingerprint_prefs";
    private static final String KEY_EXACT = "exact_entries";
    private static final String KEY_SHORT = "short_entries";
    private static final String KEY_VERSION = "fp_version";
    /** 指纹版本：2 起仅秒级精度/订单号生成精确指纹，并启用 7 天 TTL。旧版本指纹在首次访问时整体清空。 */
    private static final int CURRENT_VERSION = 2;
    private static final int MAX_EXACT_ENTRIES = 1000;
    private static final int MAX_SHORT_ENTRIES = 64;

    private static final Object LOCK = new Object();

    /** 订单号/交易号/流水号：支持「订单号：123」「商家订单号 123」等写法。 */
    private static final Pattern ORDER_ID_PATTERN = Pattern.compile(
            "(?:交易订单号|商家订单号|业务流水号|订单号|交易号|流水号|凭证号|订单编号)"
                    + "[\\s:：]*([A-Za-z0-9\\-_]{6,64})");

    /** 纯日期形态（2026-12-18 / 20261218 / 2026-12-18），不是订单号。 */
    private static final Pattern DATE_LIKE_ID = Pattern.compile(
            "^(?:19|20)\\d{2}[-/]?\\d{2}[-/]?\\d{2}$");

    /** 交易指纹：exactKey 为空表示没有精确时间/订单号，只能走短窗口去重。 */
    public static final class Fingerprint {
        public final String exactKey;
        public final String shortKey;

        public Fingerprint(String exactKey, String shortKey) {
            this.exactKey = exactKey == null ? "" : exactKey;
            this.shortKey = shortKey == null ? "" : shortKey;
        }

        public boolean hasExact() {
            return !exactKey.isEmpty();
        }

        public boolean isUsable() {
            return hasExact() || !shortKey.isEmpty();
        }
    }

    private TransactionFingerprintStore() {
    }

    /**
     * 构建一次账单的指纹。
     *
     * @param timePrecision 账单时间精度（{@link TimeRules#PRECISION_NONE} 等）；仅秒级精度才参与精确指纹
     * @param assetId       已匹配的资产 ID（&gt;0 时优先作为账户维度，保证无障碍/短信两条通道账户口径一致）
     */
    public static Fingerprint build(double amount, int type, String merchant, String remark,
                                    String account, int assetId, long billTime, int timePrecision,
                                    String rawText) {
        long cents = Math.round(Math.abs(amount) * 100d);
        String counterparty = normalizeCounterparty(merchant, remark);
        String orderId = extractOrderId(rawText);
        String exact = "";
        if (!orderId.isEmpty()) {
            exact = sha256("order|" + orderId + "|" + cents + "|" + type);
        } else if (billTime > 0L && timePrecision >= TimeRules.PRECISION_SECOND) {
            exact = sha256("time|" + (billTime / 1000L) + "|" + cents + "|" + type + "|" + counterparty);
        }
        String assetKey = assetId > 0 ? ("asset:" + assetId) : ("acct:" + normalizeText(account));
        String shortKey = sha256("short|" + cents + "|" + type + "|" + assetKey);
        return new Fingerprint(exact, shortKey);
    }

    /** 兼容旧签名：未提供时间精度时只信任订单号，不再用可能被 0 填充的时间生成永久指纹。 */
    public static Fingerprint build(double amount, int type, String merchant, String remark,
                                    String account, int assetId, long billTime, String rawText) {
        return build(amount, type, merchant, remark, account, assetId, billTime,
                TimeRules.PRECISION_NONE, rawText);
    }

    /** 从页面文本提取订单号/交易号/流水号；没有返回空串。 */
    public static String extractOrderId(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        Matcher m = ORDER_ID_PATTERN.matcher(rawText);
        if (!m.find()) return "";
        String id = m.group(1) == null ? "" : m.group(1).trim();
        if (id.isEmpty() || DATE_LIKE_ID.matcher(id).matches()) return "";
        // 纯数字太短容易是日期/时间（如 20261214），要求至少 10 位；含字母的 6 位以上即可。
        boolean hasLetter = false;
        for (int i = 0; i < id.length(); i++) {
            if (Character.isLetter(id.charAt(i))) {
                hasLetter = true;
                break;
            }
        }
        if (id.length() < (hasLetter ? 6 : 10)) return "";
        return id;
    }

    /** 交易对方归一化：商户 + 备注，忽略大小写、空白与常见标点。 */
    static String normalizeCounterparty(String merchant, String remark) {
        String m = normalizeText(merchant);
        String r = normalizeText(remark);
        if (r.isEmpty() || m.equals(r) || r.contains(m)) return r;
        if (m.contains(r)) return m;
        return m + "|" + r;
    }

    private static String normalizeText(String s) {
        if (s == null) return "";
        return s.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\-_·:：,，.。()（）\\[\\]【】]+", "");
    }

    /** 短窗口命中判定（纯函数，便于单测）。 */
    public static boolean isShortWindowHit(long recordedAt, long now) {
        if (recordedAt <= 0L || now <= 0L) return false;
        long diff = now - recordedAt;
        if (diff < 0) diff = -diff;
        return diff <= SHORT_WINDOW_MS;
    }

    /** 精确指纹是否仍在有效期内（纯函数，便于单测）。 */
    public static boolean isExactAlive(long recordedAt, long now) {
        if (recordedAt <= 0L || now <= 0L) return recordedAt > 0L;
        long diff = now - recordedAt;
        if (diff < 0) diff = -diff;
        return diff <= EXACT_TTL_MS;
    }

    /**
     * 是否重复（并集判定）：精确指纹（未过期）命中，或 15 秒短窗口命中，均视为重复。
     */
    public static boolean isDuplicate(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return false;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            return isDuplicateLocked(sp, fp, now);
        }
    }

    /**
     * 原子占位：若未重复则写入短窗口占位记录并返回 true（调用方应在确认后 {@link #record}）；
     * 若已重复返回 false。用于替代跨通道的 check-then-act。
     */
    public static boolean reserve(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return true;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            if (isDuplicateLocked(sp, fp, now)) return false;
            String oldShort = sp.getString(KEY_SHORT, "");
            String updatedShort = upsertEntry(oldShort, fp.shortKey, now, MAX_SHORT_ENTRIES, true, 0L);
            if (!updatedShort.equals(oldShort)) {
                sp.edit().putString(KEY_SHORT, updatedShort).apply();
            }
            return true;
        }
    }

    /** 释放本次占位（用户取消确认时调用；仅移除本次写入的短窗口占位）。 */
    public static void release(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || fp.shortKey.isEmpty()) return;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            String oldShort = sp.getString(KEY_SHORT, "");
            String updated = removeShortEntry(oldShort, fp.shortKey, now);
            if (!updated.equals(oldShort)) {
                sp.edit().putString(KEY_SHORT, updated).apply();
            }
        }
    }

    /**
     * 确认窗保存前复核：排除本通道弹窗时在短窗口表里写入的自占位（记录时间戳 == reservedAt），
     * 其余精确/短窗口命中（说明另一通道已记录同一笔）仍视为重复。
     */
    public static boolean isDuplicateExcludingReservation(Context ctx, Fingerprint fp,
                                                          long reservedAt, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return false;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            if (fp.hasExact() && containsExact(sp.getString(KEY_EXACT, ""), fp.exactKey, now)) {
                return true;
            }
            return containsShortExcept(sp.getString(KEY_SHORT, ""), fp.shortKey, now, reservedAt);
        }
    }

    private static boolean containsShortExcept(String raw, String key, long now, long exceptTs) {
        for (String line : splitEntries(raw)) {
            int sep = line.indexOf('|');
            if (sep <= 0) continue;
            if (!key.equals(line.substring(0, sep))) continue;
            long ts = 0L;
            try {
                ts = Long.parseLong(line.substring(sep + 1));
            } catch (NumberFormatException ignored) {
            }
            if (exceptTs > 0L && ts == exceptTs) continue; // 本通道自占位
            if (isShortWindowHit(ts, now)) return true;
        }
        return false;
    }

    /** 记录一次已落库/已确认的交易指纹。幂等，可重复调用。 */
    public static void record(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            SharedPreferences.Editor editor = null;
            if (fp.hasExact()) {
                String old = sp.getString(KEY_EXACT, "");
                String updated = upsertEntry(old, fp.exactKey, now, MAX_EXACT_ENTRIES, false, EXACT_TTL_MS);
                if (!updated.equals(old)) {
                    editor = sp.edit();
                    editor.putString(KEY_EXACT, updated);
                }
            }
            // 无论有没有精确指纹，都写入短窗口记录，供另一通道「无时间账单」合并。
            String oldShort = sp.getString(KEY_SHORT, "");
            String updatedShort = upsertEntry(oldShort, fp.shortKey, now, MAX_SHORT_ENTRIES, true, 0L);
            if (!updatedShort.equals(oldShort)) {
                if (editor == null) editor = sp.edit();
                editor.putString(KEY_SHORT, updatedShort);
            }
            if (editor != null) editor.apply();
        }
    }

    /** 清空指纹库（测试/用户重置自动记账时使用）。 */
    public static void clear(Context ctx) {
        if (ctx == null) return;
        synchronized (LOCK) {
            ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().clear().apply();
        }
    }

    // ==================== 内部读写 ====================

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    /** 旧版指纹（日期级/分钟级时间生成的永久键）不可信：版本升级时整体清空。 */
    private static void ensureVersion(SharedPreferences sp) {
        if (sp.getInt(KEY_VERSION, 0) >= CURRENT_VERSION) return;
        sp.edit().remove(KEY_EXACT).remove(KEY_SHORT)
                .putInt(KEY_VERSION, CURRENT_VERSION).apply();
    }

    private static boolean isDuplicateLocked(SharedPreferences sp, Fingerprint fp, long now) {
        if (fp.hasExact() && containsExact(sp.getString(KEY_EXACT, ""), fp.exactKey, now)) {
            return true;
        }
        return containsShort(sp.getString(KEY_SHORT, ""), fp.shortKey, now);
    }

    private static boolean containsExact(String raw, String key, long now) {
        for (String line : splitEntries(raw)) {
            int sep = line.indexOf('|');
            String k = sep > 0 ? line.substring(0, sep) : line;
            if (!key.equals(k)) continue;
            long ts = 0L;
            if (sep > 0) {
                try {
                    ts = Long.parseLong(line.substring(sep + 1));
                } catch (NumberFormatException ignored) {
                }
            }
            if (isExactAlive(ts, now)) return true;
        }
        return false;
    }

    private static boolean containsShort(String raw, String key, long now) {
        for (String line : splitEntries(raw)) {
            int sep = line.indexOf('|');
            if (sep <= 0) continue;
            if (!key.equals(line.substring(0, sep))) continue;
            long ts = 0L;
            try {
                ts = Long.parseLong(line.substring(sep + 1));
            } catch (NumberFormatException ignored) {
            }
            if (isShortWindowHit(ts, now)) return true;
        }
        return false;
    }

    private static List<String> splitEntries(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\\n")) {
            if (line != null && !line.trim().isEmpty()) out.add(line.trim());
        }
        return out;
    }

    private static String removeShortEntry(String raw, String key, long now) {
        List<String> entries = splitEntries(raw);
        StringBuilder sb = new StringBuilder();
        for (String line : entries) {
            int sep = line.indexOf('|');
            if (sep > 0 && key.equals(line.substring(0, sep))) {
                long ts = 0L;
                try {
                    ts = Long.parseLong(line.substring(sep + 1));
                } catch (NumberFormatException ignored) {
                }
                if (ts == now) continue; // 只释放本次占位
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }

    /**
     * 写入一条记录。
     * keepExisting=true 用于短窗口：同 key 只保留最新时间戳；false 用于精确指纹：同 key 不重复写入。
     * ttlMs &gt; 0 时同时清理过期条目（精确指纹 7 天 TTL）。
     */
    private static String upsertEntry(String raw, String key, long now, int maxEntries,
                                      boolean keepExisting, long ttlMs) {
        List<String> entries = splitEntries(raw);
        StringBuilder sb = new StringBuilder();
        sb.append(key).append('|').append(now);
        int added = 0;
        for (String line : entries) {
            int sep = line.indexOf('|');
            String k = sep > 0 ? line.substring(0, sep) : line;
            if (!keepExisting && key.equals(k)) return raw; // 精确指纹已存在，原样返回
            if (key.equals(k)) continue; // 短窗口：用最新记录覆盖旧时间戳
            if (ttlMs > 0 && sep > 0) {
                try {
                    long ts = Long.parseLong(line.substring(sep + 1));
                    if (!isExactAlive(ts, now)) continue; // 过期条目不再保留
                } catch (NumberFormatException ignored) {
                }
            }
            if (added < maxEntries - 1) {
                sb.append('\n').append(line);
                added++;
            }
        }
        return sb.toString();
    }

    static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Exception e) {
            // 理论上不会发生；退化为 hashCode 组合保证不崩溃
            return Integer.toHexString((input == null ? "" : input).hashCode());
        }
    }
}