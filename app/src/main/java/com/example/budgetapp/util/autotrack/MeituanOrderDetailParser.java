package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.AssetAccountRules;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 美团（com.sankuai.meituan）团购订单详情页专属解析器（纯 Java、零 Android 依赖，可 JVM 单测）。
 *
 * <p>放行策略（与已确认口径一致）：</p>
 * <ul>
 *   <li>支持首屏无 {@code 订单编号} 视图（需同时命中「团购详情 / 使用须知 / N 家适用门店 / 营业中+导航」
 *       等至少 2 项团购结构锚点 + 至少 1 项订单专属信号），也支持含唯一 {@code 订单编号} 的完整/滚动视图；</li>
 *   <li>放行 {@code 已使用}、{@code 待使用} 及常见已付款/终态状态行（支持可选券数后缀 {@code (1)}）；</li>
 *   <li>硬拦截密码/生物验证、{@code 参团失败}、{@code 钱款已退回}、{@code 退款成功}、{@code 已退款}、
 *       {@code 退款中}、{@code 待付款}、{@code 已取消}、{@code 已关闭}、{@code 已过期} 及 {@code 实付 ¥0}
 *       （忽略团购保障说明 {@code 随时退 / 过期自动退 / 免预约} 与常驻 {@code 申请退款}）；</li>
 *   <li>严格锚定 {@code 实付 / 实付款 / 实付金额} 提取唯一正数金额，忽略商品标价、
 *       {@code 团购详情} 单品原价、浮窗满减（如 {@code 100减50}）及底部推荐区；</li>
 *   <li>严格忽略 {@code 使用须知} 中的 {@code 有效日期 ... 到期} 与门店 {@code 营业中 HH:mm-HH:mm}；
 *       不读取、不返回用户位置距离（{@code 距你 ...km}）、门店门牌地址、手机号与收货信息。</li>
 * </ul>
 */
public final class MeituanOrderDetailParser {

    public static final String PKG_MEITUAN = ChannelRegistry.PKG_MEITUAN;
    private static final String CHANNEL_MEITUAN = "meituan";
    private static final String DEFAULT_MERCHANT_FALLBACK = "美团团购";
    static final int MAX_SOURCE_TEXT_LENGTH = 4000;

    private static final Pattern ORDER_ID_TOKEN =
            Pattern.compile("(?<!\\d)(\\d{10,32})(?!\\d)");
    private static final Pattern MERGED_LABELED_ORDER_ID =
            Pattern.compile("(?:团购订单号|订单编号|订单号)\\s*[:：]?\\s*(?<!\\d)(\\d{10,32})(?!\\d)");

    private static final Pattern VOUCHER_COUNT_STATUS_LINE =
            Pattern.compile("^(已使用|待使用|已核销|已消费|已退款|已过期|退款中)\\s*[(（]\\s*\\d+\\s*[)）]\\s*[>›》]?$");
    private static final Pattern APPLICABLE_STORE_COUNT =
            Pattern.compile("\\d+\\s*家适用门店");
    private static final Pattern TRAILING_COUNT_BADGE =
            Pattern.compile("\\s*[(（]\\s*\\d+\\s*[)）]\\s*$");
    private static final Pattern BUSINESS_HOURS_LINE =
            Pattern.compile("^(?:营业中|休息中|暂停营业|已打烊)(?:\\s|$)");

    private static final String PAID_SUFFIX_PATTERN =
            "(?:\\s*[（(][^）)]{0,16}[）)])?\\s*[>›》↗]?$";
    private static final Pattern MERGED_ACTUAL_PAID = Pattern.compile(
            "^(?:实付款|实付金额|实付)\\s*[:：]?\\s*([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)"
                    + PAID_SUFFIX_PATTERN);
    private static final Pattern MERGED_ACTUAL_PAID_YUAN = Pattern.compile(
            "^(?:实付款|实付金额|实付)\\s*[:：]?\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元"
                    + PAID_SUFFIX_PATTERN);
    private static final Pattern CURRENCY_AMOUNT_LINE = Pattern.compile(
            "^([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)"
                    + PAID_SUFFIX_PATTERN);
    private static final Pattern PLAIN_YUAN_LINE = Pattern.compile(
            "^(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元"
                    + PAID_SUFFIX_PATTERN);
    private static final Pattern PLAIN_NUMBER_LINE = Pattern.compile(
            "^(\\d[\\d,]*(?:\\.\\d{1,2})?)"
                    + PAID_SUFFIX_PATTERN);
    private static final Pattern SPLIT_FRACTION_LINE = Pattern.compile(
            "^(\\.\\d{1,2})" + PAID_SUFFIX_PATTERN);
    private static final Pattern MALFORMED_FRACTION_LINE =
            Pattern.compile("^\\.(?:\\d{3,}|\\d*\\.)");
    private static final Pattern ANCHORED_ACTUAL_PAID_SIGNAL = Pattern.compile(
            "^(?:实付款|实付金额|实付)(?:\\s*[:：]?\\s*(?:[¥￥]|\\d)|\\s*$)");

    private static final Pattern DATE_TIME_SECONDS =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2}:\\d{2})");
    private static final Pattern DATE_TIME_MINUTES =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2})");

    private static final Pattern LEADING_DECOR =
            Pattern.compile("^[\\s✓✔☑√○⊙•·]+");
    private static final Pattern TRAILING_DECOR =
            Pattern.compile("[\\s!！。>›》]+$");
    private static final Pattern MASKED_PHONE =
            Pattern.compile("(?:\\+?86[-\\s]?)?1\\d{2}\\*{2,4}\\d{4}");
    private static final Pattern PLAIN_PHONE =
            Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern DISTANCE_LINE =
            Pattern.compile("^距你\\s*[\\d.]+\\s*(?:km|m|公里|米)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern STREET_ADDRESS_PATTERN = Pattern.compile(
            "\\d+\\s*[栋幢楼单元室号铺]|\\d+-\\d+\\s*号|(?:路|街|巷|道|弄)\\s*\\d+|(?:省|市|区|县|街道).{0,16}(?:路|街|巷|道|弄|号|栋|室)");
    private static final Pattern STATUS_LABEL_PREFIX =
            Pattern.compile("^(?:订单状态|当前状态)\\s*[:：]\\s*(.+)$");
    private static final Pattern REVIEW_RATING_TOKEN =
            Pattern.compile("^(?:很槽|很糟|较差|一般|还行|很棒)$");

    private static final String[] SECURITY_OR_AUTH_VETO = {
            "请输入支付密码", "输入支付密码", "密码输入框", "使用密码",
            "指纹支付", "面容支付", "指纹验证", "面容验证", "人脸验证",
            "安全键盘", "密码键盘"
    };

    private static final String[] ALLOWED_STATUS_EXACT = {
            "已使用", "待使用", "已核销", "已消费",
            "交易成功", "已完成", "交易完成",
            "支付成功", "付款成功", "已付款", "已支付"
    };

    private static final String[] NON_TERMINAL_OR_REFUND_VETO = {
            "参团失败", "拼团失败", "未成团",
            "退款成功", "退款已成功", "退款已完成", "退款到账", "退款已到账",
            "已全额退款", "已部分退款", "部分退款成功", "部分退款中", "部分退款",
            "已退款", "已为你自动退款", "自动退款成功", "钱款已退回", "退回至原支付方",
            "退款申请中", "退款处理中", "退款待处理", "退款中", "等待退款",
            "售后处理中", "售后中", "退货中", "已退货",
            "待付款", "待支付", "未付款", "未支付",
            "付款倒计时", "支付倒计时", "剩余支付时间", "请完成支付",
            "订单已取消", "交易取消", "交易关闭", "订单已关闭", "订单关闭",
            "已取消", "已关闭", "已失效", "订单已失效", "券码已过期", "已过期"
    };

    private static final String[] UNPAID_BUTTON_EXACT = {
            "立即支付", "去支付", "去付款", "立即付款", "确认付款"
    };

    private static final String[] OTHER_ID_LABELS = {
            "交易单号", "支付单号", "商户单号", "支付宝交易号", "微信交易号",
            "券码", "验证码", "核销码", "取餐码", "快递单号", "物流单号"
    };

    private static final String[] HEADER_END_STOPS = {
            "普通会员", "黄金会员", "铂金会员", "黑钻会员", "本单成长值",
            "评价有礼", "团购详情", "使用须知", "订单信息",
            "猜你喜欢", "为你推荐", "相似推荐", "周边推荐", "附近推荐", "更多推荐"
    };

    private static final String[] PRODUCT_PRICE_STOPS = {
            "普通会员", "黄金会员", "铂金会员", "黑钻会员", "本单成长值",
            "评价有礼", "团购详情", "使用须知", "订单信息",
            "营业中", "休息中", "暂停营业", "已打烊", "距你",
            "订单编号", "订单号", "团购订单号",
            "支付时间", "付款时间", "下单时间", "支付方式", "付款方式",
            "猜你喜欢", "为你推荐", "相似推荐", "周边推荐", "附近推荐", "更多推荐"
    };

    private static final String[] ORDER_INFO_STOPS = {
            "团购详情", "使用须知", "评价有礼", "普通会员", "本单成长值",
            "猜你喜欢", "为你推荐", "相似推荐", "周边推荐", "附近推荐", "更多推荐"
    };

    private static final String[] ORDER_ID_SCAN_STOPS = {
            "团购详情", "使用须知", "猜你喜欢", "为你推荐", "相似推荐",
            "周边推荐", "附近推荐", "更多推荐", "支付方式", "付款方式",
            "下单时间", "支付时间", "付款时间", "核销时间", "实付", "实付款"
    };

    private static final String[] PAY_METHOD_STOPS = {
            "支付时间", "付款时间", "成交时间", "核销时间", "下单时间",
            "创建时间", "订单编号", "订单号", "团购订单号",
            "团购详情", "使用须知", "猜你喜欢", "为你推荐"
    };

    private static final String[] TIME_FIELD_STOPS = {
            "支付时间", "付款时间", "成交时间", "核销时间", "下单时间",
            "创建时间", "使用时间", "有效日期", "有效期",
            "订单编号", "订单号", "团购订单号", "支付方式", "付款方式",
            "团购详情", "使用须知"
    };

    private static final String[] DISCOUNT_WORDS = {
            "已优惠", "共优惠", "共减", "已减", "立减", "满减", "优惠", "红包", "券后"
    };

    private static final String[] PII_LABELS = {
            "收货地址", "收货人", "收货信息", "联系电话", "配送地址", "号码保护", "查看隐私号"
    };

    private static final String[] MERCHANT_NOISE_WORDS = {
            "已使用", "待使用", "已核销", "已消费", "已退款", "退款成功", "参团失败",
            "普通会员", "黄金会员", "铂金会员", "黑钻会员", "本单成长值", "成长值",
            "评价有礼", "写评价", "评审赚币", "评分", "再来一单", "查看详情", "查看进度",
            "导航", "联系商家", "适用门店", "营业中", "休息中", "暂停营业", "已打烊",
            "距你", "团购详情", "使用须知", "有效日期", "有效期", "订单信息", "订单编号",
            "随时退", "过期自动退", "免预约", "到店吃", "使用限制",
            "实付", "实付款", "支付方式", "付款方式", "下单时间", "支付时间",
            "复制", "¥", "￥"
    };

    public static final class Result {
        public final double amount;
        public final String orderId;
        public final String merchant;
        public final String paymentMethodRaw;
        public final String paymentMethod;
        public final long transactionTime;
        public final int timePrecision;
        public final double confidence;

        public Result(double amount, String orderId, String merchant,
                      String paymentMethodRaw, String paymentMethod,
                      long transactionTime, int timePrecision, double confidence) {
            this.amount = amount;
            this.orderId = orderId == null ? "" : orderId;
            this.merchant = merchant == null ? "" : merchant;
            this.paymentMethodRaw = paymentMethodRaw == null ? "" : paymentMethodRaw;
            this.paymentMethod = paymentMethod == null ? "" : paymentMethod;
            this.transactionTime = transactionTime;
            this.timePrecision = timePrecision;
            this.confidence = confidence;
        }
    }

    private MeituanOrderDetailParser() {
    }

    public static boolean isMeituanPackage(String pkg) {
        return PKG_MEITUAN.equals(pkg) || (pkg != null && pkg.startsWith(PKG_MEITUAN + "."));
    }

    /** 构建美团团购订单详情确认弹窗数据（纯 Java 可单测，sourceText 自动过滤距离/地址/手机号等隐私行）。 */
    public static AutoTrackConfirmItem buildConfirmItem(
            Result parsed, List<String> lines, String pkg, long nowMs) {
        if (parsed == null) return null;
        String resolvedPkg = (pkg == null || pkg.isEmpty()) ? PKG_MEITUAN : pkg;
        String remark = parsed.merchant.isEmpty() ? DEFAULT_MERCHANT_FALLBACK : parsed.merchant;
        AutoTrackConfirmItem item = new AutoTrackConfirmItem();
        item.amount = parsed.amount;
        item.type = 0;
        item.category = "餐饮";
        item.merchant = parsed.merchant;
        item.summary = remark;
        item.remark = remark;
        item.appName = "美团";
        item.note = "";
        item.payMethodRaw = parsed.paymentMethod;
        item.fingerprintOrderId = parsed.orderId;
        item.transactionTime = parsed.transactionTime > 0L ? parsed.transactionTime : nowMs;
        item.fingerprintTimePrecision = parsed.timePrecision;
        item.packageName = resolvedPkg;
        item.sourceText = truncateSourceText(String.join("\n", filterPiiLines(lines)));
        item.confidence = parsed.confidence;
        return item;
    }

    /** 过滤用户位置距离（距你）、紧随距离行的门店门牌地址、手机号与收货隐私字段。 */
    public static List<String> filterPiiLines(List<String> lines) {
        List<String> out = new ArrayList<>();
        boolean prevWasDistance = false;
        for (String line : normalizeLines(lines)) {
            if (isDistanceLine(line)) {
                prevWasDistance = true;
                continue;
            }
            if (prevWasDistance) {
                prevWasDistance = false;
                if (looksLikeStoreAddressLine(line)) continue;
            }
            if (isPiiLine(line)) continue;
            out.add(line);
        }
        return out;
    }

    /**
     * 判断页面是否属于单笔美团团购订单详情页（用于拦住参团失败、退款成功、实付 ¥0、
     * 金额冲突等页面，防止漏入通用兜底误抓标价或菜单价）。
     */
    public static boolean looksLikeOrderDetailPage(List<String> lines) {
        List<String> norm = normalizeLines(lines);
        if (norm.isEmpty()) return false;
        if (ParsedBill.isBillListPage(safeJoinLines(norm))) return false;
        Set<String> orderIds = collectDistinctOrderIds(norm);
        if (orderIds.size() > 1) return false;
        return hasOrderDetailAnchor(norm, orderIds.size() == 1);
    }

    public static Result parse(List<String> lines) {
        List<String> norm = normalizeLines(lines);
        if (norm.isEmpty()) return null;
        if (ParsedBill.isBillListPage(safeJoinLines(norm))) return null;

        Set<String> orderIds = collectDistinctOrderIds(norm);
        if (orderIds.size() > 1) return null;
        boolean hasUniqueOrderId = orderIds.size() == 1;
        if (!hasOrderDetailAnchor(norm, hasUniqueOrderId)) return null;

        if (!hasSafeAllowedStatus(norm)) return null;

        long amountCents = extractUniqueActualPaidCents(norm);
        if (amountCents <= 0L) return null;

        String orderId = hasUniqueOrderId ? orderIds.iterator().next() : "";
        String payMethodRaw = extractPaymentMethodRaw(norm);
        String payMethod = cleanPaymentMethod(payMethodRaw);
        TimeParseResult timeResult = extractOrderTime(norm);
        String merchant = extractMerchant(norm);

        double confidence = timeResult.timestamp > 0L ? 0.85d : 0.80d;
        return new Result(
                amountCents / 100d,
                orderId,
                merchant,
                payMethodRaw,
                payMethod,
                timeResult.timestamp,
                timeResult.precision,
                confidence);
    }

    private static List<String> normalizeLines(List<String> rawLines) {
        List<String> out = new ArrayList<>();
        if (rawLines == null) return out;
        for (String raw : rawLines) {
            if (raw == null) continue;
            String[] parts = raw.split("\\r?\\n");
            for (String part : parts) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    out.add(trimmed);
                }
            }
        }
        return out;
    }

    private static boolean hasOrderDetailAnchor(List<String> lines, boolean hasUniqueOrderId) {
        boolean hasGroupBuyDetail = false;
        boolean hasUsageNotice = false;
        boolean hasApplicableStores = false;
        boolean hasVoucherPolicy = false;
        boolean hasBusinessHours = false;
        boolean hasStoreActions = false;
        boolean hasOrderInfo = false;
        boolean hasOrderDetailField = false;
        boolean hasOrderOnlySignal = false;

        for (String line : lines) {
            if (isPiiLine(line)) continue;
            if (line.equals("团购详情") || line.startsWith("团购详情")) hasGroupBuyDetail = true;
            if (line.equals("使用须知") || line.startsWith("使用须知")) hasUsageNotice = true;
            if (APPLICABLE_STORE_COUNT.matcher(line).find()) hasApplicableStores = true;
            if (isVoucherPolicyLine(line)) hasVoucherPolicy = true;
            if (BUSINESS_HOURS_LINE.matcher(line).find()) hasBusinessHours = true;
            if ("导航".equals(line) || "联系商家".equals(line)) hasStoreActions = true;
            if (line.equals("订单信息") || line.startsWith("订单信息")) hasOrderInfo = true;
            if (ANCHORED_ACTUAL_PAID_SIGNAL.matcher(line).find()
                    || VOUCHER_COUNT_STATUS_LINE.matcher(line).matches()
                    || isOrderOnlyStatusLine(line)) {
                hasOrderOnlySignal = true;
            }
            if (ANCHORED_ACTUAL_PAID_SIGNAL.matcher(line).find()
                    || line.startsWith("支付方式") || line.startsWith("付款方式")
                    || line.startsWith("支付时间") || line.startsWith("付款时间")
                    || line.startsWith("下单时间") || line.startsWith("商品总价")
                    || hasOrderInfo) {
                hasOrderDetailField = true;
            }
        }

        if (hasUniqueOrderId) {
            return hasGroupBuyDetail || hasUsageNotice || hasApplicableStores || hasOrderDetailField;
        }
        int structureCount = 0;
        if (hasGroupBuyDetail) structureCount++;
        if (hasUsageNotice) structureCount++;
        if (hasApplicableStores) structureCount++;
        if (hasVoucherPolicy) structureCount++;
        if (hasBusinessHours && hasStoreActions) structureCount++;
        if (hasOrderInfo) structureCount++;
        return structureCount >= 2 && hasOrderOnlySignal;
    }

    private static boolean isOrderOnlyStatusLine(String line) {
        String clean = stripDecor(line);
        if (clean.isEmpty() || clean.length() > 16) return false;
        String base = stripTrailingCountBadge(clean);
        if (isExactIn(base, ALLOWED_STATUS_EXACT)) return true;
        return "参团失败".equals(base)
                || "拼团失败".equals(base)
                || "退款成功".equals(base)
                || "已退款".equals(base)
                || "退款中".equals(base)
                || "待付款".equals(base)
                || "待支付".equals(base)
                || "已取消".equals(base)
                || "订单已取消".equals(base)
                || "交易关闭".equals(base)
                || "已关闭".equals(base)
                || "已过期".equals(base);
    }

    private static Set<String> collectDistinctOrderIds(List<String> lines) {
        int limit = findFirstIndex(lines, new String[]{
                "猜你喜欢", "为你推荐", "相似推荐", "周边推荐", "附近推荐", "更多推荐"
        });
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (isPiiLine(line) || isDistanceLine(line)) continue;
            if (!line.contains("团购订单号") && !line.contains("订单编号") && !line.contains("订单号")) {
                continue;
            }
            if (containsAny(line, OTHER_ID_LABELS) && !line.contains("订单编号") && !line.contains("订单号")) {
                continue;
            }

            Matcher merged = MERGED_LABELED_ORDER_ID.matcher(line);
            if (merged.find()) {
                ids.add(merged.group(1));
                continue;
            }
            int end = Math.min(limit, i + 4);
            for (int j = i + 1; j < end; j++) {
                String next = lines.get(j);
                if ("复制".equals(next)) continue;
                if (containsAnyExactOrPrefix(next, ORDER_ID_SCAN_STOPS)) break;
                if (containsAny(next, OTHER_ID_LABELS)) break;
                Matcher m = ORDER_ID_TOKEN.matcher(next);
                if (m.find()) {
                    ids.add(m.group(1));
                    break;
                }
            }
        }
        return ids;
    }

    private static boolean hasSafeAllowedStatus(List<String> lines) {
        // 1. 密码/生物验证在整页范围最高优先级 fail-closed
        for (String line : lines) {
            if (containsAny(line, SECURITY_OR_AUTH_VETO)) return false;
        }
        // 2. 待付款按钮整页拦截
        for (String line : lines) {
            if (isExactIn(stripDecor(line), UNPAID_BUTTON_EXACT)) return false;
        }

        int headerEnd = findHeaderEndIndex(lines);
        StringBuilder filteredEvidence = new StringBuilder();
        for (int i = 0; i < headerEnd; i++) {
            String line = lines.get(i);
            if (isPiiLine(line) || isDistanceLine(line)) continue;
            if (containsAny(line, NON_TERMINAL_OR_REFUND_VETO)) return false;
            if (isBenignPolicyOrActionLine(line)) continue;
            if (filteredEvidence.length() > 0) filteredEvidence.append('\n');
            filteredEvidence.append(line);
        }

        // 若订单信息区含显式订单状态，也纳入否决检查
        int orderInfoIdx = indexOfPrefix(lines, "订单信息", lines.size());
        if (orderInfoIdx >= 0) {
            int orderInfoEnd = findFirstIndexAfter(lines, orderInfoIdx + 1, ORDER_INFO_STOPS);
            for (int i = orderInfoIdx + 1; i < orderInfoEnd; i++) {
                String line = lines.get(i);
                Matcher sm = STATUS_LABEL_PREFIX.matcher(line);
                if (!sm.matches()) continue;
                String statusVal = sm.group(1).trim();
                if (containsAny(statusVal, NON_TERMINAL_OR_REFUND_VETO)) return false;
                if (filteredEvidence.length() > 0) filteredEvidence.append('\n');
                filteredEvidence.append(statusVal);
            }
        }

        NormalizedTransaction.Status status =
                TransactionStatusResolver.resolve(filteredEvidence.toString());
        if (status == NormalizedTransaction.Status.FAILED
                || status == NormalizedTransaction.Status.CANCELLED
                || status == NormalizedTransaction.Status.REFUND_PENDING
                || status == NormalizedTransaction.Status.REFUND_SUCCESS
                || status == NormalizedTransaction.Status.PENDING
                || status == NormalizedTransaction.Status.PROCESSING) {
            return false;
        }

        for (int i = 0; i < headerEnd; i++) {
            String line = lines.get(i);
            if (isPiiLine(line) || isDistanceLine(line) || isBenignPolicyOrActionLine(line)) continue;
            if (isAllowedStatusLine(line)) return true;
        }
        if (orderInfoIdx >= 0) {
            int orderInfoEnd = findFirstIndexAfter(lines, orderInfoIdx + 1, ORDER_INFO_STOPS);
            for (int i = orderInfoIdx + 1; i < orderInfoEnd; i++) {
                Matcher sm = STATUS_LABEL_PREFIX.matcher(lines.get(i));
                if (sm.matches() && isAllowedStatusLine(sm.group(1))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int findHeaderEndIndex(List<String> lines) {
        int limit = findFirstIndex(lines, HEADER_END_STOPS);
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (BUSINESS_HOURS_LINE.matcher(line).find()
                    || isDistanceLine(line)
                    || APPLICABLE_STORE_COUNT.matcher(line).find()) {
                return i;
            }
        }
        return limit;
    }

    private static boolean isAllowedStatusLine(String raw) {
        String clean = stripDecor(raw);
        if (clean.isEmpty() || clean.length() > 16) return false;
        String base = stripTrailingCountBadge(clean);
        return isExactIn(base, ALLOWED_STATUS_EXACT);
    }

    private static boolean isBenignPolicyOrActionLine(String line) {
        if ("申请退款".equals(stripDecor(line)) || "退款/售后".equals(stripDecor(line))) {
            return true;
        }
        return isVoucherPolicyLine(line);
    }

    private static boolean isVoucherPolicyLine(String line) {
        return line.contains("随时退")
                || line.contains("过期自动退")
                || line.contains("免预约")
                || line.contains("到店吃");
    }

    /**
     * 严格仅采集锚定在「实付 / 实付款 / 实付金额」的金额；
     * 若命中 {@code 0}（如参团失败实付 ¥0）、无匹配或出现多个不同金额冲突，返回 -1。
     * 同时覆盖顶部商品卡与底部「订单信息」区（严格跳过团购详情、使用须知与门店卡）。
     */
    private static long extractUniqueActualPaidCents(List<String> lines) {
        Set<Long> candidates = new LinkedHashSet<>();

        int productEnd = findFirstIndex(lines, PRODUCT_PRICE_STOPS);
        collectActualPaidInRange(lines, 0, productEnd, candidates);

        int orderInfoIdx = indexOfPrefix(lines, "订单信息", lines.size());
        if (orderInfoIdx >= 0) {
            int orderInfoEnd = findFirstIndexAfter(lines, orderInfoIdx + 1, ORDER_INFO_STOPS);
            collectActualPaidInRange(lines, orderInfoIdx + 1, orderInfoEnd, candidates);
        }

        if (candidates.contains(-1L) || candidates.size() != 1) return -1L;
        long cents = candidates.iterator().next();
        return cents > 0L ? cents : -1L;
    }

    private static void collectActualPaidInRange(List<String> lines, int start, int end, Set<Long> out) {
        for (int i = start; i < end; i++) {
            String line = lines.get(i);
            if (!isActualPaidAnchorLine(line)) continue;
            if (containsDiscountWord(line)) continue;

            Matcher merged = MERGED_ACTUAL_PAID.matcher(line);
            if (merged.matches()) {
                if (isPrecededByMinus(line, merged.start(1))) continue;
                String num = combineSplitFractionIfPresent(lines, i, end, merged.group(2));
                if (num == null) {
                    out.add(-1L);
                    return;
                }
                long cents = parseNonNegativeCents(num);
                if (cents >= 0L) out.add(cents);
                continue;
            }
            Matcher mergedYuan = MERGED_ACTUAL_PAID_YUAN.matcher(line);
            if (mergedYuan.matches()) {
                if (isPrecededByMinus(line, mergedYuan.start(1))) continue;
                long cents = parseNonNegativeCents(mergedYuan.group(1));
                if (cents >= 0L) out.add(cents);
                continue;
            }
            if (!isExactPaidLabel(line)) continue;

            int nextLimit = Math.min(end, i + 4);
            for (int j = i + 1; j < nextLimit; j++) {
                String next = lines.get(j);
                if (containsDiscountWord(next)) break;
                if ("¥".equals(next) || "￥".equals(next)) {
                    if (j + 1 < nextLimit) {
                        Matcher pm = PLAIN_NUMBER_LINE.matcher(lines.get(j + 1));
                        if (pm.matches()) {
                            String num = combineSplitFractionIfPresent(lines, j + 1, end, pm.group(1));
                            if (num == null) {
                                out.add(-1L);
                                return;
                            }
                            long cents = parseNonNegativeCents(num);
                            if (cents >= 0L) out.add(cents);
                        }
                    }
                    break;
                }
                Matcher cm = CURRENCY_AMOUNT_LINE.matcher(next);
                if (cm.matches()) {
                    String num = combineSplitFractionIfPresent(lines, j, end, cm.group(2));
                    if (num == null) {
                        out.add(-1L);
                        return;
                    }
                    long cents = parseNonNegativeCents(num);
                    if (cents >= 0L) out.add(cents);
                    break;
                }
                Matcher ym = PLAIN_YUAN_LINE.matcher(next);
                if (ym.matches()) {
                    long cents = parseNonNegativeCents(ym.group(1));
                    if (cents >= 0L) out.add(cents);
                    break;
                }
                break;
            }
        }
    }

    private static String combineSplitFractionIfPresent(List<String> lines, int numIdx, int end, String rawNum) {
        if (rawNum == null || rawNum.indexOf('.') >= 0) return rawNum;
        for (int k = numIdx + 1; k < Math.min(end, numIdx + 2); k++) {
            String next = lines.get(k);
            if (MALFORMED_FRACTION_LINE.matcher(next).find()) return null;
            Matcher fm = SPLIT_FRACTION_LINE.matcher(next);
            if (fm.matches()) return rawNum + fm.group(1);
            break;
        }
        return rawNum;
    }

    private static boolean isActualPaidAnchorLine(String line) {
        return line.startsWith("实付款") || line.startsWith("实付金额") || line.startsWith("实付");
    }

    private static boolean isExactPaidLabel(String line) {
        return isLabel(line, "实付") || isLabel(line, "实付款") || isLabel(line, "实付金额");
    }

    private static String extractPaymentMethodRaw(List<String> lines) {
        int topLimit = findFirstIndex(lines, new String[]{"团购详情", "使用须知", "猜你喜欢", "为你推荐"});
        String top = extractPaymentMethodInRange(lines, 0, topLimit);
        if (!top.isEmpty()) return top;

        int orderInfoIdx = indexOfPrefix(lines, "订单信息", lines.size());
        if (orderInfoIdx >= 0) {
            int orderInfoEnd = findFirstIndexAfter(lines, orderInfoIdx + 1, ORDER_INFO_STOPS);
            return extractPaymentMethodInRange(lines, orderInfoIdx + 1, orderInfoEnd);
        }
        return "";
    }

    private static String extractPaymentMethodInRange(List<String> lines, int start, int end) {
        String[] labels = {"支付方式", "付款方式", "支付渠道"};
        for (int i = start; i < end; i++) {
            String line = lines.get(i);
            for (String label : labels) {
                if (!hasLabelSeparatorOrEnd(line, label, false)) continue;
                String inline = stripTrailingArrows(line.substring(label.length())
                        .replaceFirst("^[:：\\s]+", "").trim());
                if (!inline.isEmpty()) return inline;

                for (int j = i + 1; j < Math.min(end, i + 3); j++) {
                    String next = stripTrailingArrows(lines.get(j));
                    if (containsAnyExactOrPrefix(next, PAY_METHOD_STOPS)) break;
                    if (!next.isEmpty()) return next;
                }
            }
        }
        return "";
    }

    private static String cleanPaymentMethod(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String canonical = AssetAccountRules.canonicalAssetName(raw, CHANNEL_MEITUAN);
        if (!canonical.isEmpty()) return canonical;
        return AssetAccountRules.canonicalAssetName(raw, "");
    }

    /**
     * 按优先级提取订单/支付时间；严格排除「使用须知」与含「有效日期 / 有效期 / 到期 / 营业」的行。
     */
    private static TimeParseResult extractOrderTime(List<String> lines) {
        int usageStart = indexOfPrefix(lines, "使用须知", lines.size());
        int usageEnd = usageStart >= 0
                ? findFirstIndexAfter(lines, usageStart + 1, new String[]{"订单信息", "猜你喜欢", "为你推荐"})
                : -1;
        String[] labels = {"支付时间", "付款时间", "成交时间", "核销时间", "下单时间", "创建时间", "使用时间"};
        for (String label : labels) {
            TimeParseResult parsed = extractTimeByLabel(lines, label, usageStart, usageEnd);
            if (parsed.timestamp > 0L) return parsed;
        }
        return TimeParseResult.NONE;
    }

    private static TimeParseResult extractTimeByLabel(List<String> lines, String label, int usageStart, int usageEnd) {
        for (int i = 0; i < lines.size(); i++) {
            if (usageStart >= 0 && i >= usageStart && i < usageEnd) continue;
            String line = lines.get(i);
            if (!hasLabelSeparatorOrEnd(line, label, true)) continue;
            if (isExpiryOrBusinessTimeLine(line)) continue;

            TimeParseResult inline = parseDateTime(line.substring(label.length()));
            if (inline.timestamp > 0L) return inline;

            for (int j = i + 1; j < Math.min(lines.size(), i + 3); j++) {
                if (usageStart >= 0 && j >= usageStart && j < usageEnd) break;
                String next = lines.get(j);
                if (containsAnyExactOrPrefix(next, TIME_FIELD_STOPS) || isExpiryOrBusinessTimeLine(next)) {
                    break;
                }
                TimeParseResult parsed = parseDateTime(next);
                if (parsed.timestamp > 0L) return parsed;
            }
        }
        return TimeParseResult.NONE;
    }

    private static boolean isExpiryOrBusinessTimeLine(String line) {
        return line.contains("有效日期")
                || line.contains("有效期")
                || line.contains("到期")
                || line.contains("过期")
                || line.contains("营业中")
                || line.contains("营业时间");
    }

    private static TimeParseResult parseDateTime(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty() || isExpiryOrBusinessTimeLine(s)) return TimeParseResult.NONE;
        Matcher secMatcher = DATE_TIME_SECONDS.matcher(s);
        if (secMatcher.find()) {
            String norm = secMatcher.group(1) + "-" + secMatcher.group(2) + "-" + secMatcher.group(3)
                    + " " + secMatcher.group(4);
            long ms = tryParseDate(norm, "yyyy-M-d H:mm:ss");
            if (ms > 0L) {
                return new TimeParseResult(ms, ConfirmDedupPolicy.TIME_PRECISION_SECOND);
            }
        }
        Matcher minMatcher = DATE_TIME_MINUTES.matcher(s);
        if (minMatcher.find()) {
            String norm = minMatcher.group(1) + "-" + minMatcher.group(2) + "-" + minMatcher.group(3)
                    + " " + minMatcher.group(4);
            long ms = tryParseDate(norm, "yyyy-M-d H:mm");
            if (ms > 0L) {
                return new TimeParseResult(ms, ConfirmDedupPolicy.TIME_PRECISION_MINUTE);
            }
        }
        return TimeParseResult.NONE;
    }

    private static long tryParseDate(String text, String pattern) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat(pattern, Locale.ROOT);
            sdf.setLenient(false);
            Date date = sdf.parse(text);
            return date == null ? 0L : date.getTime();
        } catch (ParseException e) {
            return 0L;
        }
    }

    /**
     * 优先从门店卡片（紧邻「营业中 / 休息中」）提取店铺名，其次显式商户字段，再次「适用门店 / 导航」前邻行。
     * 严格过滤距你位置、门牌地址、会员/评价卡片噪声。
     */
    private static String extractMerchant(List<String> lines) {
        int limit = findFirstIndex(lines, new String[]{"团购详情", "使用须知", "猜你喜欢", "为你推荐"});

        for (int i = 0; i < limit; i++) {
            if (!BUSINESS_HOURS_LINE.matcher(lines.get(i)).find()) continue;
            for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
                String cand = stripTrailingArrows(lines.get(j));
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }

        String labeled = extractLabeledMerchant(lines, limit);
        if (!labeled.isEmpty()) return labeled;

        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (!"导航".equals(line) && !"联系商家".equals(line)
                    && !APPLICABLE_STORE_COUNT.matcher(line).find()) {
                continue;
            }
            for (int j = i - 1; j >= Math.max(0, i - 6); j--) {
                String prev = lines.get(j);
                if (BUSINESS_HOURS_LINE.matcher(prev).find()
                        || isDistanceLine(prev)
                        || looksLikeStoreAddressLine(prev)
                        || "导航".equals(prev)
                        || "联系商家".equals(prev)) {
                    continue;
                }
                String cand = stripTrailingArrows(prev);
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }
        return "";
    }

    private static String extractLabeledMerchant(List<String> lines, int limit) {
        String[] labels = {"店铺名称", "商户全称", "门店名称", "店铺", "商家", "收款方"};
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            for (String label : labels) {
                if (!hasLabelSeparatorOrEnd(line, label, false)) continue;
                String inline = stripTrailingArrows(line.substring(label.length())
                        .replaceFirst("^[:：\\s]+", "").trim());
                if (isValidMerchantCandidate(inline)) return inline;
                if (i + 1 < limit) {
                    String next = stripTrailingArrows(lines.get(i + 1));
                    if (isValidMerchantCandidate(next)) return next;
                }
            }
        }
        return "";
    }

    private static boolean isValidMerchantCandidate(String cand) {
        if (cand == null || cand.length() < 2 || cand.length() > 40) return false;
        if (isAllowedStatusLine(cand)
                || isDistanceLine(cand)
                || isPiiLine(cand)
                || REVIEW_RATING_TOKEN.matcher(cand).matches()
                || APPLICABLE_STORE_COUNT.matcher(cand).find()
                || BUSINESS_HOURS_LINE.matcher(cand).find()) {
            return false;
        }
        if (looksLikeStoreAddressLine(cand)) return false;
        for (String noise : MERCHANT_NOISE_WORDS) {
            if (cand.contains(noise)) return false;
        }
        return true;
    }

    private static boolean isDistanceLine(String line) {
        return DISTANCE_LINE.matcher(line).find();
    }

    private static boolean looksLikeStoreAddressLine(String line) {
        if (line.isEmpty()) return false;
        if (isDistanceLine(line)) return true;
        return STREET_ADDRESS_PATTERN.matcher(line).find();
    }

    private static boolean isPiiLine(String line) {
        if (line.isEmpty()) return false;
        if (isDistanceLine(line)) return true;
        if (MASKED_PHONE.matcher(line).find() || PLAIN_PHONE.matcher(line).find()) return true;
        return containsAny(line, PII_LABELS);
    }

    private static String truncateSourceText(String text) {
        if (text == null || text.length() <= MAX_SOURCE_TEXT_LENGTH) {
            return text == null ? "" : text;
        }
        int cut = text.lastIndexOf('\n', MAX_SOURCE_TEXT_LENGTH);
        return cut > 0 ? text.substring(0, cut) : text.substring(0, MAX_SOURCE_TEXT_LENGTH);
    }

    private static int findFirstIndex(List<String> lines, String[] stops) {
        return findFirstIndexAfter(lines, 0, stops);
    }

    private static int findFirstIndexAfter(List<String> lines, int start, String[] stops) {
        for (int i = start; i < lines.size(); i++) {
            if (containsAnyExactOrPrefix(lines.get(i), stops)) return i;
        }
        return lines.size();
    }

    private static int indexOfPrefix(List<String> lines, String prefix, int limit) {
        for (int i = 0; i < Math.min(limit, lines.size()); i++) {
            String line = lines.get(i);
            if (line.equals(prefix) || line.startsWith(prefix)) return i;
        }
        return -1;
    }

    private static boolean isLabel(String line, String label) {
        return line.equals(label) || line.equals(label + ":") || line.equals(label + "：");
    }

    private static boolean hasLabelSeparatorOrEnd(String line, String label, boolean allowDigit) {
        if (!line.startsWith(label)) return false;
        if (line.length() == label.length()) return true;
        char next = line.charAt(label.length());
        return next == ':' || next == '：' || Character.isWhitespace(next)
                || (allowDigit && Character.isDigit(next));
    }

    private static boolean containsAnyExactOrPrefix(String line, String[] tokens) {
        for (String token : tokens) {
            if (line.equals(token) || line.startsWith(token)) return true;
        }
        return false;
    }

    private static boolean containsAny(String line, String[] tokens) {
        for (String token : tokens) {
            if (line.contains(token)) return true;
        }
        return false;
    }

    private static boolean isExactIn(String value, String[] tokens) {
        for (String token : tokens) {
            if (token.equals(value)) return true;
        }
        return false;
    }

    private static boolean containsDiscountWord(String line) {
        for (String word : DISCOUNT_WORDS) {
            if (line.contains(word)) return true;
        }
        return false;
    }

    private static boolean isPrecededByMinus(String text, int idx) {
        for (int i = idx - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;
            return c == '-' || c == '−';
        }
        return false;
    }

    private static String stripDecor(String raw) {
        if (raw == null) return "";
        String s = LEADING_DECOR.matcher(raw.trim()).replaceAll("");
        return TRAILING_DECOR.matcher(s).replaceAll("").trim();
    }

    private static String stripTrailingCountBadge(String s) {
        return TRAILING_COUNT_BADGE.matcher(s).replaceAll("").trim();
    }

    private static String stripTrailingArrows(String s) {
        return s.replaceAll("[\\s>›》]+$", "").trim();
    }

    private static long parseNonNegativeCents(String rawNum) {
        if (rawNum == null) return -1L;
        String clean = rawNum.replace(",", "").trim();
        if (clean.isEmpty()) return -1L;
        try {
            double val = Double.parseDouble(clean);
            if (val < 0d || Double.isNaN(val) || Double.isInfinite(val)) return -1L;
            return Math.round(val * 100d);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static String safeJoinLines(List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String raw : lines) {
            if (raw == null) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(raw);
        }
        return sb.toString();
    }

    private static final class TimeParseResult {
        static final TimeParseResult NONE = new TimeParseResult(0L, 0);
        final long timestamp;
        final int precision;

        TimeParseResult(long timestamp, int precision) {
            this.timestamp = timestamp;
            this.precision = precision;
        }
    }
}
