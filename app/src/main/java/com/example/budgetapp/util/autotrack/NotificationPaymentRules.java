package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.RecognitionRulePack;

import java.util.Calendar;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 支付通知与账单规则兜底解析器（提取自 ColorOS {@code notification_rule_configs.xml}、
 * {@code webview_rule_configs.xml} 与 {@code fm_rule.db}）。
 *
 * <p>同时承载纯内存的「无障碍确认窗 ↔ 通知 3s 延迟协同」状态，仅在确认弹窗层减少双弹窗，
 * 绝不在数据库事务内做模糊合并。</p>
 */
public final class NotificationPaymentRules {

    /** 支付宝/云闪付无商户通用通知等待完整页面采集的延迟（毫秒）。 */
    public static final long DELAY_WAIT_MS = 3_000L;
    /** 无障碍确认窗弹出后抑制同通道同额同方向裸通知的窗口（毫秒）。 */
    public static final long A11Y_SUPPRESS_NOTIFY_WINDOW_MS = 6_000L;
    /** 支付钱包通知派发后，抑制同金额且文本明确提及同渠道的银行动账通知窗口（毫秒）。 */
    public static final long CHANNEL_NOTIFY_SUPPRESS_BANK_WINDOW_MS = 30_000L;
    private static final int MAX_RECENT_CONFIRMS = 32;

    // 支付宝通知规则
    private static final Pattern ALIPAY_PRECONDITION =
            Pattern.compile("^(?:交易提醒|退款提醒|收款通知|你已成功收款.*)$");
    private static final Pattern ALIPAY_AMOUNT_ONE =
            Pattern.compile("(?:一笔|收款|向你付款)\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s*元");
    private static final Pattern ALIPAY_RECIPIENT =
            Pattern.compile("在([^有\\r\\n]{1,40})有");

    // 云闪付通知规则
    private static final Pattern UNIONPAY_AMOUNT =
            Pattern.compile("(?:消费|退款|入账|转账)\\s*([0-9]+(?:\\.[0-9]{1,2})?)\\s*元");
    private static final Pattern UNIONPAY_CARD =
            Pattern.compile("(尾号为\\d{4}的银行卡)");
    private static final Pattern UNIONPAY_TIME =
            Pattern.compile("于(\\d{1,2})日(\\d{1,2})时(\\d{1,2})分");

    // 规则清洗与分类正则（来源：ColorOS 真实云端规则）
    private static final String[] INTERNAL_TRANSFER_NOISE = {
            "转账收款到余额宝",
            "余额宝-单次转入",
            "余额宝-自动转入",
            "余额宝-转出到银行卡",
            "余额宝-转出到余额",
            "余额充值",
            "实时提现"
    };
    private static final Pattern IGNORED_RECIPIENT =
            Pattern.compile("^花呗\\s*[|｜]\\s*信用购$");
    private static final Pattern BALANCE_SUFFIX =
            Pattern.compile("(经营账户付款|余额宝|账户余额)\\s*[￥¥]?\\s*\\d+(?:\\.\\d{1,2})?");
    private static final Pattern MASKED_PERSONAL_RECIPIENT =
            Pattern.compile("^(\\*.{1,3}|订单金额)$");
    private static final Pattern TRANSFER_RECIPIENT_HINT =
            Pattern.compile(".*(-聚会|支付宝红包).*");
    private static final Pattern TRANSFER_PRODUCT_HINT =
            Pattern.compile(".*(收钱码收款|经营码交易).*");
    private static final Pattern PDD_PAY_METHOD =
            Pattern.compile("当前支付方式为(.+?)(?=\\s|$)|使用(.+?)，更换.*");

    /** 纯内存协同记录：保存登记时间、来源包名以及是否为支付渠道键命中。 */
    public static final class CoordinationHit {
        public final long seenMs;
        public final String originPackage;
        public final boolean viaChannel;

        CoordinationHit(long seenMs, String originPackage, boolean viaChannel) {
            this.seenMs = seenMs;
            this.originPackage = originPackage;
            this.viaChannel = viaChannel;
        }
    }

    private static final class ChannelNotifyEntry {
        final long seenMs;
        final String originPackage;
        final int txType;
        final boolean isRefund;

        ChannelNotifyEntry(long seenMs, String originPackage, int txType, boolean isRefund) {
            this.seenMs = seenMs;
            this.originPackage = originPackage;
            this.txType = txType;
            this.isRefund = isRefund;
        }
    }

    private static final Map<String, CoordinationHit> RECENT_NON_NOTIFY_CONFIRMS =
            new LinkedHashMap<String, CoordinationHit>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CoordinationHit> eldest) {
                    return size() > MAX_RECENT_CONFIRMS;
                }
            };

    private static final Map<String, ChannelNotifyEntry> RECENT_CHANNEL_NOTIFY_CONFIRMS =
            new LinkedHashMap<String, ChannelNotifyEntry>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, ChannelNotifyEntry> eldest) {
                    return size() > MAX_RECENT_CONFIRMS;
                }
            };

    private NotificationPaymentRules() {
    }

    /** 兜底方向判定；返回 0=支出，1=收入，-1=未命中。 */
    public static int detectDirection(String pkg, String title, String body) {
        String safeTitle = title == null ? "" : title.trim();
        String safeBody = body == null ? "" : body.trim();
        String combined = (safeTitle + "\n" + safeBody).trim();

        if (RecognitionRulePack.PKG_ALIPAY.equals(pkg)) {
            if (!ALIPAY_PRECONDITION.matcher(safeTitle).matches()) return -1;
            if (containsAny(combined, "收款", "退款", "向你付款")) return 1;
            if (containsAny(combined, "支出", "支付")) return 0;
            return -1;
        }
        if (RecognitionRulePack.PKG_UNIONPAY.equals(pkg)
                || ChannelRegistry.PKG_UNIONPAY_TSM.equals(pkg)) {
            boolean unionPayHit = safeTitle.startsWith("支付助手")
                    || safeTitle.equals("付款成功")
                    || safeTitle.equals("入账成功")
                    || safeTitle.equals("入账通知")
                    || safeTitle.equals("退款受理");
            if (!unionPayHit) return -1;
            // 退款受理尚未完成到账，保守放行给上层拦截
            if (safeTitle.equals("退款受理")) return -1;
            if (containsAny(combined, "退款", "入账", "转账")) return 1;
            if (containsAny(combined, "付款", "消费")) return 0;
            return -1;
        }
        return -1;
    }

    /** 兜底金额提取（单位：元）；无效或未命中返回 0。 */
    public static double extractAmount(String pkg, String title, String body) {
        String combined = ((title == null ? "" : title) + "\n" + (body == null ? "" : body)).trim();
        Matcher m = null;
        if (RecognitionRulePack.PKG_ALIPAY.equals(pkg)) {
            m = ALIPAY_AMOUNT_ONE.matcher(combined);
        } else if (RecognitionRulePack.PKG_UNIONPAY.equals(pkg)
                || ChannelRegistry.PKG_UNIONPAY_TSM.equals(pkg)) {
            m = UNIONPAY_AMOUNT.matcher(combined);
        }
        if (m == null || !m.find()) return 0d;
        try {
            double v = Double.parseDouble(m.group(1));
            return Double.isFinite(v) && v > 0d ? v : 0d;
        } catch (Throwable ignored) {
            return 0d;
        }
    }

    /** 兜底商户名提取（仅支付宝「在 XX 有...」句式）。 */
    public static String extractMerchant(String pkg, String title, String body) {
        if (!RecognitionRulePack.PKG_ALIPAY.equals(pkg)) return "";
        String safeBody = body == null ? "" : body.trim();
        Matcher m = ALIPAY_RECIPIENT.matcher(safeBody);
        if (!m.find()) return "";
        String candidate = m.group(1) == null ? "" : m.group(1).trim();
        if (isIgnoredRecipient(candidate)) return "";
        return MerchantNameFilter.sanitize(candidate);
    }

    /** 兜底支付方式提取（云闪付「尾号为 XXXX 的银行卡」）。 */
    public static String extractPaymentMethod(String pkg, String title, String body) {
        if (!RecognitionRulePack.PKG_UNIONPAY.equals(pkg)
                && !ChannelRegistry.PKG_UNIONPAY_TSM.equals(pkg)) return "";
        String combined = ((title == null ? "" : title) + "\n" + (body == null ? "" : body)).trim();
        Matcher m = UNIONPAY_CARD.matcher(combined);
        return m.find() ? m.group(1) : "";
    }

    /** 兜底时间提取（云闪付「于 DD日HH时MM分」）；含跨月回滚保护。 */
    public static long extractTimeMs(String pkg, String title, String body, long referenceNowMs) {
        if (!RecognitionRulePack.PKG_UNIONPAY.equals(pkg)
                && !ChannelRegistry.PKG_UNIONPAY_TSM.equals(pkg)) return 0L;
        String combined = ((title == null ? "" : title) + "\n" + (body == null ? "" : body)).trim();
        Matcher m = UNIONPAY_TIME.matcher(combined);
        if (!m.find()) return 0L;
        try {
            int day = Integer.parseInt(m.group(1));
            int hour = Integer.parseInt(m.group(2));
            int minute = Integer.parseInt(m.group(3));
            if (day < 1 || day > 31 || hour < 0 || hour > 23 || minute < 0 || minute > 59) return 0L;
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(referenceNowMs);
            cal.set(Calendar.DAY_OF_MONTH, day);
            cal.set(Calendar.HOUR_OF_DAY, hour);
            cal.set(Calendar.MINUTE, minute);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            if (cal.getTimeInMillis() > referenceNowMs + 86_400_000L) {
                cal.add(Calendar.MONTH, -1);
            }
            return cal.getTimeInMillis();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    // ==================== 规则清洗与分类助手 ====================

    /** 余额宝内部转入/转出、余额充值、实时提现等资金搬砖噪音，避免误记收支。 */
    public static boolean isInternalBalanceTransfer(String text) {
        if (text == null || text.isEmpty()) return false;
        return containsAny(text, INTERNAL_TRANSFER_NOISE);
    }

    /** 是否为不应作为本人账户的付款方式占位词。 */
    public static boolean isIgnoredPaymentInstrument(String raw) {
        if (raw == null) return false;
        return raw.trim().contains("他人代付账户");
    }

    /** 剥离「余额宝 123.45 / 经营账户付款￥8.50 / 账户余额 50.00」后缀的实时余额数字。 */
    public static String stripBalanceSuffix(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return BALANCE_SUFFIX.matcher(raw.trim()).replaceAll("$1").trim();
    }

    /** 是否为支付宝「花呗|信用购」等非真实商户标题。 */
    public static boolean isIgnoredRecipient(String recipient) {
        if (recipient == null) return false;
        return IGNORED_RECIPIENT.matcher(recipient.trim()).matches();
    }

    /** 是否为无信息量的占位备注。 */
    public static boolean isMeaninglessRemark(String remark) {
        if (remark == null) return false;
        String s = remark.trim();
        return s.equals("发普通红包") || s.equals("收款账单") || s.equals("备注") || s.equals("转账");
    }

    /** 按 ColorOS 规则综合判定是否倾向归类为「转账」。 */
    public static boolean shouldClassifyAsTransfer(String status,
                                                   String recipient,
                                                   String productDesc,
                                                   String transRemark) {
        if (status != null && (status.contains("转账成功") || status.contains("到账成功"))) {
            return true;
        }
        if (recipient != null) {
            String r = recipient.trim();
            if (MASKED_PERSONAL_RECIPIENT.matcher(r).matches()
                    || TRANSFER_RECIPIENT_HINT.matcher(r).matches()) {
                return true;
            }
        }
        if (productDesc != null && TRANSFER_PRODUCT_HINT.matcher(productDesc.trim()).matches()) {
            return true;
        }
        return transRemark != null && !transRemark.trim().isEmpty() && !isMeaninglessRemark(transRemark);
    }

    /** 收益发放 / 领取存入余额，按收入语义处理。 */
    public static boolean isYieldOrClaimIncome(String status, String productDesc) {
        if (status != null && status.contains("领取成功，已存入余额")) return true;
        return productDesc != null && productDesc.trim().contains("收益发放");
    }

    /** 微信发红包 / 群收款场景识别（归入支出 + 转账分类提示）。 */
    public static boolean isWechatRedPacketOrGroupCollect(String text) {
        if (text == null || text.isEmpty()) return false;
        return text.contains("群收款") || text.contains("发普通红包") || text.contains("发出红包");
    }

    /** 从拼多多收银台/确认页文案中提取付款方式。 */
    public static String extractPddPaymentMethod(String text) {
        if (text == null || text.isEmpty()) return "";
        Matcher m = PDD_PAY_METHOD.matcher(text);
        if (m.find()) {
            String g1 = m.group(1);
            if (g1 != null && !g1.trim().isEmpty()) return g1.trim();
            String g2 = m.group(2);
            if (g2 != null && !g2.trim().isEmpty()) return g2.trim();
        }
        if (text.contains("先用后付")) return "先用后付";
        return "";
    }

    // ==================== 确认窗 ↔ 通知 3s 协同（纯内存） ====================

    /** 无障碍/小爱/智慧数据感知等非通知源弹出或受理确认时记录，用于抑制随后 6s 内的同通道裸通知。 */
    public static void recordNonNotificationConfirm(String packageName, double amount, int txType, long nowMs) {
        recordNonNotificationConfirm(packageName, "", amount, txType, nowMs);
    }

    /**
     * 无障碍/小爱/智慧数据感知等非通知源弹出或受理确认时记录，同时写入包名键与支付渠道键
     * （解决美团/淘宝/京东等场景下主模式包名与支付宝/微信/云闪付通知包名不一致的问题）。
     */
    public static void recordNonNotificationConfirm(
            String packageName, String channelHint, double amount, int txType, long nowMs) {
        String key = buildCoordKey(packageName, amount, txType);
        String resolvedChannel = resolvePaymentChannel(channelHint);
        String channelKey = (!resolvedChannel.isEmpty() && Double.isFinite(amount) && amount > 0d)
                ? (resolvedChannel + "|" + Math.round(amount * 100d) + "|" + txType)
                : "";
        if (key.isEmpty() && channelKey.isEmpty()) return;
        String originPkg = packageName == null ? "" : packageName.trim();
        synchronized (RECENT_NON_NOTIFY_CONFIRMS) {
            evictExpiredLocked(nowMs);
            if (!key.isEmpty()) {
                RECENT_NON_NOTIFY_CONFIRMS.put(key, new CoordinationHit(nowMs, originPkg, false));
            }
            if (!channelKey.isEmpty()) {
                boolean crossChannel = !channelKey.equals(key);
                RECENT_NON_NOTIFY_CONFIRMS.put(channelKey, new CoordinationHit(nowMs, originPkg, crossChannel));
            }
        }
    }

    /** 从支付渠道/支付方式文案或包名中提取标准支付渠道标识（仅支付宝/微信/云闪付）。 */
    public static String resolvePaymentChannel(String hint) {
        if (hint == null) return "";
        String t = hint.trim();
        if (t.isEmpty()) return "";
        String byPkg = PaymentSourceAppTracker.channelFromPackage(t);
        if (!byPkg.isEmpty()) return byPkg;
        String lower = t.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("alipay") || t.contains("支付宝") || t.contains("花呗") || t.contains("余额宝")) {
            return "alipay";
        }
        if (lower.contains("wechat") || lower.contains("weixin") || t.contains("微信")
                || t.contains("财付通") || t.contains("零钱")) {
            return "wechat";
        }
        if (lower.contains("unionpay") || t.contains("云闪付") || t.contains("银联")) {
            return "unionpay";
        }
        return "";
    }

    /** 查询最近窗口内是否已有非通知源为同通道同额同方向弹出或受理确认。 */
    public static boolean hasRecentNonNotificationConfirm(String packageName, double amount, int txType, long nowMs) {
        return matchRecentNonNotificationConfirm(packageName, amount, txType, nowMs) != null;
    }

    /** 返回命中的协同记录（含来源包名及是否跨通道命中），未命中返回 null。 */
    public static CoordinationHit matchRecentNonNotificationConfirm(
            String packageName, double amount, int txType, long nowMs) {
        String key = buildCoordKey(packageName, amount, txType);
        if (key.isEmpty()) return null;
        synchronized (RECENT_NON_NOTIFY_CONFIRMS) {
            evictExpiredLocked(nowMs);
            CoordinationHit hit = RECENT_NON_NOTIFY_CONFIRMS.get(key);
            if (hit != null && nowMs >= hit.seenMs && nowMs - hit.seenMs <= A11Y_SUPPRESS_NOTIFY_WINDOW_MS) {
                return hit;
            }
            return null;
        }
    }

    private static String buildCoordKey(String packageName, double amount, int txType) {
        if (packageName == null || packageName.trim().isEmpty() || !Double.isFinite(amount) || amount <= 0d) {
            return "";
        }
        String channel = PaymentSourceAppTracker.channelFromPackage(packageName.trim());
        String keyPkg = channel.isEmpty() ? packageName.trim() : channel;
        long cents = Math.round(amount * 100d);
        return keyPkg + "|" + cents + "|" + txType;
    }

    private static void evictExpiredLocked(long nowMs) {
        Iterator<Map.Entry<String, CoordinationHit>> it = RECENT_NON_NOTIFY_CONFIRMS.entrySet().iterator();
        while (it.hasNext()) {
            CoordinationHit hit = it.next().getValue();
            if (hit == null || nowMs < hit.seenMs || nowMs - hit.seenMs > A11Y_SUPPRESS_NOTIFY_WINDOW_MS) {
                it.remove();
            }
        }
    }

    /** 支付钱包通知派发后登记（仅支付宝/微信/云闪付），供后续带同渠道标识的银行动账通知短窗协同去重。 */
    public static void recordChannelNotificationConfirm(
            String packageName, double amount, int txType, boolean isRefund, long nowMs) {
        if (packageName == null || !Double.isFinite(amount) || amount <= 0d) return;
        String channel = PaymentSourceAppTracker.channelFromPackage(packageName.trim());
        if (channel.isEmpty()) return;
        String key = channel + "|" + Math.round(amount * 100d);
        synchronized (RECENT_CHANNEL_NOTIFY_CONFIRMS) {
            evictExpiredChannelNotifyLocked(nowMs);
            RECENT_CHANNEL_NOTIFY_CONFIRMS.put(
                    key, new ChannelNotifyEntry(nowMs, packageName.trim(), txType, isRefund));
        }
    }

    /** 银行动账通知仅在文案明确提及同支付渠道、同金额且同方向（或钱包退款→银行入账）时匹配 30s 协同。 */
    public static CoordinationHit matchRecentChannelNotificationForBank(
            String notificationText, double amount, int txType, long nowMs) {
        if (!Double.isFinite(amount) || amount <= 0d) return null;
        String channel = resolvePaymentChannel(notificationText);
        if (channel.isEmpty()) return null;
        String key = channel + "|" + Math.round(amount * 100d);
        synchronized (RECENT_CHANNEL_NOTIFY_CONFIRMS) {
            evictExpiredChannelNotifyLocked(nowMs);
            ChannelNotifyEntry entry = RECENT_CHANNEL_NOTIFY_CONFIRMS.get(key);
            if (entry == null || nowMs < entry.seenMs
                    || nowMs - entry.seenMs > CHANNEL_NOTIFY_SUPPRESS_BANK_WINDOW_MS) {
                return null;
            }
            boolean sameDirection = entry.txType == txType;
            boolean refundToIncome = entry.isRefund && txType == 1;
            if (!sameDirection && !refundToIncome) return null;
            return new CoordinationHit(entry.seenMs, entry.originPackage, true);
        }
    }

    private static void evictExpiredChannelNotifyLocked(long nowMs) {
        Iterator<Map.Entry<String, ChannelNotifyEntry>> it = RECENT_CHANNEL_NOTIFY_CONFIRMS.entrySet().iterator();
        while (it.hasNext()) {
            ChannelNotifyEntry entry = it.next().getValue();
            if (entry == null || nowMs < entry.seenMs
                    || nowMs - entry.seenMs > CHANNEL_NOTIFY_SUPPRESS_BANK_WINDOW_MS) {
                it.remove();
            }
        }
    }

    public static void resetCoordinationForTest() {
        synchronized (RECENT_NON_NOTIFY_CONFIRMS) {
            RECENT_NON_NOTIFY_CONFIRMS.clear();
        }
        synchronized (RECENT_CHANNEL_NOTIFY_CONFIRMS) {
            RECENT_CHANNEL_NOTIFY_CONFIRMS.clear();
        }
    }

    private static boolean containsAny(String s, String... needles) {
        for (String n : needles) {
            if (s.contains(n)) return true;
        }
        return false;
    }
}
