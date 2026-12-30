package com.example.budgetapp.util.autotrack;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 支付来源应用归因与支付前信息暂存器（借鉴 ColorOS {@code PaymentSwitchPairTracker} +
 * {@code PreludeInfoHandler} + {@code appCategoryRule}）。
 *
 * <p>功能：</p>
 * <ol>
 *   <li>在白名单电商/外卖/生活服务 App 前台时记录包名、可选预期支付通道与商品名/SKU/支付方式；</li>
 *   <li>当支付宝或云闪付收到无商户通用通知（如「你有一笔 25.00 元的支出」）时，
 *       仅在 90 秒窗口内且实际支付通道匹配 {@code expectedChannel}（若已指定）时提供兜底归因与商品信息，
 *       避免“刚逛完美团，转身线下扫便利店码”被误归因。</li>
 * </ol>
 *
 * <p>纯内存实现，不持久化、不保存敏感输入。</p>
 */
public final class PaymentSourceAppTracker {

    /** 跳转支付到通知到达的最大归因窗口（90 秒）。 */
    public static final long ATTRIBUTION_WINDOW_MS = 90_000L;

    public static final class SourceAttribution {
        public final String packageName;
        public final String fallbackRecipient;
        public final String category;
        public final String expectedChannel;
        public final String productName;
        public final String skuName;
        public final String paymentMethod;

        public SourceAttribution(String packageName, String fallbackRecipient, String category) {
            this(packageName, fallbackRecipient, category, "", "", "", "");
        }

        public SourceAttribution(String packageName,
                                 String fallbackRecipient,
                                 String category,
                                 String expectedChannel,
                                 String productName,
                                 String skuName,
                                 String paymentMethod) {
            this.packageName = packageName == null ? "" : packageName;
            this.fallbackRecipient = fallbackRecipient == null ? "" : fallbackRecipient;
            this.category = category == null ? "" : category;
            this.expectedChannel = expectedChannel == null ? "" : expectedChannel;
            this.productName = productName == null ? "" : productName;
            this.skuName = skuName == null ? "" : skuName;
            this.paymentMethod = paymentMethod == null ? "" : paymentMethod;
        }
    }

    private static final Map<String, SourceAttribution> SOURCE_CATALOG;
    static {
        Map<String, SourceAttribution> map = new LinkedHashMap<>();
        map.put("com.sankuai.meituan.takeoutnew",
                new SourceAttribution("com.sankuai.meituan.takeoutnew", "美团外卖", "餐饮"));
        map.put("com.sankuai.meituan",
                new SourceAttribution("com.sankuai.meituan", "美团平台商户", "购物"));
        map.put("com.dianping.v1",
                new SourceAttribution("com.dianping.v1", "大众点评", "餐饮"));
        map.put("me.ele",
                new SourceAttribution("me.ele", "饿了么平台商户", "餐饮"));
        map.put("com.taobao.taobao",
                new SourceAttribution("com.taobao.taobao", "淘宝平台商户", "购物"));
        map.put("com.tmall.wireless",
                new SourceAttribution("com.tmall.wireless", "天猫平台商户", "购物"));
        map.put("com.taobao.trip",
                new SourceAttribution("com.taobao.trip", "飞猪平台商户", "交通"));
        map.put("com.jingdong.app.mall",
                new SourceAttribution("com.jingdong.app.mall", "京东平台商户", "购物"));
        map.put("com.xunmeng.pinduoduo",
                new SourceAttribution("com.xunmeng.pinduoduo", "拼多多平台商户", "购物"));
        map.put("com.ss.android.ugc.aweme",
                new SourceAttribution("com.ss.android.ugc.aweme", "抖音平台商户", "购物"));
        SOURCE_CATALOG = Collections.unmodifiableMap(map);
    }

    private static volatile String lastSourcePackage = "";
    private static volatile long lastSourceSeenMs = 0L;
    private static volatile String lastExpectedChannel = "";
    private static volatile String lastProductName = "";
    private static volatile String lastSkuName = "";
    private static volatile String lastPaymentMethod = "";

    private PaymentSourceAppTracker() {
    }

    /** 记录前台浏览过的来源消费应用（仅收录白名单电商/外卖/生活服务包名）。 */
    public static synchronized void markForegroundPackage(String packageName, long nowMs) {
        if (packageName == null || !SOURCE_CATALOG.containsKey(packageName)) return;
        if (!packageName.equals(lastSourcePackage) || nowMs - lastSourceSeenMs > ATTRIBUTION_WINDOW_MS) {
            lastExpectedChannel = "";
            lastProductName = "";
            lastSkuName = "";
            lastPaymentMethod = "";
        }
        lastSourcePackage = packageName;
        lastSourceSeenMs = nowMs;
    }

    /** 显式暂存支付前页面信息（含预期跳转通道、商品名、SKU 与支付方式）。 */
    public static synchronized void markPrelude(String packageName,
                                                String expectedChannel,
                                                String productName,
                                                String skuName,
                                                String paymentMethod,
                                                long nowMs) {
        if (packageName == null || !SOURCE_CATALOG.containsKey(packageName)) return;
        if (!packageName.equals(lastSourcePackage)) {
            lastExpectedChannel = "";
            lastProductName = "";
            lastSkuName = "";
            lastPaymentMethod = "";
        }
        lastSourcePackage = packageName;
        lastSourceSeenMs = nowMs;
        if (expectedChannel != null && !expectedChannel.trim().isEmpty()) {
            lastExpectedChannel = expectedChannel.trim();
        }
        if (productName != null && !productName.trim().isEmpty()) {
            lastProductName = productName.trim();
        }
        if (skuName != null && !skuName.trim().isEmpty()) {
            lastSkuName = skuName.trim();
        }
        if (paymentMethod != null && !paymentMethod.trim().isEmpty()) {
            lastPaymentMethod = paymentMethod.trim();
        }
    }

    /** 从无障碍可见文本行轻量提取支付前信息（不额外触发 IPC）。 */
    public static void capturePreludeFromLines(String packageName, List<String> lines, long nowMs) {
        if (!isTrackedSourcePackage(packageName) || lines == null || lines.isEmpty()) return;
        markForegroundPackage(packageName, nowMs);

        String payMethod = "";
        String expectedChannel = "";
        String sku = "";
        String product = LabelValueExtractor.extractProductTitle(lines);
        boolean isPdd = "com.xunmeng.pinduoduo".equals(packageName);

        for (String raw : lines) {
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty() || line.length() > 80) continue;
            if (sku.isEmpty() && (line.startsWith("已选:") || line.startsWith("已选："))) {
                sku = line.substring(3).trim();
            }
            if (isPdd && payMethod.isEmpty()) {
                String extracted = NotificationPaymentRules.extractPddPaymentMethod(line);
                if (!extracted.isEmpty()) payMethod = extracted;
            }
            if (expectedChannel.isEmpty()) {
                if (line.contains("支付宝") || line.contains("花呗")) {
                    expectedChannel = "alipay";
                } else if (line.contains("微信支付") || line.contains("微信免密")) {
                    expectedChannel = "wechat";
                } else if (line.contains("云闪付")) {
                    expectedChannel = "unionpay";
                }
            }
        }
        if (!expectedChannel.isEmpty() || !product.isEmpty() || !sku.isEmpty() || !payMethod.isEmpty()) {
            markPrelude(packageName, expectedChannel, product, sku, payMethod, nowMs);
        }
    }

    /** 在归因窗口内返回最近一次来源消费应用（不限定渠道）。 */
    public static synchronized SourceAttribution resolveRecentSource(long nowMs) {
        return resolveRecentSourceForChannel("", nowMs);
    }

    /**
     * 在归因窗口内按实际支付通道校验返回来源应用：
     * 若已记录 {@code expectedChannel} 且与 {@code actualChannel} 不符，则返回 {@code null} 防止误归因。
     */
    public static synchronized SourceAttribution resolveRecentSourceForChannel(String actualChannel, long nowMs) {
        if (lastSourcePackage.isEmpty() || lastSourceSeenMs <= 0L) return null;
        if (nowMs < lastSourceSeenMs || nowMs - lastSourceSeenMs > ATTRIBUTION_WINDOW_MS) {
            clearLocked();
            return null;
        }
        String normalizedActual = actualChannel == null ? "" : actualChannel.trim();
        if (!lastExpectedChannel.isEmpty()
                && !normalizedActual.isEmpty()
                && !lastExpectedChannel.equals(normalizedActual)) {
            return null;
        }
        SourceAttribution base = SOURCE_CATALOG.get(lastSourcePackage);
        if (base == null) return null;
        return new SourceAttribution(
                base.packageName,
                base.fallbackRecipient,
                base.category,
                lastExpectedChannel,
                lastProductName,
                lastSkuName,
                lastPaymentMethod);
    }

    public static String channelFromPackage(String packageName) {
        if (packageName == null) return "";
        if ("com.eg.android.AlipayGphone".equals(packageName)) return "alipay";
        if ("com.tencent.mm".equals(packageName)) return "wechat";
        if ("com.unionpay".equals(packageName) || ChannelRegistry.PKG_UNIONPAY_TSM.equals(packageName)) {
            return "unionpay";
        }
        return "";
    }

    public static boolean isTrackedSourcePackage(String packageName) {
        return packageName != null && SOURCE_CATALOG.containsKey(packageName);
    }

    public static SourceAttribution lookup(String packageName) {
        return packageName == null ? null : SOURCE_CATALOG.get(packageName);
    }

    private static void clearLocked() {
        lastSourcePackage = "";
        lastSourceSeenMs = 0L;
        lastExpectedChannel = "";
        lastProductName = "";
        lastSkuName = "";
        lastPaymentMethod = "";
    }

    /** 单测或服务销毁时清空状态。 */
    public static synchronized void resetForTest() {
        clearLocked();
    }
}
