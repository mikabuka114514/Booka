package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.WorkerThread;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AutoTrackFingerprintEntity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * 自动记账交易指纹去重闸门（持久化，跨通道生效）。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>有订单号，或页面/短信给出秒级精确交易时间时：
 *       以「订单号 / 秒级时间 + 金额 + 收支方向 + 交易对方」生成精确指纹（7 天 TTL）；</li>
 *   <li>同一笔交易同时具备订单号与秒级时间时，同时保留两条精确键，
 *       先到通道（只有时间）与后到通道（带单号）仍能互相识别；</li>
 *   <li>仅日期 / 仅分钟（0 填充）的时间不生成精确指纹，避免同日同价消费被永久吞单；</li>
 *   <li>没有精确时间时：15 秒内「同金额 + 同账户 + 同方向」自动去重合并；
 *       但若双方都有非空且不同的订单号/交易对方，短窗口不合并（避免同额连刷被误杀）；</li>
 *   <li>判定时精确指纹与短窗口指纹取并集，任一命中即视为重复；</li>
 *   <li>短窗口与 7 天 TTL 优先使用单调时钟 elapsedRealtime（同一开机周期内不受墙钟校时影响），
 *       跨重启回退到墙钟；负差值不再取绝对值（时钟回拨不会误命中历史记录）；</li>
 *   <li>关键写入使用同步 commit，避免进程被杀时丢失指纹。</li>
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
    /** 指纹版本：3 起短窗口 orderId/counterparty 改为设备级 HMAC-SHA256 摘要，清空旧明文/URL 编码条目。 */
    private static final int CURRENT_VERSION = 3;
    private static final int MAX_EXACT_ENTRIES = 1000;
    private static final int MAX_SHORT_ENTRIES = 64;
    private static final int MAX_SHORT_ORDER_ID_LEN = 64;
    private static final int MAX_SHORT_COUNTERPARTY_LEN = 128;
    private static final String SHORT_DIGEST_PREFIX = "h:";
    private static final String KEY_SHORT_HMAC_ALIAS = "booka_fp_short_hmac_v1";
    private static final AtomicLong sClearGeneration = new AtomicLong(0L);
    private static final AtomicLong sReservationSeq = new AtomicLong(1L);
    private static final Pattern SHORT_NUMERIC_SERIAL = Pattern.compile("^\\d{6,9}$");
    private static volatile SecretKey sShortHmacKey;
    private static volatile SecretKey sFallbackHmacKey;

    private static final Object LOCK = new Object();
    /** 按 SharedPreferences 实例缓存已解析精确指纹索引（raw 未变化时 O(1) 判重，测试多实例自动隔离）。 */
    private static final Map<SharedPreferences, ExactIndexCache> EXACT_CACHE = new WeakHashMap<>();

    private static final class ExactIndexCache {
        String rawSnapshot;
        final LinkedHashMap<String, ExactEntry> entries = new LinkedHashMap<>();

        ExactIndexCache(String rawSnapshot) {
            this.rawSnapshot = rawSnapshot == null ? "" : rawSnapshot;
        }
    }

    /** 电商/业务订单号。 */
    private static final Pattern ORDER_ID_PATTERN = Pattern.compile(
            "(?:交易订单号|商家订单号|订单编号|订单号)"
                    + "[\\s:：]*([A-Za-z0-9\\-_]{6,64})");

    /** 支付/银行侧交易流水号，与订单号分开提取。 */
    private static final Pattern TRANSACTION_ID_PATTERN = Pattern.compile(
            "(?:业务流水号|交易流水号|交易单号|交易号|流水号|凭证号)"
                    + "[\\s:：]*([A-Za-z0-9\\-_]{6,64})");

    /** 纯日期形态（2026-12-18 / 20261218 / 2026-12-18），不是订单号。 */
    private static final Pattern DATE_LIKE_ID = Pattern.compile(
            "^(?:19|20)\\d{2}[-/]?\\d{2}[-/]?\\d{2}$");

    /**
     * 交易指纹：exactKey 为空表示没有精确时间/订单号，只能走短窗口去重。
     * exactKeys 同时保存订单号键与秒级时间键（两者可能同时存在）。
     */
    public static final class Fingerprint {
        /** 主精确键（exactKeys 的第一个元素），兼容旧调用方。 */
        public final String exactKey;
        public final String shortKey;
        /** 全部可用的精确键（订单号键、秒级时间键）；不可变。 */
        public final List<String> exactKeys;
        /** 本笔交易提取到的订单号或主标识（用于短窗口冲突否决），可能为空。 */
        public final String orderId;
        /** 本笔交易提取到的支付/银行流水号（与 orderId 分开保留以便冲突比对），可能为空。 */
        public final String transactionId;
        /** 归一化后的交易对方（商户+备注，用于短窗口冲突否决），可能为空。 */
        public final String counterparty;

        public Fingerprint(String exactKey, String shortKey) {
            this(splitExactKeys(exactKey), shortKey, "", "", "");
        }

        public Fingerprint(String exactKey, String shortKey, String orderId, String counterparty) {
            this(splitExactKeys(exactKey), shortKey, orderId, "", counterparty);
        }

        private Fingerprint(List<String> keys, String shortKey, String orderId,
                            String transactionId, String counterparty) {
            List<String> clean = new ArrayList<>();
            if (keys != null) {
                for (String k : keys) {
                    if (k != null && !k.isEmpty() && !clean.contains(k)) clean.add(k);
                }
            }
            this.exactKeys = Collections.unmodifiableList(clean);
            this.exactKey = clean.isEmpty() ? "" : clean.get(0);
            this.shortKey = shortKey == null ? "" : shortKey;
            this.orderId = orderId == null ? "" : orderId;
            this.transactionId = transactionId == null ? "" : transactionId;
            this.counterparty = counterparty == null ? "" : counterparty;
        }

        public boolean hasExact() {
            return !exactKeys.isEmpty();
        }

        public boolean isUsable() {
            return hasExact() || !shortKey.isEmpty();
        }

        /** 供确认窗状态序列化：多个精确键用英文逗号连接。 */
        public String exactKeySpec() {
            return String.join(",", exactKeys);
        }
    }

    private TransactionFingerprintStore() {
    }

    private static List<String> splitExactKeys(String exactKey) {
        List<String> out = new ArrayList<>();
        if (exactKey == null || exactKey.isEmpty()) return out;
        for (String part : exactKey.split(",")) {
            String k = part == null ? "" : part.trim();
            if (!k.isEmpty() && !out.contains(k)) out.add(k);
        }
        return out;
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
        return build(amount, type, merchant, remark, account, assetId, billTime, timePrecision,
                rawText, "");
    }

    /** 带币种维度的指纹构建；currencySymbol 为空时保持旧键不变。 */
    public static Fingerprint build(double amount, int type, String merchant, String remark,
                                    String account, int assetId, long billTime, int timePrecision,
                                    String rawText, String currencySymbol) {
        String orderId = extractOrderId(rawText);
        String transactionId = extractTransactionId(rawText);
        return buildWithIdentifiers(amount, type, merchant, remark, account, assetId,
                billTime, timePrecision, orderId, transactionId, currencySymbol);
    }

    /**
     * Build a fingerprint from separately recognized per-record identifiers.
     * Both order IDs and transaction IDs use the same legacy key namespace, so two channels
     * can match the same identifier even when they label it differently. Keeping one key per
     * identifier also preserves the existing exact-key cardinality and persisted-key format.
     */
    public static Fingerprint buildWithIdentifiers(
            double amount, int type, String merchant, String remark,
            String account, int assetId, long billTime, int timePrecision,
            String orderId, String transactionId, String currencySymbol) {
        return buildWithIdentifiers(amount, type, merchant, remark, account, assetId,
                billTime, timePrecision, orderId, transactionId, currencySymbol, "");
    }

    /**
     * Supports optional sourceScope (e.g. bank package/institution) so 6–9 digit pure-numeric
     * serial numbers from different institutions do not collide in the exact-key namespace.
     */
    public static Fingerprint buildWithIdentifiers(
            double amount, int type, String merchant, String remark,
            String account, int assetId, long billTime, int timePrecision,
            String orderId, String transactionId, String currencySymbol,
            String sourceScope) {
        if (!Double.isFinite(amount) || amount <= 0d) {
            return new Fingerprint("", "");
        }
        long minorUnits = toMinorUnits(amount, currencySymbol);
        if (minorUnits <= 0L) {
            return new Fingerprint("", "");
        }
        String counterparty = normalizeCounterparty(merchant, remark);
        String cleanOrderId = safeIdentifier(orderId);
        // Bank/payment流水号 are often 6-9 numeric digits; the explicit field label supplies
        // context, so do not apply the stricter order-number minimum used to reject date strings.
        String cleanTransactionId = safeTransactionIdentifier(transactionId);
        String currency = normalizeCurrencyForFingerprint(currencySymbol);
        String currencyPart = currency.isEmpty() ? "" : "|" + currency;
        String scope = normalizeText(sourceScope);

        List<String> exactKeys = new ArrayList<>();
        addIdentifierKeys(exactKeys, cleanOrderId, minorUnits, type, currencyPart, "");
        String txnScope = (!scope.isEmpty() && SHORT_NUMERIC_SERIAL.matcher(cleanTransactionId).matches())
                ? scope : "";
        addIdentifierKeys(exactKeys, cleanTransactionId, minorUnits, type, currencyPart, txnScope);
        if (billTime > 0L && timePrecision >= TimeRules.PRECISION_SECOND) {
            String timeKey = sha256("time|" + (billTime / 1000L) + "|" + minorUnits + "|" + type
                    + "|" + counterparty + currencyPart);
            if (!exactKeys.contains(timeKey)) exactKeys.add(timeKey);
        }

        String assetKey = assetId > 0 ? ("asset:" + assetId) : ("acct:" + normalizeText(account));
        String shortKey = sha256("short|" + minorUnits + "|" + type + "|" + assetKey + currencyPart);
        String conflictId = !cleanOrderId.isEmpty() ? cleanOrderId : cleanTransactionId;
        return new Fingerprint(exactKeys, shortKey, conflictId, cleanTransactionId, counterparty);
    }

    private static String normalizeCurrencyForFingerprint(String currencySymbol) {
        String c = normalizeText(currencySymbol);
        if (c.isEmpty() || "¥".equals(c) || "￥".equals(c) || "元".equals(c) || "cny".equals(c) || "rmb".equals(c)) {
            return "cny";
        }
        return c;
    }

    private static long toMinorUnits(double amount, String currencySymbol) {
        int digits = fractionDigitsForSymbol(currencySymbol);
        try {
            return BigDecimal.valueOf(Math.abs(amount))
                    .movePointRight(digits)
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();
        } catch (ArithmeticException ignored) {
            return -1L;
        }
    }

    private static int fractionDigitsForSymbol(String currencySymbol) {
        String raw = currencySymbol == null ? "" : currencySymbol.trim().toUpperCase(Locale.ROOT);
        if (raw.isEmpty() || "¥".equals(raw) || "￥".equals(raw) || "元".equals(raw)) return 2;
        if ("円".equals(raw)) return 0;
        if ("$".equals(raw) || "€".equals(raw) || "£".equals(raw)) return 2;
        if (raw.length() == 3) {
            try {
                int digits = Currency.getInstance(raw).getDefaultFractionDigits();
                if (digits >= 0 && digits <= 3) return digits;
            } catch (IllegalArgumentException ignored) {
            }
        }
        return 2;
    }

    private static void addIdentifierKeys(List<String> keys, String identifier,
                                          long minorUnits, int type, String currencyPart,
                                          String scope) {
        if (identifier == null || identifier.isEmpty()) return;
        String scopePart = (scope == null || scope.isEmpty()) ? "" : "|scope:" + scope;
        String key = sha256("order|" + identifier + "|" + minorUnits + "|" + type
                + currencyPart + scopePart);
        if (!keys.contains(key)) keys.add(key);
    }

    private static String safeIdentifier(String value) {
        String id = value == null ? "" : value.trim();
        if (!isValidOrderId(id)) return "";
        return id;
    }

    private static final Pattern ALLOWED_ID_CHARS = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern NORMALIZE_STRIP = Pattern.compile("[\\s\\-_·:：,，.。()（）\\[\\]【】]+");

    private static String safeTransactionIdentifier(String value) {
        String id = value == null ? "" : value.trim();
        if (id.length() < 6 || id.length() > 64 || DATE_LIKE_ID.matcher(id).matches()) return "";
        return ALLOWED_ID_CHARS.matcher(id).matches() ? id : "";
    }

    /** 兼容旧签名：未提供时间精度时只信任订单号，不再用可能被 0 填充的时间生成永久指纹。 */
    public static Fingerprint build(double amount, int type, String merchant, String remark,
                                    String account, int assetId, long billTime, String rawText) {
        return build(amount, type, merchant, remark, account, assetId, billTime,
                TimeRules.PRECISION_NONE, rawText);
    }

    /** 从页面文本提取订单号；不把银行流水号误标为订单号。 */
    public static String extractOrderId(String rawText) {
        return extractFirstIdentifier(rawText, ORDER_ID_PATTERN);
    }

    /** 从页面文本提取支付/银行流水号；明确的流水号字段允许 6 位以上数字。 */
    public static String extractTransactionId(String rawText) {
        if (rawText == null || rawText.isEmpty()) return "";
        Matcher m = TRANSACTION_ID_PATTERN.matcher(rawText);
        while (m.find()) {
            String id = m.group(1) == null ? "" : m.group(1).trim();
            if (!safeTransactionIdentifier(id).isEmpty()) return id;
        }
        return "";
    }

    private static String extractFirstIdentifier(String rawText, Pattern pattern) {
        if (rawText == null || rawText.isEmpty()) return "";
        Matcher m = pattern.matcher(rawText);
        while (m.find()) {
            String id = m.group(1) == null ? "" : m.group(1).trim();
            if (isValidOrderId(id)) return id;
        }
        return "";
    }

    private static boolean isValidOrderId(String id) {
        if (id == null || id.isEmpty() || DATE_LIKE_ID.matcher(id).matches()) return false;
        // 纯数字太短容易是日期/时间（如 20261214），要求至少 10 位；含字母的 6 位以上即可。
        boolean hasLetter = false;
        for (int i = 0; i < id.length(); i++) {
            if (Character.isLetter(id.charAt(i))) {
                hasLetter = true;
                break;
            }
        }
        return id.length() >= (hasLetter ? 6 : 10);
    }

    /** 交易对方归一化：商户 + 备注，忽略大小写、空白与常见标点。 */
    static String normalizeCounterparty(String merchant, String remark) {
        String m = normalizeText(merchant);
        String r = normalizeText(remark);
        if (m.isEmpty()) return r;
        if (r.isEmpty()) return m;
        if (m.equals(r)) return m;
        if (r.contains(m)) return r;
        if (m.contains(r)) return m;
        return m + "|" + r;
    }

    private static String normalizeText(String s) {
        if (s == null) return "";
        return NORMALIZE_STRIP.matcher(s.trim().toLowerCase(Locale.ROOT)).replaceAll("");
    }

    /** 短窗口命中判定（纯函数，便于单测）；负差值不再取绝对值。 */
    public static boolean isShortWindowHit(long recordedAt, long now) {
        if (recordedAt <= 0L || now <= 0L) return false;
        long diff = now - recordedAt;
        return diff >= 0L && diff <= SHORT_WINDOW_MS;
    }

    /** 短窗口命中判定（优先使用单调时钟 elapsedRealtime，同开机周期内不受墙钟回拨影响）。 */
    public static boolean isShortWindowHit(long recordedAt, long recordedElapsed,
                                           long now, long nowElapsed) {
        if (recordedElapsed >= 0L && nowElapsed >= recordedElapsed) {
            return nowElapsed - recordedElapsed <= SHORT_WINDOW_MS;
        }
        return isShortWindowHit(recordedAt, now);
    }

    /** 短窗口命中判定（同时校验开机周期 bootCount，跨重启回退墙钟比较）。 */
    public static boolean isShortWindowHit(long recordedAt, long recordedElapsed, int recordedBoot,
                                           long now, long nowElapsed, int currentBoot) {
        if (recordedBoot >= 0 && currentBoot == recordedBoot
                && recordedElapsed >= 0L && nowElapsed >= recordedElapsed) {
            return nowElapsed - recordedElapsed <= SHORT_WINDOW_MS;
        }
        return isShortWindowHit(recordedAt, now);
    }

    /** 精确指纹是否仍在有效期内（纯函数，便于单测）；now<=0 或负差值不再视为有效。 */
    public static boolean isExactAlive(long recordedAt, long now) {
        if (recordedAt <= 0L || now <= 0L) return false;
        long diff = now - recordedAt;
        return diff >= 0L && diff <= EXACT_TTL_MS;
    }

    /** 精确指纹有效期判定（优先使用单调时钟 elapsedRealtime）。 */
    public static boolean isExactAlive(long recordedAt, long recordedElapsed,
                                       long now, long nowElapsed) {
        if (recordedElapsed >= 0L && nowElapsed >= recordedElapsed) {
            return nowElapsed - recordedElapsed <= EXACT_TTL_MS;
        }
        return isExactAlive(recordedAt, now);
    }

    /** 精确指纹有效期判定（同时校验开机周期 bootCount，跨重启回退墙钟比较）。 */
    public static boolean isExactAlive(long recordedAt, long recordedElapsed, int recordedBoot,
                                       long now, long nowElapsed, int currentBoot) {
        if (recordedBoot >= 0 && currentBoot == recordedBoot
                && recordedElapsed >= 0L && nowElapsed >= recordedElapsed) {
            return nowElapsed - recordedElapsed <= EXACT_TTL_MS;
        }
        return isExactAlive(recordedAt, now);
    }

    /**
     * 短窗口冲突否决：短键只含「金额+方向+账户」，若双方都有非空且不同的订单号，
     * 或都有非空且不同的交易对方（互不包含），则不是同一笔交易，不允许短窗口合并。
     */
    static boolean shortEntryConflicts(String storedOrderId, String storedCounterparty,
                                       Fingerprint fp) {
        if (fp == null) return false;
        String so = storedOrderId == null ? "" : storedOrderId.trim();
        String o = fp.orderId == null ? "" : fp.orderId.trim();
        if (!so.isEmpty() && !o.isEmpty()) {
            if (so.startsWith(SHORT_DIGEST_PREFIX)) {
                String incomingDigest = encodeShortOrderId(o);
                if (!incomingDigest.isEmpty() && !so.equals(incomingDigest)) return true;
            } else if (!so.equalsIgnoreCase(o)) {
                return true;
            }
        }
        String sc = storedCounterparty == null ? "" : storedCounterparty;
        String c = fp.counterparty == null ? "" : fp.counterparty;
        if (!sc.isEmpty() && !c.isEmpty()) {
            if (sc.startsWith(SHORT_DIGEST_PREFIX)) {
                String incomingDigest = encodeShortCounterparty(c);
                if (!incomingDigest.isEmpty() && !sc.equals(incomingDigest)) return true;
            } else if (!sameCounterparty(sc, c)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameCounterparty(String a, String b) {
        return normalizeText(a).equals(normalizeText(b));
    }

    /**
     * 是否重复（并集判定）：精确指纹（未过期）命中，或 15 秒短窗口命中，均视为重复。
     */
    public static boolean isDuplicate(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return false;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            return isDuplicateLocked(sp, fp, now, currentElapsed(), currentBootCount(ctx));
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
            return reserveLocked(sp, fp, now, currentElapsed(), currentBootCount(ctx), "");
        }
    }

    /** 原子占位并返回唯一 reservationId（避免同毫秒双通道自占位冲突）；重复时返回空串。 */
    public static String reserveWithToken(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return "";
        String token = Long.toString(sReservationSeq.getAndIncrement(), 36)
                + "_" + Long.toString(now, 36);
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            return reserveLocked(sp, fp, now, currentElapsed(), currentBootCount(ctx), token)
                    ? token : "";
        }
    }

    /** 按唯一 reservationId 释放占位。 */
    public static void releaseByToken(Context ctx, Fingerprint fp, String reservationId) {
        if (ctx == null || fp == null || fp.shortKey.isEmpty()
                || reservationId == null || reservationId.isEmpty()) return;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            String oldShort = sp.getString(KEY_SHORT, "");
            String updated = removeShortEntryByToken(oldShort, fp.shortKey, reservationId);
            if (!updated.equals(oldShort)) {
                putAndCommit(sp, KEY_SHORT, updated);
            }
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
                putAndCommit(sp, KEY_SHORT, updated);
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
            return isDuplicateExcludingReservationLocked(
                    sp, fp, reservedAt, "", now, currentElapsed(), currentBootCount(ctx));
        }
    }

    /** 按唯一 reservationId 排除自占位复核。 */
    public static boolean isDuplicateExcludingToken(Context ctx, Fingerprint fp,
                                                    String reservationId, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return false;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            return isDuplicateExcludingReservationLocked(
                    sp, fp, 0L, reservationId == null ? "" : reservationId,
                    now, currentElapsed(), currentBootCount(ctx));
        }
    }

    /** 记录一次已落库/已确认的交易指纹。幂等，可重复调用。 */
    public static void record(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return;
        synchronized (LOCK) {
            SharedPreferences sp = prefs(ctx);
            ensureVersion(sp);
            recordLocked(sp, fp, now, currentElapsed(), currentBootCount(ctx));
        }
    }

    /**
     * Check keys committed in Room. Call from a worker thread only.
     * SharedPreferences still provides the short-lived reservation path; Room is the durable
     * source of truth after a transaction has committed.
     */
    @WorkerThread
    public static boolean isPersistedDuplicate(Context ctx, Fingerprint fp, long now) {
        if (ctx == null || fp == null || !fp.isUsable()) return false;
        try {
            return isPersistedDuplicate(AppDatabase.getDatabase(ctx), fp, now, currentBootCount(ctx));
        } catch (Throwable t) {
            Log.w("TransactionFpStore", "Room 指纹查重失败，回退偏好闸门", t);
            return false;
        }
    }

    @WorkerThread
    public static boolean isPersistedDuplicate(AppDatabase db, Fingerprint fp, long now) {
        return isPersistedDuplicate(db, fp, now, -1);
    }

    @WorkerThread
    public static boolean isPersistedDuplicate(AppDatabase db, Fingerprint fp, long now, int currentBoot) {
        if (db == null || fp == null || !fp.isUsable()) return false;
        List<String> keys = new ArrayList<>();
        for (String exact : fp.exactKeys) {
            if (exact != null && !exact.isEmpty()) keys.add("exact:" + exact);
        }
        String shortPrefix = "__no_short_fingerprint__%";
        if (fp.shortKey != null && !fp.shortKey.isEmpty()) {
            // Several distinct same-amount transactions can share the same shortKey.
            // Query all identity-suffixed rows so order/counterparty conflict checks remain possible.
            shortPrefix = "short:" + fp.shortKey + ":%";
        }
        if (keys.isEmpty() && shortPrefix.startsWith("__no_short")) return false;
        if (keys.isEmpty()) keys.add("__no_exact_fingerprint__");

        long elapsed = currentElapsed();
        List<AutoTrackFingerprintEntity> stored =
                db.autoTrackFingerprintDao().findForDuplicateCheck(keys, shortPrefix);
        if (stored == null) return false;
        for (AutoTrackFingerprintEntity row : stored) {
            if (row == null) continue;
            if (row.kind == AutoTrackFingerprintEntity.KIND_EXACT) {
                if (isExactAlive(row.recordedAtMillis, row.recordedElapsedMillis, row.bootCount,
                        now, elapsed, currentBoot)) {
                    return true;
                }
            } else if (row.kind == AutoTrackFingerprintEntity.KIND_SHORT
                    && isShortWindowHit(row.recordedAtMillis, row.recordedElapsedMillis, row.bootCount,
                            now, elapsed, currentBoot)
                    && !shortEntryConflictsDigests(row.orderId, row.counterparty, fp)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Persist exact and short fingerprints inside the caller's active Room transaction.
     * This method intentionally does not start/commit a transaction itself.
     */
    @WorkerThread
    public static void recordInDatabase(AppDatabase db, Fingerprint fp,
                                        long now, int transactionId) {
        recordInDatabase(db, fp, now, transactionId, -1);
    }

    @WorkerThread
    public static void recordInDatabase(AppDatabase db, Fingerprint fp,
                                        long now, int transactionId, int bootCount) {
        if (db == null || fp == null || !fp.isUsable()) return;
        List<AutoTrackFingerprintEntity> rows = new ArrayList<>();
        long elapsed = currentElapsed();
        for (String exact : fp.exactKeys) {
            if (exact == null || exact.isEmpty()) continue;
            AutoTrackFingerprintEntity row = new AutoTrackFingerprintEntity();
            row.fingerprintKey = "exact:" + exact;
            row.kind = AutoTrackFingerprintEntity.KIND_EXACT;
            row.recordedAtMillis = now;
            row.recordedElapsedMillis = elapsed;
            row.bootCount = bootCount;
            row.orderId = digestOrderId(fp.orderId);
            row.counterparty = digestCounterparty(fp.counterparty);
            row.transactionId = Math.max(0, transactionId);
            rows.add(row);
        }
        if (fp.shortKey != null && !fp.shortKey.isEmpty()) {
            AutoTrackFingerprintEntity row = new AutoTrackFingerprintEntity();
            row.fingerprintKey = shortFingerprintStorageKey(fp);
            row.kind = AutoTrackFingerprintEntity.KIND_SHORT;
            row.recordedAtMillis = now;
            row.recordedElapsedMillis = elapsed;
            row.bootCount = bootCount;
            row.orderId = digestOrderId(fp.orderId);
            row.counterparty = digestCounterparty(fp.counterparty);
            row.transactionId = Math.max(0, transactionId);
            rows.add(row);
        }
        if (!rows.isEmpty()) {
            db.autoTrackFingerprintDao().upsertAll(rows);
            db.autoTrackFingerprintDao().deleteOlderThan(now - EXACT_TTL_MS);
        }
    }

    /** Compare privacy-preserving metadata digests stored in Room (supports dual-lookup for legacy SHA-256). */
    static String shortFingerprintStorageKey(Fingerprint fp) {
        if (fp == null || fp.shortKey == null || fp.shortKey.isEmpty()) return "";
        String identity = sha256((fp.orderId == null ? "" : fp.orderId)
                + "|" + (fp.counterparty == null ? "" : fp.counterparty));
        return "short:" + fp.shortKey + ":" + identity;
    }

    static boolean shortEntryConflictsDigests(
            String storedOrderDigest, String storedCounterpartyDigest, Fingerprint incoming) {
        if (incoming == null) return false;
        if (storedOrderDigest != null && !storedOrderDigest.isEmpty()
                && incoming.orderId != null && !incoming.orderId.isEmpty()) {
            String expected = storedOrderDigest.startsWith(SHORT_DIGEST_PREFIX)
                    ? digestOrderId(incoming.orderId)
                    : legacyDigestOrderId(incoming.orderId);
            if (!expected.isEmpty() && !storedOrderDigest.equals(expected)) {
                return true;
            }
        }
        if (storedCounterpartyDigest != null && !storedCounterpartyDigest.isEmpty()
                && incoming.counterparty != null && !incoming.counterparty.isEmpty()) {
            String expected = storedCounterpartyDigest.startsWith(SHORT_DIGEST_PREFIX)
                    ? digestCounterparty(incoming.counterparty)
                    : legacyDigestCounterparty(incoming.counterparty);
            if (!expected.isEmpty() && !storedCounterpartyDigest.equals(expected)) {
                return true;
            }
        }
        return false;
    }

    static String digestOrderId(String orderId) {
        String value = normalizeOidForCompare(orderId);
        return value.isEmpty() ? "" : SHORT_DIGEST_PREFIX + hmacSha256("room-order-id|" + value);
    }

    static String digestCounterparty(String counterparty) {
        String value = normalizeText(counterparty);
        return value.isEmpty() ? "" : SHORT_DIGEST_PREFIX + hmacSha256("room-counterparty|" + value);
    }

    private static String legacyDigestOrderId(String orderId) {
        String value = normalizeOidForCompare(orderId);
        return value.isEmpty() ? "" : sha256("order-id|" + value);
    }

    private static String legacyDigestCounterparty(String counterparty) {
        String value = normalizeText(counterparty);
        return value.isEmpty() ? "" : sha256("counterparty|" + value);
    }

    /** 清空指纹库（测试/用户重置自动记账时使用）。 */
    public static void clear(Context ctx) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext();
        final long gen = sClearGeneration.incrementAndGet();
        synchronized (LOCK) {
            appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit().clear().commit();
        }
        try {
            AppDatabase.databaseWriteExecutor.execute(() -> {
                if (sClearGeneration.get() != gen) return;
                try {
                    AppDatabase.getDatabase(appCtx).autoTrackFingerprintDao().deleteAll();
                } catch (Throwable t) {
                    Log.w("TransactionFpStore", "清理 Room 指纹失败", t);
                }
            });
        } catch (Throwable t) {
            Log.w("TransactionFpStore", "调度清理 Room 指纹失败", t);
        }
    }

    // ==================== 内部读写 ====================

    private static volatile int sCachedBootCount = -1;
    private static volatile long sBootCountReadElapsed = -1L;
    private static final long BOOT_COUNT_CACHE_MS = 60_000L;

    /** 读取当前系统开机周期（BOOT_COUNT），供 Room 事务前后传入指纹 API，避免跨重启误判。 */
    public static int readBootCount(Context ctx) {
        return currentBootCount(ctx);
    }

    private static int currentBootCount(Context ctx) {
        if (ctx == null) return -1;
        long nowElapsed = currentElapsed();
        long lastElapsed = sBootCountReadElapsed;
        // 若 BOOT_COUNT 发生变化或系统重启，缓存必须立即失效：直接读取 Settings.Global.BOOT_COUNT，
        // 避免重启后 uptime >= lastElapsed 时返回上一个开机周期的旧值（单次 IPC 仅数十微秒）。
        try {
            int value = Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
            sCachedBootCount = value;
            sBootCountReadElapsed = nowElapsed;
            return value;
        } catch (Throwable ignored) {
            return (lastElapsed >= 0L && nowElapsed >= lastElapsed) ? sCachedBootCount : -1;
        }
    }

    private static long currentElapsed() {
        try {
            return SystemClock.elapsedRealtime();
        } catch (Throwable t) {
            return -1L;
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    private static void putAndCommit(SharedPreferences sp, String key, String value) {
        // apply() 同步更新内存 Map（同进程下一次 getString 立即可见），磁盘写入交给系统单线程队列异步完成，
        // 避免在全局 LOCK 内执行同步 commit() fsync 阻塞主线程与后台线程抢锁。
        sp.edit().putString(key, value).apply();
    }

    /** 旧版指纹（日期级/分钟级时间生成的永久键）不可信：版本升级时整体清空。 */
    private static void ensureVersion(SharedPreferences sp) {
        if (sp.getInt(KEY_VERSION, 0) >= CURRENT_VERSION) return;
        sp.edit().remove(KEY_EXACT).remove(KEY_SHORT)
                .putInt(KEY_VERSION, CURRENT_VERSION).apply();
    }

    // ==================== 可单测（注入 SharedPreferences）核心 ====================

    static boolean isDuplicate(SharedPreferences sp, Fingerprint fp, long now, long elapsed) {
        if (sp == null || fp == null || !fp.isUsable()) return false;
        return isDuplicateLocked(sp, fp, now, elapsed, -1);
    }

    static boolean reserve(SharedPreferences sp, Fingerprint fp, long now, long elapsed) {
        if (sp == null || fp == null || !fp.isUsable()) return true;
        return reserveLocked(sp, fp, now, elapsed, -1, "");
    }

    static void record(SharedPreferences sp, Fingerprint fp, long now, long elapsed) {
        if (sp == null || fp == null || !fp.isUsable()) return;
        recordLocked(sp, fp, now, elapsed, -1);
    }

    static void release(SharedPreferences sp, Fingerprint fp, long now) {
        if (sp == null || fp == null || fp.shortKey.isEmpty()) return;
        String oldShort = sp.getString(KEY_SHORT, "");
        String updated = removeShortEntry(oldShort, fp.shortKey, now);
        if (!updated.equals(oldShort)) putAndCommit(sp, KEY_SHORT, updated);
    }

    static boolean isDuplicateExcludingReservation(SharedPreferences sp, Fingerprint fp,
                                                   long reservedAt, long now, long elapsed) {
        if (sp == null || fp == null || !fp.isUsable()) return false;
        return isDuplicateExcludingReservationLocked(sp, fp, reservedAt, "", now, elapsed, -1);
    }

    private static boolean reserveLocked(SharedPreferences sp, Fingerprint fp,
                                         long now, long elapsed, int bootCount,
                                         String reservationId) {
        if (isDuplicateLocked(sp, fp, now, elapsed, bootCount)) return false;
        if (!fp.shortKey.isEmpty()) {
            String oldShort = sp.getString(KEY_SHORT, "");
            String updatedShort = upsertShort(
                    oldShort, fp, now, elapsed, bootCount, reservationId, MAX_SHORT_ENTRIES);
            if (!updatedShort.equals(oldShort)) {
                putAndCommit(sp, KEY_SHORT, updatedShort);
            }
        }
        return true;
    }

    private static void recordLocked(SharedPreferences sp, Fingerprint fp,
                                     long now, long elapsed, int bootCount) {
        SharedPreferences.Editor editor = null;
        if (fp.hasExact()) {
            String old = sp.getString(KEY_EXACT, "");
            String updated = upsertExactBatch(old, fp.exactKeys, now, elapsed, bootCount, MAX_EXACT_ENTRIES);
            if (!updated.equals(old)) {
                editor = sp.edit();
                editor.putString(KEY_EXACT, updated);
            }
        }
        // 无论有没有精确指纹，都写入短窗口记录，供另一通道「无时间账单」合并。
        if (!fp.shortKey.isEmpty()) {
            String oldShort = sp.getString(KEY_SHORT, "");
            String updatedShort = upsertShort(
                    oldShort, fp, now, elapsed, bootCount, "", MAX_SHORT_ENTRIES);
            if (!updatedShort.equals(oldShort)) {
                if (editor == null) editor = sp.edit();
                editor.putString(KEY_SHORT, updatedShort);
            }
        }
        if (editor != null) editor.apply();
    }

    private static boolean isDuplicateLocked(SharedPreferences sp, Fingerprint fp,
                                             long now, long elapsed, int bootCount) {
        if (fp.hasExact() && containsAnyExact(sp, fp.exactKeys, now, elapsed, bootCount)) {
            return true;
        }
        return containsShort(sp.getString(KEY_SHORT, ""), fp, now, elapsed, bootCount);
    }

    private static boolean isDuplicateExcludingReservationLocked(SharedPreferences sp, Fingerprint fp,
                                                                  long reservedAt,
                                                                  String reservationId,
                                                                  long now, long elapsed,
                                                                  int bootCount) {
        if (fp.hasExact() && containsAnyExact(sp, fp.exactKeys, now, elapsed, bootCount)) {
            return true;
        }
        return containsShortExcept(
                sp.getString(KEY_SHORT, ""), fp, now, reservedAt, reservationId, elapsed, bootCount);
    }

    private static boolean containsAnyExact(SharedPreferences sp, List<String> keys,
                                            long now, long elapsedNow, int bootCount) {
        String raw = sp.getString(KEY_EXACT, "");
        ExactIndexCache cache = getExactCache(sp, raw);
        for (String key : keys) {
            ExactEntry e = cache.entries.get(key);
            if (e != null && isExactAlive(e.wallTs, e.elapsedTs, e.bootCount,
                    now, elapsedNow, bootCount)) {
                return true;
            }
        }
        return false;
    }

    private static ExactIndexCache getExactCache(SharedPreferences sp, String raw) {
        String safeRaw = raw == null ? "" : raw;
        synchronized (EXACT_CACHE) {
            ExactIndexCache existing = EXACT_CACHE.get(sp);
            if (existing != null && safeRaw.equals(existing.rawSnapshot)) {
                return existing;
            }
            ExactIndexCache rebuilt = new ExactIndexCache(safeRaw);
            for (String line : splitEntries(safeRaw)) {
                ExactEntry e = parseExact(line);
                if (!e.key.isEmpty() && !rebuilt.entries.containsKey(e.key)) {
                    rebuilt.entries.put(e.key, e);
                }
            }
            EXACT_CACHE.put(sp, rebuilt);
            return rebuilt;
        }
    }

    // ==================== 条目格式 ====================
    // 精确键条目：key|wallTs|elapsedTs[|bootCount]
    // 短窗口条目：key|wallTs|orderId|counterpartyDigest|elapsedTs[|bootCount|reservationId]

    private static final class ExactEntry {
        String key = "";
        long wallTs = 0L;
        long elapsedTs = -1L;
        int bootCount = -1;
    }

    private static final class ShortEntry {
        String key = "";
        long wallTs = 0L;
        String orderId = "";
        String counterparty = "";
        long elapsedTs = -1L;
        int bootCount = -1;
        String reservationId = "";
    }

    private static ExactEntry parseExact(String line) {
        ExactEntry e = new ExactEntry();
        String[] parts = line.split("\\|", 4);
        e.key = parts[0];
        if (parts.length > 1) {
            try {
                e.wallTs = Long.parseLong(parts[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        if (parts.length > 2) {
            try {
                e.elapsedTs = Long.parseLong(parts[2]);
            } catch (NumberFormatException ignored) {
            }
        }
        if (parts.length > 3) {
            try {
                e.bootCount = Integer.parseInt(parts[3]);
            } catch (NumberFormatException ignored) {
            }
        }
        return e;
    }

    private static ShortEntry parseShort(String line) {
        ShortEntry e = new ShortEntry();
        String[] parts = line.split("\\|", 7);
        e.key = parts[0];
        if (parts.length > 1) {
            try {
                e.wallTs = Long.parseLong(parts[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        if (parts.length > 2) e.orderId = parts[2];
        if (parts.length > 3) e.counterparty = parts[3];
        if (parts.length > 4) {
            try {
                e.elapsedTs = Long.parseLong(parts[4]);
            } catch (NumberFormatException ignored) {
            }
        }
        if (parts.length > 5) {
            try {
                e.bootCount = Integer.parseInt(parts[5]);
            } catch (NumberFormatException ignored) {
            }
        }
        if (parts.length > 6) e.reservationId = parts[6];
        return e;
    }

    private static String encodeShortLine(String key, long now, long elapsed, int bootCount,
                                          String reservationId,
                                          String orderId, String counterparty) {
        String oid = encodeShortOrderId(orderId);
        String cp = encodeShortCounterparty(counterparty);
        String base = key + "|" + now + "|" + oid + "|" + cp + "|" + elapsed;
        if (bootCount >= 0 || (reservationId != null && !reservationId.isEmpty())) {
            String rid = reservationId == null ? "" : reservationId.replace("|", "").replace("\n", "");
            return base + "|" + bootCount + "|" + rid;
        }
        return base;
    }

    private static String encodeShortOrderId(String orderId) {
        String oid = normalizeOidForCompare(orderId);
        if (oid.isEmpty()) return "";
        if (oid.length() > MAX_SHORT_ORDER_ID_LEN) oid = oid.substring(0, MAX_SHORT_ORDER_ID_LEN);
        return SHORT_DIGEST_PREFIX + hmacSha256("oid|" + oid);
    }

    private static String encodeShortCounterparty(String counterparty) {
        String cp = normalizeText(counterparty);
        if (cp.isEmpty()) return "";
        if (cp.length() > MAX_SHORT_COUNTERPARTY_LEN) cp = cp.substring(0, MAX_SHORT_COUNTERPARTY_LEN);
        return SHORT_DIGEST_PREFIX + hmacSha256("cp|" + cp);
    }

    private static String hmacSha256(String input) {
        try {
            SecretKey key = getShortHmacKey();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            byte[] digest = mac.doFinal((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Throwable ignored) {
            return fallbackHmac(input);
        }
    }

    private static SecretKey getShortHmacKey() {
        SecretKey cached = sShortHmacKey;
        if (cached != null) return cached;
        synchronized (TransactionFingerprintStore.class) {
            if (sShortHmacKey != null) return sShortHmacKey;
            try {
                KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
                keyStore.load(null);
                if (keyStore.containsAlias(KEY_SHORT_HMAC_ALIAS)) {
                    KeyStore.Entry entry = keyStore.getEntry(KEY_SHORT_HMAC_ALIAS, null);
                    if (entry instanceof KeyStore.SecretKeyEntry) {
                        sShortHmacKey = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
                        return sShortHmacKey;
                    }
                }
                KeyGenerator keyGenerator = KeyGenerator.getInstance(
                        android.security.keystore.KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
                        "AndroidKeyStore");
                keyGenerator.init(new android.security.keystore.KeyGenParameterSpec.Builder(
                        KEY_SHORT_HMAC_ALIAS,
                        android.security.keystore.KeyProperties.PURPOSE_SIGN)
                        .build());
                sShortHmacKey = keyGenerator.generateKey();
                return sShortHmacKey;
            } catch (Throwable ignored) {
                return getFallbackHmacKey();
            }
        }
    }

    private static SecretKey getFallbackHmacKey() {
        SecretKey fallback = sFallbackHmacKey;
        if (fallback != null) return fallback;
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        fallback = new SecretKeySpec(bytes, "HmacSHA256");
        sFallbackHmacKey = fallback;
        return fallback;
    }

    private static String fallbackHmac(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(getFallbackHmacKey());
            byte[] digest = mac.doFinal((input == null ? "" : input).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (Throwable ignored) {
            return fallbackHash(input);
        }
    }

    private static boolean containsShort(String raw, Fingerprint fp, long now, long elapsedNow,
                                         int bootCount) {
        if (fp == null || fp.shortKey.isEmpty()) return false;
        for (String line : splitEntries(raw)) {
            ShortEntry e = parseShort(line);
            if (!fp.shortKey.equals(e.key)) continue;
            if (shortEntryConflicts(e.orderId, e.counterparty, fp)) continue;
            if (isShortWindowHit(e.wallTs, e.elapsedTs, e.bootCount, now, elapsedNow, bootCount)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsShortExcept(String raw, Fingerprint fp, long now,
                                               long exceptTs, String exceptToken,
                                               long elapsedNow, int bootCount) {
        if (fp == null || fp.shortKey.isEmpty()) return false;
        for (String line : splitEntries(raw)) {
            ShortEntry e = parseShort(line);
            if (!fp.shortKey.equals(e.key)) continue;
            if (exceptToken != null && !exceptToken.isEmpty()
                    && exceptToken.equals(e.reservationId)) continue;
            if (exceptTs > 0L && e.wallTs == exceptTs) continue; // 兼容旧调用方按时间戳排除自占位
            if (shortEntryConflicts(e.orderId, e.counterparty, fp)) continue;
            if (isShortWindowHit(e.wallTs, e.elapsedTs, e.bootCount, now, elapsedNow, bootCount)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> splitEntries(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        int start = 0;
        int len = raw.length();
        while (start < len) {
            int end = raw.indexOf('\n', start);
            if (end < 0) end = len;
            if (end > start) {
                String line = raw.substring(start, end).trim();
                if (!line.isEmpty()) out.add(line);
            }
            start = end + 1;
        }
        return out;
    }

    private static String removeShortEntryByToken(String raw, String key, String reservationId) {
        List<String> entries = splitEntries(raw);
        StringBuilder sb = new StringBuilder();
        boolean removed = false;
        for (String line : entries) {
            ShortEntry e = parseShort(line);
            if (!removed && key.equals(e.key) && reservationId.equals(e.reservationId)) {
                removed = true;
                continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }

    private static String removeShortEntry(String raw, String key, long now) {
        List<String> entries = splitEntries(raw);
        StringBuilder sb = new StringBuilder();
        boolean removed = false;
        for (String line : entries) {
            ShortEntry e = parseShort(line);
            if (!removed && key.equals(e.key) && e.wallTs == now) {
                removed = true; // 只释放本次占位
                continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }

    /**
     * 批量写入精确指纹记录，单次解析与序列化；仍存活的同 key 保留原时间戳，已过期则刷新。
     */
    private static String upsertExactBatch(String raw, List<String> keys, long now, long elapsed,
                                           int bootCount, int maxEntries) {
        List<String> entries = splitEntries(raw);
        LinkedHashMap<String, String> existingAlive = new LinkedHashMap<>();
        for (String line : entries) {
            ExactEntry e = parseExact(line);
            if (e.key.isEmpty()) continue;
            if (e.wallTs > 0L && !isExactAlive(e.wallTs, e.elapsedTs, e.bootCount,
                    now, elapsed, bootCount)) {
                continue;
            }
            if (!existingAlive.containsKey(e.key)) {
                existingAlive.put(e.key, line);
            }
        }
        boolean changed = false;
        LinkedHashMap<String, String> merged = new LinkedHashMap<>();
        for (String key : keys) {
            if (key == null || key.isEmpty()) continue;
            if (existingAlive.containsKey(key) || merged.containsKey(key)) continue;
            StringBuilder line = new StringBuilder(key.length() + 40)
                    .append(key).append('|').append(now).append('|').append(elapsed);
            if (bootCount >= 0) line.append('|').append(bootCount);
            merged.put(key, line.toString());
            changed = true;
        }
        if (!changed) return raw;
        StringBuilder sb = new StringBuilder(Math.max(raw.length(), 128));
        int kept = 0;
        for (String line : merged.values()) {
            if (kept >= maxEntries) break;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
            kept++;
        }
        for (Map.Entry<String, String> e : existingAlive.entrySet()) {
            if (kept >= maxEntries) break;
            if (merged.containsKey(e.getKey())) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.getValue());
            kept++;
        }
        return sb.toString();
    }

    /**
     * 写入一条短窗口记录。同一交易身份（key + 订单号 + 交易对方）覆盖旧时间戳，
     * 不同身份（同额连刷的不同单号/商户）各自保留，供冲突否决时区分。
     */
    private static String upsertShort(String raw, Fingerprint fp, long now, long elapsed,
                                      int bootCount, String reservationId, int maxEntries) {
        List<String> entries = splitEntries(raw);
        String newLine = encodeShortLine(
                fp.shortKey, now, elapsed, bootCount, reservationId,
                fp.orderId, fp.counterparty);
        StringBuilder sb = new StringBuilder();
        sb.append(newLine);
        int kept = 0;
        for (String line : entries) {
            ShortEntry e = parseShort(line);
            if (e.wallTs > 0L && !isShortWindowHit(e.wallTs, e.elapsedTs, e.bootCount,
                    now, elapsed, bootCount)) {
                continue; // 清理已超过短窗口 TTL 的历史条目，减少敏感摘要留存
            }
            if (sameShortIdentity(e, fp)) continue; // 同一交易身份：用最新记录覆盖
            if (kept < maxEntries - 1) {
                sb.append('\n').append(line);
                kept++;
            }
        }
        return sb.toString();
    }

    private static boolean sameShortIdentity(ShortEntry e, Fingerprint fp) {
        if (!fp.shortKey.equals(e.key)) return false;
        boolean orderMatch;
        if (e.orderId != null && e.orderId.startsWith(SHORT_DIGEST_PREFIX)) {
            orderMatch = e.orderId.equals(encodeShortOrderId(fp.orderId));
        } else {
            orderMatch = normalizeOidForCompare(e.orderId).equals(normalizeOidForCompare(fp.orderId));
        }
        if (!orderMatch) return false;
        if (e.counterparty != null && e.counterparty.startsWith(SHORT_DIGEST_PREFIX)) {
            return e.counterparty.equals(encodeShortCounterparty(fp.counterparty));
        }
        return (e.counterparty == null ? "" : e.counterparty)
                .equals(fp.counterparty == null ? "" : fp.counterparty);
    }

    private static String normalizeOidForCompare(String oid) {
        return oid == null ? "" : oid.trim().toLowerCase(Locale.ROOT);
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
            // 理论上不会发生；退化为 128 位 FNV-1a 双哈希，避免 32 位 hashCode 的碰撞隐患
            return fallbackHash(input);
        }
    }

    private static String fallbackHash(String input) {
        String s = input == null ? "" : input;
        long h1 = 0xcbf29ce484222325L;
        long h2 = 0x84222325cbf29ce4L;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            h1 ^= (c & 0xff);
            h1 *= 0x100000001b3L;
            h1 ^= (c >>> 8);
            h1 *= 0x100000001b3L;
            h2 ^= ((c * 31 + 7) & 0xff);
            h2 *= 0x100000001b3L;
            h2 ^= ((c >>> 5) + 1);
            h2 *= 0x100000001b3L;
        }
        return String.format(Locale.ROOT, "%016x%016x", h1, h2);
    }
}