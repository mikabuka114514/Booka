package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * 银行短信解析与过滤。
 *
 * <p>规则依据：附件2 base2_report.md R9/R10/R11/R26（短信通道为官方文档明确说明的功能），
 * 以及附件1 base1_report.md 的金额/时间/商户正则（短信文本与页面文本共用同一套提取规则）。</p>
 *
 * <p><b>重要说明</b>：附件2 的业务 dex 被百度加固加密，静态脱壳失败，
 * 「银行短信规则」的精确正则未获取（见 base2_report.md 第四节）。
 * 因此本类只实现文档明确说明的部分（入口、过滤、字段方向），
 * 精确的银行短信匹配模式见 {@link #isBankSms(Context, String)}。</p>
 */
public final class SmsBillParser {

    /** 过滤关键字存储（用户自定义）。出处：附件2 R9「内容含配置关键字则不触发识别与通知」。 */
    private static final String PREF_NAME = "auto_track_sms_prefs";
    private static final String KEY_FILTER_WORDS = "sms_filter_words";
    private static final String KEY_ENABLE = "sms_enable";
    private static final String KEY_DELIVERY_MODE = "sms_delivery_mode";
    /** 剪贴板短信自动识别开关（独立于需短信权限的广播通道，默认关闭）。 */
    private static final String KEY_CLIPBOARD_ENABLE = "clipboard_sms_enable";
    /** 最近一次已处理的剪贴板文本指纹，避免回到应用时重复弹窗。 */
    private static final String KEY_CLIPBOARD_LAST_FINGERPRINT = "clipboard_sms_last_fingerprint";
    private static final int MAX_SMS_LENGTH = 2000;

    /** 识别到银行/支付动账短信后：通知栏提示「点击核对入账」（默认，不打断当前操作）。 */
    public static final int DELIVERY_NOTIFICATION = 0;
    /** 识别到银行/支付动账短信后：直接弹出记账确认窗。 */
    public static final int DELIVERY_POPUP = 1;
    /** 识别到银行/支付动账短信后：以高优先级弹出式通知（横幅）提示核对。 */
    public static final int DELIVERY_HEADS_UP = 2;
    /** 识别到银行/支付动账短信后：以实况通知（小米超级岛等）提示核对，不支持时退回弹出式通知。 */
    public static final int DELIVERY_LIVE = 3;

    private static final Object FILTER_LOCK = new Object();
    private static final WeakHashMap<SharedPreferences, Set<String>> FILTER_CACHE = new WeakHashMap<>();

    private SmsBillParser() {
    }

    /** 短信通道开关，默认关闭（需用户主动授予短信权限）。 */
    public static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLE, false);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLE, enabled).apply();
    }

    /**
     * 短信核对方式：默认通知栏提示，可切换为弹出式通知、实况通知或直接弹窗核对。
     */
    public static int getDeliveryMode(Context ctx) {
        if (ctx == null) return DELIVERY_NOTIFICATION;
        int mode = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_DELIVERY_MODE, DELIVERY_NOTIFICATION);
        return normalizeDeliveryMode(mode);
    }

    public static void setDeliveryMode(Context ctx, int mode) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putInt(KEY_DELIVERY_MODE, normalizeDeliveryMode(mode)).apply();
    }

    /** 剪贴板短信自动识别开关：默认关闭，无需短信权限。 */
    public static boolean isClipboardIntakeEnabled(Context ctx) {
        if (ctx == null) return false;
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_CLIPBOARD_ENABLE, false);
    }

    public static void setClipboardIntakeEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_CLIPBOARD_ENABLE, enabled).apply();
    }

    public static String getClipboardLastFingerprint(Context ctx) {
        if (ctx == null) return "";
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CLIPBOARD_LAST_FINGERPRINT, "");
    }

    public static void setClipboardLastFingerprint(Context ctx, String fingerprint) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_CLIPBOARD_LAST_FINGERPRINT,
                        fingerprint == null ? "" : fingerprint).apply();
    }

    /** 非法/历史值统一回落到通知栏核对，保证升级后行为不变。 */
    public static int normalizeDeliveryMode(int mode) {
        if (mode == DELIVERY_POPUP || mode == DELIVERY_HEADS_UP || mode == DELIVERY_LIVE) return mode;
        return DELIVERY_NOTIFICATION;
    }

    /** 是否可以走通知（含弹出式与实况通知）而非直接弹窗。 */
    public static boolean isNotificationDelivery(int mode) {
        return normalizeDeliveryMode(mode) != DELIVERY_POPUP;
    }

    /** 用户自定义过滤关键字（带内存缓存与只读副本）。出处：附件2 R9「短信过滤」。 */
    public static Set<String> getFilterWords(Context ctx) {
        if (ctx == null) return new HashSet<>();
        SharedPreferences p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        synchronized (FILTER_LOCK) {
            Set<String> cached = FILTER_CACHE.get(p);
            if (cached != null) return new HashSet<>(cached);
            Set<String> raw = p.getStringSet(KEY_FILTER_WORDS, null);
            Set<String> copy = new HashSet<>();
            if (raw != null) {
                for (String w : raw) {
                    if (w != null && !w.isEmpty()) copy.add(w);
                }
            }
            Set<String> immutable = Collections.unmodifiableSet(copy);
            FILTER_CACHE.put(p, immutable);
            return new HashSet<>(immutable);
        }
    }

    public static void setFilterWords(Context ctx, Set<String> words) {
        if (ctx == null) return;
        Set<String> copy = new HashSet<>();
        if (words != null) {
            for (String w : words) {
                if (w != null && !w.isEmpty()) copy.add(w);
            }
        }
        SharedPreferences p = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        synchronized (FILTER_LOCK) {
            FILTER_CACHE.put(p, Collections.unmodifiableSet(new HashSet<>(copy)));
            p.edit().putStringSet(KEY_FILTER_WORDS, copy).apply();
        }
    }

    /**
     * 是否命中用户配置的过滤关键字或超长（命中则不识别、不通知）。
     * 出处：附件2 R9。
     */
    public static boolean isFiltered(Context ctx, String body) {
        if (body == null || body.isEmpty() || body.length() > MAX_SMS_LENGTH) return true;
        for (String w : getFilterWords(ctx)) {
            if (w != null && !w.isEmpty() && body.contains(w)) return true;
        }
        return false;
    }

    /**
     * 是否为可识别的银行/支付短信。
     *
     * <p>已改用真实规则引擎：{@link SmsRuleEngine} 加载的 921 条规则
     * （877 解析 + 44 过滤），覆盖 204 家银行/机构。
     * 命中解析规则返回 true；命中过滤规则、用户过滤词或敏感词返回 false。</p>
     */
    public static boolean isBankSms(Context ctx, String body) {
        if (isFiltered(ctx, body)) return false;
        if (SensitivePageGuard.detectSensitiveText(Collections.singletonList(body)) != null) return false;
        SmsRuleEngine.Match m = SmsRuleEngine.match(ctx, body);
        return m != null && !m.isFilter && m.amount > 0
                && !isRejectedRealtimeStatus(TransactionStatusResolver.resolve(body));
    }

    /**
     * 解析短信为账单。
     *
     * <p>使用真实规则引擎 {@link SmsRuleEngine}：
     * 模板匹配 → 按字段码提取金额/时间/账户/商户 → 方向取规则表 {@code d} 字段。</p>
     *
     * <p>规则出处：附件2 base2_report.md 第三节（921 条规则，解密自 {@code assets/s}）。</p>
     *
     * @return 解析结果；命中过滤规则或无匹配时返回无效结果（{@code isValid()==false}）
     */
    public static NormalizedTransaction parseNormalized(Context ctx, String body) {
        ParsedBill bill = parse(ctx, body);
        if (!bill.isValid()) return null;
        return NormalizedTransactionAdapter.fromParsedBill(
                bill, "SMS", "sms", "银行短信", System.currentTimeMillis());
    }

    public static ParsedBill parse(Context ctx, String body) {
        ParsedBill bill = new ParsedBill();
        bill.rawText = body != null ? body : "";
        if (isFiltered(ctx, body)) return bill;
        if (SensitivePageGuard.detectSensitiveText(Collections.singletonList(body)) != null) {
            return bill;
        }

        SmsRuleEngine.Match m = SmsRuleEngine.match(ctx, body);
        if (m == null || m.isFilter) {
            // 未命中规则或命中营销过滤规则：不记账
            return bill;
        }
        return toParsedBill(body, m);
    }

    /** 纯字段映射，便于对银行名称/商户/付款账户的语义隔离进行 JVM 回归测试。 */
    static ParsedBill toParsedBill(String body, SmsRuleEngine.Match m) {
        ParsedBill bill = new ParsedBill();
        bill.rawText = body != null ? body : "";
        if (m == null || m.isFilter
                || isRejectedRealtimeStatus(TransactionStatusResolver.resolve(body))) {
            return bill;
        }

        bill.amount = m.amount;
        // 方向：规则表 d 字段（0支出/1收入/2转账/3其他），需归一化到 Transaction.type 的取值域
        bill.type = normalizeDirection(m.direction);
        if (bill.type < 0) {
            // 未知/其他方向：优先用短信正文方向词兜底；仍无法判定则保持 -1（isValid()=false，不落库）
            bill.type = inferDirectionFromText(body);
        }
        String bankName = m.rule != null && m.rule.bank != null ? m.rule.bank.trim() : "";
        bill.sourceInstitutionName = bankName;
        String merchant = m.merchant == null ? "" : m.merchant.trim();
        if (!merchant.isEmpty() && (merchant.equalsIgnoreCase(bankName)
                || MerchantNameFilter.isChannelName(merchant))) {
            merchant = "";
        }
        bill.merchant = MerchantNameFilter.sanitize(merchant);
        bill.time = m.time;
        bill.timePrecision = m.timePrecision;
        String account = m.account == null ? "" : m.account.trim();
        bill.account = account.equalsIgnoreCase(bankName) ? "" : account;
        return bill;
    }

    private static boolean isRejectedRealtimeStatus(NormalizedTransaction.Status status) {
        return status == NormalizedTransaction.Status.PENDING
                || status == NormalizedTransaction.Status.PROCESSING
                || status == NormalizedTransaction.Status.FAILED
                || status == NormalizedTransaction.Status.CANCELLED
                || status == NormalizedTransaction.Status.REFUND_PENDING;
    }

    /**
     * 方向归一化。
     *
     * <p>规则表的 {@code d} 取值域是 0/1/2/3（支出/收入/转账/其他），
     * 而 {@code Transaction.type} 只有 0支出 / 1收入 / 2转账 三个合法值；
     * 未知或 {@code d=3} 返回 {@code -1}，交由 {@link #inferDirectionFromText(String)} 根据正文方向词兜底。</p>
     *
     * @param d 规则表方向码
     * @return 合法的 Transaction.type（0/1/2），未知返回 -1
     */
    private static int normalizeDirection(int d) {
        switch (d) {
            case 0:
                return 0; // 支出
            case 1:
                return 1; // 收入
            case 2:
                return 2; // 转账
            default:
                return -1; // 未知/其他：由正文方向词兜底，不再盲目归入转账或支出
        }
    }

    /** 未知方向短信的正文方向词兜底；仍无法判定返回 -1。 */
    private static int inferDirectionFromText(String body) {
        if (body == null || body.isEmpty()) return -1;
        String[] incomeWords = {"收入", "转入", "存入", "到账", "入账", "收款", "工资", "利息", "退款"};
        String[] expenseWords = {"支出", "消费", "扣款", "转出", "支付", "取现", "缴费", "还款"};
        boolean income = false, expense = false;
        for (String w : incomeWords) {
            if (body.contains(w)) { income = true; break; }
        }
        for (String w : expenseWords) {
            if (body.contains(w)) { expense = true; break; }
        }
        if (income && !expense) return 1;
        if (expense && !income) return 0;
        return -1;
    }
}
