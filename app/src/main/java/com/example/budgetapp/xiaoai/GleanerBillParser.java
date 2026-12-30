package com.example.budgetapp.xiaoai;

import com.example.budgetapp.util.autotrack.MerchantNameFilter;
import com.example.budgetapp.util.autotrack.NormalizedTransaction;
import com.example.budgetapp.util.autotrack.NotificationPaymentRules;
import com.example.budgetapp.util.autotrack.TimeRules;
import com.example.budgetapp.util.autotrack.TransactionStatusResolver;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 纯 Java 解析 ColorOS 智慧数据感知（com.oplus.gleanerservice）写入小布记忆前的
 * {@code indexData} 与 {@code sceneData} JSON 载荷。
 *
 * <p>字段来源对应 {@code AiMemoryRepo.k(MemoryWritePayload, boolean, boolean)}：</p>
 * <ul>
 *   <li>{@code indexData}：含 {@code packageName}、{@code appName}、{@code collectTimestamp}、
 *       {@code dataText}、{@code dataTitle}、{@code dataEntity}（JSONArray 字符串，元素为 BillInfo）。</li>
 *   <li>{@code sceneData}：含 {@code PayAction} 字段（{@code price}、{@code recipient}、
 *       {@code paymentChannel}、{@code paymentStatus}、{@code paymentTime}、{@code product}）。</li>
 * </ul>
 */
public final class GleanerBillParser {

    public static final class ParsedGleanerBill {
        public final double amount;
        public final int txType; // 0 = 支出, 1 = 收入/退款
        public final String merchant;
        public final String product;
        public final String paymentMethod;
        public final String paymentSource;
        public final String packageName;
        public final String appName;
        public final long timestampMs;
        public final int timePrecision;
        public final String category;
        public final String remark;
        public final String status;
        public final String billId;
        public final String rawText;
        public final boolean isRefund;

        ParsedGleanerBill(double amount,
                          int txType,
                          String merchant,
                          String product,
                          String paymentMethod,
                          String paymentSource,
                          String packageName,
                          String appName,
                          long timestampMs,
                          int timePrecision,
                          String category,
                          String remark,
                          String status,
                          String billId,
                          String rawText,
                          boolean isRefund) {
            this.amount = amount;
            this.txType = txType;
            this.merchant = merchant;
            this.product = product;
            this.paymentMethod = paymentMethod;
            this.paymentSource = paymentSource;
            this.packageName = packageName;
            this.appName = appName;
            this.timestampMs = timestampMs;
            this.timePrecision = timePrecision;
            this.category = category;
            this.remark = remark;
            this.status = status;
            this.billId = billId;
            this.rawText = rawText;
            this.isRefund = isRefund;
        }
    }

    private static final Pattern NUMBER_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]{1,2})?)");
    private static final Pattern DAY_HOUR_MIN_PATTERN =
            Pattern.compile("(\\d{1,2})日\\s*(\\d{1,2})时\\s*(\\d{1,2})分");
    private static final String[] TIME_PATTERNS = {
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm",
            "yyyy年M月d日 HH:mm:ss",
            "yyyy年M月d日 HH:mm"
    };

    private GleanerBillParser() {
    }

    /** 快速判断是否可能包含账单载荷，供 Hook 侧热路径过滤非账单闪记。 */
    public static boolean looksLikeBillPayload(String indexData, String sceneData) {
        if (hasAnyBillMarker(indexData)) return true;
        return hasAnyBillMarker(sceneData);
    }

    private static boolean hasAnyBillMarker(String s) {
        if (s == null || s.isEmpty()) return false;
        return s.contains("payPrice")
                || s.contains("incomePrice")
                || s.contains("backPrice")
                || s.contains("transactionType")
                || s.contains("paymentSource")
                || s.contains("paymentChannel")
                || s.contains("paymentStatus")
                || s.contains("merchantName");
    }

    /**
     * 解析 {@code (indexData, sceneData)}；非账单、状态非法/未完成或金额无效时返回 {@code null}。
     */
    public static ParsedGleanerBill parse(String indexData, String sceneData, long nowMs) {
        if (!looksLikeBillPayload(indexData, sceneData)) return null;

        JSONObject indexObj = safeObject(indexData);
        JSONObject sceneObj = safeObject(sceneData);
        JSONObject billObj = extractBillObject(indexObj);

        if (billObj == null && !looksLikePayAction(sceneObj)) {
            return null;
        }

        String status = firstNonEmpty(
                optStr(billObj, "transactionStatus"),
                optStr(sceneObj, "paymentStatus"));
        if (isIgnoredOrNonTerminalStatus(status)) {
            return null;
        }

        double backPrice = parseAmount(optStr(billObj, "backPrice"));
        double incomePrice = parseAmount(optStr(billObj, "incomePrice"));
        double payPrice = parseAmount(optStr(billObj, "payPrice"));
        double billAmount = parseAmount(optStr(billObj, "amount"));
        double totalPrice = parseAmount(optStr(billObj, "totalPrice"));
        double scenePrice = parseAmount(optStr(sceneObj, "price"));

        String txTypeStr = optStr(billObj, "transactionType").toLowerCase(Locale.ROOT);
        String productProbe = firstNonEmpty(
                optStr(billObj, "productName"),
                optNestedProductName(sceneObj));
        if (NotificationPaymentRules.isInternalBalanceTransfer(productProbe)
                || NotificationPaymentRules.isInternalBalanceTransfer(optStr(billObj, "remarks"))) {
            return null;
        }
        boolean isRefund = backPrice > 0d
                || containsAny(status, "退款成功", "已退款", "已全额退款", "钱款已退回", "退货退款成功");
        boolean isIncome = isRefund
                || "income".equals(txTypeStr)
                || (incomePrice > 0d && payPrice <= 0d)
                || NotificationPaymentRules.isYieldOrClaimIncome(status, productProbe)
                || containsAny(status, "收款成功", "已收款", "到账成功", "领取成功");

        double amount;
        if (isRefund && backPrice > 0d) {
            amount = backPrice;
        } else if (isIncome) {
            amount = firstPositive(incomePrice, backPrice, billAmount, scenePrice, totalPrice);
        } else {
            amount = firstPositive(payPrice, billAmount, scenePrice, totalPrice);
        }
        if (amount <= 0d) return null;

        int txType = isIncome ? 1 : 0;

        String rawPkg = optStr(indexObj, "packageName");
        String paymentSource = firstNonEmpty(
                optStr(billObj, "paymentSource"),
                optStr(sceneObj, "paymentChannel"));
        String appName = firstNonEmpty(
                optStr(indexObj, "appName"),
                packageToDisplayName(rawPkg),
                paymentSource);
        String packageName = !rawPkg.isEmpty() ? rawPkg : displayNameToPackage(paymentSource);

        String merchant = firstNonEmpty(
                optStr(billObj, "merchantName"),
                optStr(sceneObj, "recipient"));
        if (NotificationPaymentRules.isIgnoredRecipient(merchant)) {
            merchant = "";
        }
        merchant = MerchantNameFilter.sanitize(merchant);
        if (merchant.isEmpty()) {
            merchant = MerchantNameFilter.sanitize(optStr(billObj, "merchantNameEn"));
        }

        String product = firstNonEmpty(
                optStr(billObj, "productName"),
                optNestedProductName(sceneObj));

        String rawPayMethod = optStr(billObj, "paymentMethod");
        String paymentMethod = NotificationPaymentRules.isIgnoredPaymentInstrument(rawPayMethod)
                ? ""
                : NotificationPaymentRules.stripBalanceSuffix(rawPayMethod);
        String remark = firstNonEmpty(
                optStr(billObj, "remarks"),
                optStr(billObj, "purposeInfo"));
        if (NotificationPaymentRules.isMeaninglessRemark(remark)) {
            remark = "";
        }
        String rawCategory = optStr(billObj, "category");
        String category = mapCategory(rawCategory);
        if (category.isEmpty()
                && NotificationPaymentRules.shouldClassifyAsTransfer(status, merchant, product, remark)) {
            category = "转账";
        }

        String rawTime = firstNonEmpty(
                optStr(billObj, "transactionTime"),
                optStr(sceneObj, "paymentTime"));
        long collectTs = parseLong(optStr(indexObj, "collectTimestamp"), 0L);
        long fallbackTs = collectTs > 0L ? collectTs : nowMs;
        long[] timeRes = parseTransactionTime(rawTime, fallbackTs);

        String billId = firstNonEmpty(
                optStr(billObj, "groupCollectionKey"),
                optStr(billObj, "orderNumber"),
                optStr(sceneObj, "orderNumber"),
                extractOrderIdFromExtra(optStr(sceneObj, "extraData")));

        // 不把原始订单号或包名拼入 rawText，避免污染备注字段
        StringBuilder raw = new StringBuilder();
        appendLine(raw, merchant);
        if (!product.isEmpty() && !product.equals(merchant)) {
            appendLine(raw, product);
        }
        appendLine(raw, paymentMethod);
        appendLine(raw, remark);
        if (raw.length() == 0) {
            appendLine(raw, appName);
        }

        return new ParsedGleanerBill(
                amount,
                txType,
                merchant,
                product,
                paymentMethod,
                paymentSource,
                packageName,
                appName,
                timeRes[0],
                (int) timeRes[1],
                category,
                remark,
                status,
                billId,
                raw.toString(),
                isRefund
        );
    }

    private static boolean looksLikePayAction(JSONObject sceneObj) {
        if (sceneObj == null) return false;
        boolean hasPrice = !optStr(sceneObj, "price").isEmpty();
        boolean hasPayField = !optStr(sceneObj, "paymentStatus").isEmpty()
                || !optStr(sceneObj, "paymentChannel").isEmpty()
                || !optStr(sceneObj, "paymentTime").isEmpty()
                || !optStr(sceneObj, "recipient").isEmpty();
        return hasPrice && hasPayField;
    }

    private static JSONObject extractBillObject(JSONObject indexObj) {
        if (indexObj == null) return null;
        Object rawEntities = indexObj.opt("dataEntity");
        JSONArray arr = null;
        if (rawEntities instanceof JSONArray) {
            arr = (JSONArray) rawEntities;
        } else if (rawEntities instanceof String) {
            String s = ((String) rawEntities).trim();
            if (s.startsWith("[")) {
                try {
                    arr = new JSONArray(s);
                } catch (Throwable ignored) {
                }
            }
        }
        if (arr == null) return null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            if (obj.has("payPrice") || obj.has("incomePrice") || obj.has("backPrice")
                    || obj.has("transactionType") || obj.has("paymentSource")
                    || (obj.has("amount") && obj.has("merchantName"))) {
                return obj;
            }
        }
        return null;
    }

    private static boolean isIgnoredOrNonTerminalStatus(String status) {
        if (status == null || status.trim().isEmpty()) return false;
        String s = status.trim();
        if (s.contains("还款失败")) return true;
        NormalizedTransaction.Status resolved = TransactionStatusResolver.resolve(s);
        return resolved == NormalizedTransaction.Status.FAILED
                || resolved == NormalizedTransaction.Status.CANCELLED
                || resolved == NormalizedTransaction.Status.PENDING
                || resolved == NormalizedTransaction.Status.PROCESSING
                || resolved == NormalizedTransaction.Status.REFUND_PENDING;
    }

    private static long[] parseTransactionTime(String rawTime, long fallbackTs) {
        if (rawTime != null && !rawTime.trim().isEmpty()) {
            String s = rawTime.trim();
            for (String pattern : TIME_PATTERNS) {
                try {
                    Date d = new SimpleDateFormat(pattern, Locale.CHINA).parse(s);
                    if (d != null) {
                        int precision = pattern.contains("ss")
                                ? TimeRules.PRECISION_SECOND
                                : TimeRules.PRECISION_MINUTE;
                        return new long[]{d.getTime(), precision};
                    }
                } catch (Throwable ignored) {
                }
            }
            Matcher m = DAY_HOUR_MIN_PATTERN.matcher(s);
            if (m.find()) {
                try {
                    Calendar cal = Calendar.getInstance();
                    cal.setTimeInMillis(fallbackTs);
                    cal.set(Calendar.DAY_OF_MONTH, Integer.parseInt(m.group(1)));
                    cal.set(Calendar.HOUR_OF_DAY, Integer.parseInt(m.group(2)));
                    cal.set(Calendar.MINUTE, Integer.parseInt(m.group(3)));
                    cal.set(Calendar.SECOND, 0);
                    cal.set(Calendar.MILLISECOND, 0);
                    if (cal.getTimeInMillis() > fallbackTs + 86_400_000L) {
                        cal.add(Calendar.MONTH, -1);
                    }
                    return new long[]{cal.getTimeInMillis(), TimeRules.PRECISION_MINUTE};
                } catch (Throwable ignored) {
                }
            }
        }
        return new long[]{fallbackTs, fallbackTs > 0L ? TimeRules.PRECISION_MINUTE : TimeRules.PRECISION_NONE};
    }

    private static String mapCategory(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String key = raw.trim().toLowerCase(Locale.ROOT);
        switch (key) {
            case "meals":
            case "food":
            case "dining":
            case "catering":
                return "餐饮";
            case "shopping":
                return "购物";
            case "travel":
            case "transport":
            case "traffic":
                return "交通";
            case "transfer":
                return "转账";
            case "entertainment":
                return "娱乐";
            case "medical":
            case "health":
                return "医疗";
            case "other":
            case "others":
                return "";
            default:
                return raw.trim();
        }
    }

    public static String packageToDisplayName(String pkg) {
        if (pkg == null) return "";
        switch (pkg) {
            case "com.eg.android.AlipayGphone":
                return "支付宝";
            case "com.tencent.mm":
                return "微信";
            case "com.unionpay":
                return "云闪付";
            case "com.sankuai.meituan":
                return "美团";
            case "com.sankuai.meituan.takeoutnew":
                return "美团外卖";
            case "com.dianping.v1":
                return "大众点评";
            case "com.xunmeng.pinduoduo":
                return "拼多多";
            case "com.jingdong.app.mall":
                return "京东";
            case "com.taobao.taobao":
            case "com.tmall.wireless":
                return "淘宝";
            case "me.ele":
                return "饿了么";
            case "com.ss.android.ugc.aweme":
                return "抖音";
            default:
                return "";
        }
    }

    private static String displayNameToPackage(String name) {
        if (name == null) return "";
        if (name.contains("支付宝")) return "com.eg.android.AlipayGphone";
        if (name.contains("微信")) return "com.tencent.mm";
        if (name.contains("云闪付")) return "com.unionpay";
        if (name.contains("美团外卖")) return "com.sankuai.meituan.takeoutnew";
        if (name.contains("美团")) return "com.sankuai.meituan";
        if (name.contains("大众点评")) return "com.dianping.v1";
        if (name.contains("拼多多")) return "com.xunmeng.pinduoduo";
        if (name.contains("京东")) return "com.jingdong.app.mall";
        if (name.contains("淘宝") || name.contains("天猫")) return "com.taobao.taobao";
        if (name.contains("饿了么")) return "me.ele";
        if (name.contains("抖音")) return "com.ss.android.ugc.aweme";
        return "";
    }

    private static String extractOrderIdFromExtra(String extraData) {
        if (extraData == null || !extraData.trim().startsWith("{")) return "";
        JSONObject obj = safeObject(extraData);
        return firstNonEmpty(
                optStr(obj, "orderNumber"),
                optStr(obj, "orderNo"),
                optStr(obj, "tradeNo"));
    }

    private static String optNestedProductName(JSONObject sceneObj) {
        if (sceneObj == null) return "";
        JSONObject product = sceneObj.optJSONObject("product");
        return product == null ? "" : optStr(product, "name");
    }

    private static JSONObject safeObject(String json) {
        if (json == null) return null;
        String trimmed = json.trim();
        if (!trimmed.startsWith("{")) return null;
        try {
            return new JSONObject(trimmed);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String optStr(JSONObject obj, String key) {
        if (obj == null || key == null) return "";
        Object v = obj.opt(key);
        if (v == null || v == JSONObject.NULL) return "";
        String s = v.toString().trim();
        return "null".equalsIgnoreCase(s) ? "" : s;
    }

    private static double parseAmount(String raw) {
        if (raw == null || raw.isEmpty()) return 0d;
        String cleaned = raw.replace(",", "").replace("¥", "").replace("￥", "").trim();
        Matcher m = NUMBER_PATTERN.matcher(cleaned);
        if (!m.find()) return 0d;
        try {
            double val = Double.parseDouble(m.group(1));
            return Double.isFinite(val) && val > 0d ? val : 0d;
        } catch (Throwable ignored) {
            return 0d;
        }
    }

    private static double firstPositive(double... values) {
        for (double v : values) {
            if (Double.isFinite(v) && v > 0d) return v;
        }
        return 0d;
    }

    private static long parseLong(String raw, long fallback) {
        if (raw == null || raw.isEmpty()) return fallback;
        try {
            return Long.parseLong(raw.trim());
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static boolean containsAny(String s, String... needles) {
        if (s == null || s.isEmpty()) return false;
        for (String n : needles) {
            if (s.contains(n)) return true;
        }
        return false;
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (line == null || line.trim().isEmpty()) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append(line.trim());
    }
}
