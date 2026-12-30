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
 * 淘宝 / 天猫订单详情页专属解析器（纯 Java、零 Android 依赖，可 JVM 单测）。
 *
 * <p>放行策略（与已确认口径一致）：</p>
 * <ul>
 *   <li>仅放行存在唯一订单号（支持折叠态「订单信息 共N项」旁订单号与展开态「订单编号 / 订单号」）的单笔订单详情页；</li>
 *   <li>放行所有已付款履约中及终态（待发货、已发货、运输中、待收货、已签收*、部分退款*、交易成功、已完成等）；</li>
 *   <li>拦截密码/生物验证、待付款、交易关闭、已取消及非部分退款的全额退款页，忽略「极速退款 / 平均2小时退款 / 申请售后」等非终态干扰词；</li>
 *   <li>部分退款页保留原「实付款」金额，并透传 {@code partialRefund} 与退款摘要，交上层备注提示；</li>
 *   <li>锚定「实付款」提取唯一实付金额（忽略商品总价、店铺/平台优惠、共减、红包/淘金币抵扣及订单保障下方推荐区）；</li>
 *   <li>不读取、不存储收货人、手机号、收货地址等个人隐私字段。</li>
 * </ul>
 */
public final class TaobaoOrderDetailParser {

    public static final String PKG_TAOBAO = TaobaoCashierParser.PKG_TAOBAO;
    public static final String PKG_TMALL = TaobaoCashierParser.PKG_TMALL;
    private static final String CHANNEL_TAOBAO = "taobao";
    static final int MAX_SOURCE_TEXT_LENGTH = 4000;

    private static final Pattern ORDER_ID_TOKEN =
            Pattern.compile("(?<!\\d)(\\d{12,32})(?!\\d)");
    private static final Pattern MERGED_LABELED_ORDER_ID =
            Pattern.compile("(?:订单编号|订单号)\\s*[:：]?\\s*(\\d{12,32})(?!\\d)");
    private static final Pattern MERGED_ORDER_INFO_ID =
            Pattern.compile("订单信息\\s*(?:共\\s*\\d+\\s*项)?\\s*[v∨▾^∧>›》]?\\s*[:：]?\\s*(\\d{12,32})(?!\\d)");
    private static final Pattern ITEM_COUNT_BADGE = Pattern.compile("^共\\s*\\d+\\s*项\\s*[v∨▾^∧>›》]?$");
    private static final Pattern SINGLE_ITEM_COUNT = Pattern.compile("共\\s*1\\s*件");
    private static final Pattern MULTI_ITEM_COUNT = Pattern.compile("共\\s*(?:[2-9]|\\d{2,})\\s*件");

    private static final Pattern CURRENCY_AMOUNT =
            Pattern.compile("([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)");
    private static final Pattern CURRENCY_AMOUNT_LINE =
            Pattern.compile("^([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)(?:\\s*(?:明细|价格明细))?[\\s>›》^∧v∨▾↗]*$");
    private static final Pattern PLAIN_YUAN_LINE =
            Pattern.compile("^(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元(?:\\s*(?:明细|价格明细))?[\\s>›》^∧v∨▾↗]*$");
    private static final Pattern PLAIN_NUMBER_LINE =
            Pattern.compile("^(\\d[\\d,]*(?:\\.\\d{1,2})?)(?:\\s*(?:明细|价格明细))?[\\s>›》^∧v∨▾↗]*$");

    private static final Pattern REFUND_CHANNEL_HINT =
            Pattern.compile("([\\u4e00-\\u9fa5A-Za-z0-9()（）]{2,24})渠道\\s*[¥￥]");
    private static final Pattern COUNTDOWN_SUFFIX =
            Pattern.compile("\\s*还剩.*$");
    private static final Pattern STATUS_SPLIT =
            Pattern.compile("[,，、/|]+");
    private static final Pattern LEADING_DECOR =
            Pattern.compile("^[\\s✓✔☑√○⊙•·]+");
    private static final Pattern TRAILING_DECOR =
            Pattern.compile("[\\s!！。>›》^∧v∨▾↗]+$");
    private static final Pattern MASKED_PHONE =
            Pattern.compile("(?:\\+?86[-\\s]?)?1\\d{2}\\*{2,4}\\d{4}");
    private static final Pattern DATE_TIME_SECONDS =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2}:\\d{2})");
    private static final Pattern DATE_TIME_MINUTES =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2})");
    private static final Pattern AVG_REFUND_SUBTITLE =
            Pattern.compile("平均.*退款");

    private static final String[] SECURITY_OR_AUTH_VETO = {
            "请输入支付密码", "输入支付密码", "密码输入框", "使用密码",
            "指纹支付", "面容支付", "指纹验证", "面容验证", "人脸验证",
            "安全键盘", "密码键盘"
    };

    private static final String[] UNPAID_HEADER_VETO = {
            "待付款", "等待买家付款", "待支付", "未付款", "未支付",
            "付款倒计时", "支付倒计时", "剩余支付时间", "请完成支付"
    };

    private static final String[] UNPAID_BUTTON_EXACT = {
            "立即付款", "去付款", "去支付", "立即支付", "确认付款"
    };

    private static final String[] CLOSED_VETO = {
            "交易关闭", "订单关闭", "订单已关闭", "已关闭", "已取消", "订单已取消"
    };

    private static final String[] FULL_REFUND_VETO = {
            "退款成功", "已全额退款", "全额退款", "退货退款成功",
            "退款到账", "钱款已退回", "已退款",
            "退款申请中", "退款处理中", "退款待处理", "等待退款"
    };

    private static final String[] PARTIAL_REFUND_STATUS_TOKENS = {
            "部分退款成功", "已部分退款", "部分退款", "部分退款中"
    };

    private static final String[] ALLOWED_STATUS_TOKENS = {
            "交易成功", "已完成", "交易完成", "支付成功", "付款成功",
            "已付款", "已支付", "买家已付款",
            "已签收", "待确认收货", "等待确认收货", "已确认收货", "待收货",
            "卖家已发货", "已发货", "已揽收", "运输中", "物流运输中", "派送中", "配送中",
            "待发货", "等待卖家发货", "卖家备货中", "商家备货中", "商家已接单",
            "部分退款成功", "已部分退款", "部分退款", "部分退款中"
    };

    private static final String[] SHIPPING_ADDRESS_PREFIXES = {
            "已签收 ", "已签收\t", "已签收:", "已签收：",
            "运输中 ", "派送中 ", "配送中 ", "待收货 ",
            "已揽收 ", "卖家已发货 ", "待发货 "
    };

    private static final String[] OTHER_ID_LABELS = {
            "支付宝交易号", "微信交易号", "交易号", "交易单号",
            "支付单号", "商户单号", "运单号", "物流单号", "快递单号"
    };

    private static final String[] BOTTOM_BUTTON_SKIP = {
            "确认收货", "延长收货", "查看物流", "申请售后", "加入购物车",
            "闲鱼转卖", "再买一单", "客服", "更多", "复制"
    };

    private static final String[] HEADER_END_STOPS = {
            "商品总价", "店铺优惠", "平台优惠", "实付款", "订单信息", "订单保障"
    };

    private static final String[] ORDER_SECTION_STOPS = {
            "订单保障", "凭据", "猜你喜欢", "你可能还喜欢", "看了又看", "更多好货"
    };

    private static final String[] PRICE_WINDOW_STOPS = {
            "商品总价", "店铺优惠", "平台优惠", "订单信息", "订单编号", "订单号",
            "订单保障", "凭据", "交易快照", "退款成功", "实付价", "实付款"
    };

    private static final String[] ORDER_ID_SCAN_STOPS = {
            "订单保障", "凭据", "收货信息", "收货地址", "商品总价",
            "实付款", "实付价", "查看物流", "确认收货", "再买一单", "客服"
    };

    private static final String[] PAY_METHOD_STOPS = {
            "付款时间", "支付时间", "成交时间", "创建时间", "下单时间",
            "发货时间", "收货时间", "订单编号", "订单号", "订单保障",
            "凭据", "交易快照", "实付款", "商品总价"
    };

    private static final String[] REFUND_DETAIL_STOPS = {
            "加入购物车", "申请售后", "商品总价", "店铺优惠", "平台优惠",
            "实付款", "订单信息", "订单保障", "凭据"
    };

    private static final String[] DISCOUNT_PREFIX_WORDS = {
            "共减", "已减", "立减", "满减", "已优惠", "共优惠", "优惠",
            "共省", "已省", "立省", "省", "政府补贴", "国补", "补贴",
            "共抵", "已抵", "红包", "淘金币", "折扣", "减"
    };

    private static final String[] STANDALONE_DISCOUNT_LABELS = {
            "共减", "已减", "立减", "满减", "已优惠", "共优惠", "优惠",
            "共省", "已省", "立省", "政府补贴", "国补", "补贴"
    };

    private static final String[] PRICE_SKIP_LABELS = {
            "优惠解析", "明细", "价格明细", "展开", "收起"
    };

    private static final String[] SHOP_BADGE_EXACT = {
            "淘工厂", "天猫", "天猫超市", "天猫国际", "全球购", "极有家",
            "天天特卖", "淘特", "88VIP", "淘宝", "百亿补贴", "官方",
            "品牌", "自营", "直播中", "进店逛逛", "进店", "进入店铺"
    };

    private static final String[] MERCHANT_NOISE_WORDS = {
            "收货信息", "收货地址", "查看隐私号", "订单信息", "订单编号", "订单号",
            "订单保障", "交易快照", "凭据", "商品总价", "店铺优惠", "平台优惠",
            "实付款", "实付价", "优惠解析", "价格明细", "共减", "共1件",
            "红包", "淘金币", "好评率", "回头客", "客服平均", "退货宝",
            "价保", "极速退款", "假一赔", "无理由", "申请售后", "加入购物车",
            "闲鱼转卖", "确认收货", "延长收货", "查看物流", "再买一单",
            "复制", "客服", "更多", "自动确认", "¥", "￥"
    };

    public static final class Result {
        public final double amount;
        public final String orderId;
        public final String merchant;
        public final String paymentMethodRaw;
        public final String paymentMethod;
        public final long transactionTime;
        public final int timePrecision;
        public final boolean partialRefund;
        public final String refundDetail;
        public final double confidence;

        public Result(double amount, String orderId, String merchant,
                      String paymentMethodRaw, String paymentMethod,
                      long transactionTime, int timePrecision,
                      boolean partialRefund, String refundDetail, double confidence) {
            this.amount = amount;
            this.orderId = orderId == null ? "" : orderId;
            this.merchant = merchant == null ? "" : merchant;
            this.paymentMethodRaw = paymentMethodRaw == null ? "" : paymentMethodRaw;
            this.paymentMethod = paymentMethod == null ? "" : paymentMethod;
            this.transactionTime = transactionTime;
            this.timePrecision = timePrecision;
            this.partialRefund = partialRefund;
            this.refundDetail = refundDetail == null ? "" : refundDetail;
            this.confidence = confidence;
        }
    }

    private TaobaoOrderDetailParser() {
    }

    public static boolean isTaobaoPackage(String pkg) {
        return TaobaoCashierParser.isTaobaoPackage(pkg);
    }

    public static String resolveAppName(String pkg) {
        return PKG_TMALL.equals(pkg) ? "天猫" : "淘宝";
    }

    /** 构建淘宝/天猫订单详情确认弹窗数据（纯 Java 可单测，sourceText 自动过滤隐私行）。 */
    public static AutoTrackConfirmItem buildConfirmItem(
            Result parsed, List<String> lines, String pkg, long nowMs) {
        if (parsed == null) return null;
        String resolvedPkg = (pkg == null || pkg.isEmpty()) ? PKG_TAOBAO : pkg;
        String baseName = parsed.merchant.isEmpty() ? "淘宝购物" : parsed.merchant;
        String remark = parsed.partialRefund ? baseName + "（部分退款）" : baseName;
        String note = "";
        if (parsed.partialRefund) {
            note = parsed.refundDetail.isEmpty() ? "部分退款" : "部分退款：" + parsed.refundDetail;
        }
        AutoTrackConfirmItem item = new AutoTrackConfirmItem();
        item.amount = parsed.amount;
        item.type = 0;
        item.category = "购物";
        item.merchant = parsed.merchant;
        item.summary = remark;
        item.remark = remark;
        item.appName = resolveAppName(resolvedPkg);
        item.note = note;
        item.payMethodRaw = parsed.paymentMethod;
        item.fingerprintOrderId = parsed.orderId;
        item.transactionTime = parsed.transactionTime > 0L ? parsed.transactionTime : nowMs;
        item.fingerprintTimePrecision = parsed.timePrecision;
        item.packageName = resolvedPkg;
        item.sourceText = truncateSourceText(String.join("\n", filterPiiLines(lines)));
        item.confidence = parsed.confidence;
        return item;
    }

    /** 过滤收货地址、脱敏手机号与「查看隐私号」等隐私行；先按换行拆分，避免合并节点误删状态行或漏滤地址行。 */
    public static List<String> filterPiiLines(List<String> lines) {
        List<String> out = new ArrayList<>();
        for (String line : normalizeLines(lines)) {
            if (isPiiLine(line) || isShippingAddressLine(line)) continue;
            out.add(line);
        }
        return out;
    }

    private static String truncateSourceText(String text) {
        if (text == null || text.length() <= MAX_SOURCE_TEXT_LENGTH) {
            return text == null ? "" : text;
        }
        int cut = text.lastIndexOf('\n', MAX_SOURCE_TEXT_LENGTH);
        if (cut <= 0) {
            return text.substring(0, MAX_SOURCE_TEXT_LENGTH);
        }
        return text.substring(0, cut);
    }

    /**
     * 判断页面是否属于单笔淘宝/天猫订单详情页（唯一订单号 + 订单详情结构锚点，排除列表页）。
     * 用于在专有解析器内拦住待付款、交易关闭、全额退款或金额冲突页，避免漏到通用兜底误抓。
     */
    public static boolean looksLikeOrderDetailPage(List<String> lines) {
        List<String> norm = normalizeLines(lines);
        if (norm.isEmpty()) return false;
        if (ParsedBill.isBillListPage(safeJoinLines(norm))) return false;
        return !extractUniqueOrderId(norm).isEmpty() && hasOrderDetailAnchor(norm);
    }

    public static Result parse(List<String> lines) {
        List<String> norm = normalizeLines(lines);
        if (norm.isEmpty()) return null;
        if (ParsedBill.isBillListPage(safeJoinLines(norm))) return null;

        String orderId = extractUniqueOrderId(norm);
        if (orderId.isEmpty()) return null;

        StatusCheck status = evaluateStatus(norm);
        if (!status.allowed) return null;

        long amountCents = extractUniqueAmountCents(norm);
        if (amountCents <= 0L) return null;

        RefundInfo refundInfo = extractRefundInfo(norm, status.partialRefund);
        String payMethodRaw = extractPaymentMethodRaw(norm);
        if (payMethodRaw.isEmpty() && !refundInfo.channelHint.isEmpty()) {
            payMethodRaw = refundInfo.channelHint;
        }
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
                status.partialRefund,
                refundInfo.detail,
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

    private static boolean hasOrderDetailAnchor(List<String> lines) {
        boolean hasOrderInfo = false;
        for (String line : lines) {
            if (isPiiLine(line)) continue;
            if (line.contains("实付款") || line.contains("实付价")
                    || line.contains("商品总价") || line.contains("订单保障")
                    || line.contains("交易快照") || line.contains("订单编号")
                    || line.contains("订单号")) {
                return true;
            }
            if (line.contains("订单信息")) {
                hasOrderInfo = true;
            }
        }
        if (!hasOrderInfo) return false;
        for (String line : lines) {
            if (line.contains("共") && line.contains("项")) return true;
            if (line.contains("应付款") || line.contains("需付款")
                    || containsAny(line, UNPAID_HEADER_VETO)
                    || containsAny(line, CLOSED_VETO)
                    || containsAny(line, FULL_REFUND_VETO)
                    || line.contains("部分退款")
                    || line.contains("交易成功")
                    || line.contains("已签收")
                    || line.contains("待发货")
                    || line.contains("已发货")
                    || line.contains("待收货")) {
                return true;
            }
        }
        return false;
    }

    private static String extractUniqueOrderId(List<String> lines) {
        int limit = findFirstIndex(lines, ORDER_SECTION_STOPS);
        Set<String> labeledIds = new LinkedHashSet<>();
        Set<String> orderInfoIds = new LinkedHashSet<>();
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (isPiiLine(line)) continue;
            boolean hasLabeled = line.contains("订单编号") || line.contains("订单号");
            boolean hasOrderInfo = line.contains("订单信息");
            if (!hasLabeled && !hasOrderInfo) continue;

            if (hasLabeled) {
                Matcher labeled = MERGED_LABELED_ORDER_ID.matcher(line);
                if (labeled.find()) {
                    labeledIds.add(labeled.group(1));
                    continue;
                }
                int end = Math.min(limit, i + 4);
                for (int j = i + 1; j < end; j++) {
                    String next = lines.get(j);
                    if (isPiiLine(next)) continue;
                    if ("复制".equals(next) || isArrowOnly(next)) continue;
                    if (containsAnyExactOrPrefix(next, ORDER_ID_SCAN_STOPS)) break;
                    if (containsAny(next, OTHER_ID_LABELS)) break;
                    Matcher m = ORDER_ID_TOKEN.matcher(next);
                    if (m.find()) {
                        labeledIds.add(m.group(1));
                        break;
                    }
                }
                continue;
            }

            if (hasOrderInfo) {
                Matcher mergedInfo = MERGED_ORDER_INFO_ID.matcher(line);
                if (mergedInfo.find()) {
                    orderInfoIds.add(mergedInfo.group(1));
                    continue;
                }
                int end = Math.min(limit, i + 5);
                boolean skipNextId = false;
                for (int j = i + 1; j < end; j++) {
                    String next = lines.get(j);
                    if (isPiiLine(next)) continue;
                    if ("复制".equals(next) || isArrowOnly(next) || ITEM_COUNT_BADGE.matcher(next).matches()) {
                        continue;
                    }
                    if (containsAnyExactOrPrefix(next, ORDER_ID_SCAN_STOPS)) break;
                    if (containsAny(next, OTHER_ID_LABELS)) {
                        skipNextId = !ORDER_ID_TOKEN.matcher(next).find();
                        continue;
                    }
                    if (next.contains("订单编号") || next.contains("订单号")) {
                        break;
                    }
                    Matcher m = ORDER_ID_TOKEN.matcher(next);
                    if (m.find()) {
                        if (skipNextId) {
                            skipNextId = false;
                            continue;
                        }
                        orderInfoIds.add(m.group(1));
                        break;
                    }
                    skipNextId = false;
                }
            }
        }
        Set<String> allIds = new LinkedHashSet<>(labeledIds);
        allIds.addAll(orderInfoIds);
        return allIds.size() == 1 ? allIds.iterator().next() : "";
    }

    private static StatusCheck evaluateStatus(List<String> lines) {
        // 1. 密码/生物验证在整页范围最高优先级 fail-closed
        for (String line : lines) {
            if (containsAny(line, SECURITY_OR_AUTH_VETO)) {
                return StatusCheck.DENIED;
            }
        }

        int headerEnd = findFirstIndex(lines, HEADER_END_STOPS);
        int orderSectionEnd = findFirstIndex(lines, ORDER_SECTION_STOPS);
        if (headerEnd > orderSectionEnd) {
            headerEnd = orderSectionEnd;
        }

        // 2. 先检测状态行内的部分退款标识（允许放行，避免被页内「退款成功 渠道¥x」横幅误拦；不匹配标题子串）
        boolean partialRefund = false;
        for (int i = 0; i < headerEnd; i++) {
            String line = lines.get(i);
            if (isPiiLine(line) || isShippingAddressLine(line) || isShopRefundSubtitleOrTag(line)) continue;
            if (isPartialRefundStatusLine(line)) {
                partialRefund = true;
                break;
            }
        }

        // 3. 待付款 / 交易关闭 / 已取消 否决
        for (int i = 0; i < headerEnd; i++) {
            String line = lines.get(i);
            if (isPiiLine(line)) continue;
            if (containsAny(line, UNPAID_HEADER_VETO)) return StatusCheck.DENIED;
            if (line.length() <= 24 && containsAny(line, CLOSED_VETO)) return StatusCheck.DENIED;
        }
        for (int i = 0; i < lines.size(); i++) {
            String clean = stripDecor(lines.get(i));
            if (isExactIn(clean, UNPAID_BUTTON_EXACT)) return StatusCheck.DENIED;
        }

        // 4. 全额退款否决（跳过部分退款页，且不误拦「极速退款 / 平均2小时退款 / 申请售后」）
        if (!partialRefund) {
            for (int i = 0; i < headerEnd; i++) {
                String line = lines.get(i);
                if (isPiiLine(line) || isShopRefundSubtitleOrTag(line)) continue;
                if (containsAny(line, FULL_REFUND_VETO)) return StatusCheck.DENIED;
                String clean = stripDecor(COUNTDOWN_SUFFIX.matcher(line).replaceAll(""));
                if ("退款中".equals(clean)) return StatusCheck.DENIED;
            }
        }

        // 5. 命中已付款履约中或终态（含部分退款）即放行
        if (partialRefund) return StatusCheck.ALLOWED_PARTIAL_REFUND;
        for (int i = 0; i < headerEnd; i++) {
            String line = lines.get(i);
            if (isPiiLine(line) || isExactIn(line, BOTTOM_BUTTON_SKIP)) continue;
            if (isAllowedStatusLine(line)) {
                return StatusCheck.ALLOWED;
            }
        }
        return StatusCheck.DENIED;
    }

    private static boolean isPartialRefundStatusLine(String line) {
        String withoutCountdown = COUNTDOWN_SUFFIX.matcher(line).replaceAll("").trim();
        String clean = stripDecor(withoutCountdown);
        if (clean.isEmpty() || clean.length() > 24) return false;
        String[] segments = STATUS_SPLIT.split(clean);
        for (String seg : segments) {
            String s = stripDecor(seg);
            if (isExactIn(s, PARTIAL_REFUND_STATUS_TOKENS)) return true;
        }
        return false;
    }

    private static boolean isAllowedStatusLine(String line) {
        String withoutCountdown = COUNTDOWN_SUFFIX.matcher(line).replaceAll("").trim();
        String clean = stripDecor(withoutCountdown);
        if (clean.isEmpty() || clean.length() > 24) return false;
        String[] segments = STATUS_SPLIT.split(clean);
        for (String seg : segments) {
            String s = stripDecor(seg);
            if (s.isEmpty() || isExactIn(s, BOTTOM_BUTTON_SKIP)) continue;
            if (isExactIn(s, ALLOWED_STATUS_TOKENS)) return true;
        }
        return false;
    }

    private static boolean isShopRefundSubtitleOrTag(String line) {
        return line.contains("好评率")
                || line.contains("极速退款")
                || AVG_REFUND_SUBTITLE.matcher(line).find();
    }

    private static RefundInfo extractRefundInfo(List<String> lines, boolean partialRefund) {
        if (!partialRefund) return RefundInfo.EMPTY;
        int limit = findFirstIndex(lines, ORDER_SECTION_STOPS);
        int orderInfoIdx = indexOfPrefix(lines, "订单信息", limit);
        if (orderInfoIdx >= 0 && orderInfoIdx < limit) limit = orderInfoIdx;

        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (isPiiLine(line) || isShopRefundSubtitleOrTag(line)) continue;
            String prefix = matchingRefundBannerPrefix(line);
            if (prefix == null) continue;

            String detail = line.substring(prefix.length())
                    .replaceFirst("^[:：，,、\\s]+", "");
            detail = stripTrailingArrows(detail);
            if (detail.isEmpty()) {
                for (int j = i + 1; j < Math.min(limit, i + 3); j++) {
                    String next = stripTrailingArrows(lines.get(j));
                    if (next.isEmpty() || isPiiLine(next)) continue;
                    if (containsAnyExactOrPrefix(next, REFUND_DETAIL_STOPS)) break;
                    detail = next;
                    break;
                }
            }
            if (isPiiLine(detail)) detail = "";
            String channelHint = "";
            Matcher cm = REFUND_CHANNEL_HINT.matcher(detail);
            if (cm.find()) {
                channelHint = cm.group(1).trim();
            }
            if (detail.length() > 40) {
                detail = detail.substring(0, 40).trim();
            }
            return new RefundInfo(detail, channelHint);
        }
        return RefundInfo.EMPTY;
    }

    private static String matchingRefundBannerPrefix(String line) {
        if (line.startsWith("部分退款成功")) return "部分退款成功";
        if (line.startsWith("已部分退款")) return "已部分退款";
        if (line.startsWith("退款成功")) return "退款成功";
        return null;
    }

    private static long extractUniqueAmountCents(List<String> lines) {
        int limit = findFirstIndex(lines, ORDER_SECTION_STOPS);
        int orderInfoIdx = indexOfPrefix(lines, "订单信息", limit);
        if (orderInfoIdx >= 0 && orderInfoIdx < limit) limit = orderInfoIdx;

        boolean hasSingleItem = false;
        boolean hasMultiItem = false;
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (MULTI_ITEM_COUNT.matcher(line).find()) hasMultiItem = true;
            if (SINGLE_ITEM_COUNT.matcher(line).find()) hasSingleItem = true;
        }

        Set<Long> actualPaid = new LinkedHashSet<>();
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (!isActualPaidAnchorLine(line)) continue;
            collectActualPaidInWindow(lines, i, limit, actualPaid);
        }
        Set<Long> itemPaid = collectItemPaidCents(lines, limit);
        if (actualPaid.size() == 1) {
            long actual = actualPaid.iterator().next();
            // 单件订单下交叉校验商品卡「实付价」，冲突则保守跳过避免误入账
            if (hasSingleItem && !hasMultiItem && itemPaid.size() == 1 && !itemPaid.contains(actual)) {
                return -1L;
            }
            return actual;
        }
        if (actualPaid.size() > 1) return -1L;

        // 兜底：仅在明确单件（共1件且非多件）时允许使用唯一的「实付价」
        if (!hasSingleItem || hasMultiItem) return -1L;
        return itemPaid.size() == 1 ? itemPaid.iterator().next() : -1L;
    }

    private static Set<Long> collectItemPaidCents(List<String> lines, int limit) {
        Set<Long> itemPaid = new LinkedHashSet<>();
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (!line.contains("实付价")) continue;
            int idx = line.indexOf("实付价");
            String tail = line.substring(idx + "实付价".length());
            boolean matchedInline = collectNonDiscountCurrencyMatches(tail, itemPaid);
            if (matchedInline || i + 1 >= limit) continue;

            String next = lines.get(i + 1);
            if ("¥".equals(next) || "￥".equals(next)) {
                if (i + 2 < limit) {
                    Matcher nm = PLAIN_NUMBER_LINE.matcher(lines.get(i + 2));
                    if (nm.matches()) {
                        long cents = parseCents(nm.group(1));
                        if (cents > 0L) itemPaid.add(cents);
                    }
                }
                continue;
            }
            if (!containsDiscountWord(next) && !containsAnyExactOrPrefix(next, PRICE_WINDOW_STOPS)) {
                Matcher cm = CURRENCY_AMOUNT_LINE.matcher(next);
                if (cm.matches()) {
                    long cents = parseCents(cm.group(2));
                    if (cents > 0L) itemPaid.add(cents);
                }
            }
        }
        return itemPaid;
    }

    private static boolean isActualPaidAnchorLine(String line) {
        return line.startsWith("实付款")
                || line.equals("实付")
                || line.startsWith("实付:")
                || line.startsWith("实付：")
                || line.startsWith("实付 ");
    }

    private static void collectActualPaidInWindow(List<String> lines, int anchorIdx, int limit, Set<Long> out) {
        int end = Math.min(limit, anchorIdx + 10);
        boolean skipNextCurrency = false;
        for (int j = anchorIdx; j < end; j++) {
            String cur = lines.get(j);
            if (j > anchorIdx && containsAnyExactOrPrefix(cur, PRICE_WINDOW_STOPS)) break;
            if (isPriceSkipLabel(cur)) continue;

            if ("¥".equals(cur) || "￥".equals(cur)) {
                if (j + 1 < end) {
                    Matcher nm = PLAIN_NUMBER_LINE.matcher(lines.get(j + 1));
                    if (nm.matches()) {
                        if (!skipNextCurrency) {
                            long cents = parseCents(nm.group(1));
                            if (cents > 0L) out.add(cents);
                        }
                        skipNextCurrency = false;
                        j++;
                        continue;
                    }
                }
                continue;
            }

            boolean hadCurrencyToken = CURRENCY_AMOUNT.matcher(cur).find();
            if (hadCurrencyToken) {
                if (skipNextCurrency && isPureOrDiscountCurrencyLine(cur)) {
                    skipNextCurrency = false;
                    continue;
                }
                skipNextCurrency = false;
                collectNonDiscountCurrencyMatches(cur, out);
                continue;
            }

            Matcher ym = PLAIN_YUAN_LINE.matcher(cur);
            if (ym.matches()) {
                if (!skipNextCurrency) {
                    long cents = parseCents(ym.group(1));
                    if (cents > 0L) out.add(cents);
                }
                skipNextCurrency = false;
                continue;
            }

            if (isStandaloneDiscountLabel(cur)) {
                skipNextCurrency = true;
            }
        }
    }

    private static boolean collectNonDiscountCurrencyMatches(String text, Set<Long> out) {
        Matcher m = CURRENCY_AMOUNT.matcher(text);
        boolean matched = false;
        while (m.find()) {
            matched = true;
            if (isDiscountPrefixed(text, m.start(1))) continue;
            long cents = parseCents(m.group(2));
            if (cents > 0L) out.add(cents);
        }
        return matched;
    }

    private static boolean isDiscountPrefixed(String text, int symbolStart) {
        int end = symbolStart;
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        if (end == 0) return false;
        char prev = text.charAt(end - 1);
        if (prev == '-' || prev == '−') return true;
        String before = text.substring(0, end);
        for (String word : DISCOUNT_PREFIX_WORDS) {
            if (before.endsWith(word)) return true;
        }
        return false;
    }

    private static boolean isPureOrDiscountCurrencyLine(String line) {
        return CURRENCY_AMOUNT_LINE.matcher(line).matches() || containsDiscountWord(line);
    }

    private static boolean isStandaloneDiscountLabel(String line) {
        String clean = stripTrailingArrows(line);
        if (clean.isEmpty() || clean.length() > 8) return false;
        return isExactIn(clean, STANDALONE_DISCOUNT_LABELS);
    }

    private static boolean isPriceSkipLabel(String line) {
        String clean = stripDecor(line);
        for (String label : PRICE_SKIP_LABELS) {
            if (clean.equals(label)) return true;
        }
        return false;
    }

    private static boolean containsDiscountWord(String line) {
        for (String word : DISCOUNT_PREFIX_WORDS) {
            if (line.contains(word)) return true;
        }
        return false;
    }

    private static String extractMerchant(List<String> lines) {
        int limit = findFirstIndex(lines, HEADER_END_STOPS);
        int orderSectionEnd = findFirstIndex(lines, ORDER_SECTION_STOPS);
        if (limit > orderSectionEnd) limit = orderSectionEnd;

        // 优先：从「88VIP好评率... / 回头客 / 客服平均 / 平均X小时退款」紧邻前 1~3 行提取店铺名
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (!line.contains("好评率") && !line.contains("回头客")
                    && !line.contains("客服平均") && !AVG_REFUND_SUBTITLE.matcher(line).find()) {
                continue;
            }
            for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
                String raw = lines.get(j);
                if (isPiiLine(raw) || isShippingAddressLine(raw)) break;
                String cand = cleanMerchantCandidate(raw);
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }
        // 兜底：从「进店逛逛 / 进店 / 进入店铺 / 直播中」紧邻前 1~3 行提取店铺名
        for (int i = 0; i < limit; i++) {
            String line = stripTrailingArrows(lines.get(i));
            if (!"进店逛逛".equals(line) && !"进店".equals(line)
                    && !"进入店铺".equals(line) && !"直播中".equals(line)) {
                continue;
            }
            for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
                String raw = lines.get(j);
                if (isPiiLine(raw) || isShippingAddressLine(raw)) break;
                String cand = cleanMerchantCandidate(raw);
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }
        return "";
    }

    private static String cleanMerchantCandidate(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return "";
        s = s.replaceFirst("\\s*(?:进店逛逛|进入店铺|进店|直播中)\\s*[>›》]?$", "").trim();
        s = s.replaceFirst("^(?:淘工厂|天猫|淘宝)\\s+", "").trim();
        return stripTrailingArrows(s);
    }

    private static boolean isValidMerchantCandidate(String cand) {
        if (cand == null || cand.length() < 2 || cand.length() > 40) return false;
        if (isPiiLine(cand) || isShippingAddressLine(cand)
                || isExactIn(cand, SHOP_BADGE_EXACT) || isAllowedStatusLine(cand)) {
            return false;
        }
        for (String noise : MERCHANT_NOISE_WORDS) {
            if (cand.contains(noise)) return false;
        }
        return true;
    }

    private static String extractPaymentMethodRaw(List<String> lines) {
        int limit = findFirstIndex(lines, ORDER_SECTION_STOPS);
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            String label = matchingPayMethodLabel(line);
            if (label == null) continue;

            String inline = stripTrailingArrows(
                    line.substring(label.length()).replaceFirst("^[:：\\s]+", ""));
            if (!inline.isEmpty() && !containsAnyExactOrPrefix(inline, PAY_METHOD_STOPS)) {
                return inline;
            }
            for (int j = i + 1; j < Math.min(limit, i + 4); j++) {
                String next = stripTrailingArrows(lines.get(j));
                if (next.isEmpty() || isPiiLine(next)) continue;
                if (containsAnyExactOrPrefix(next, PAY_METHOD_STOPS)) break;
                return next;
            }
        }
        return "";
    }

    private static String matchingPayMethodLabel(String line) {
        if (line.startsWith("支付方式")) return "支付方式";
        if (line.startsWith("付款方式")) return "付款方式";
        if (line.startsWith("交易方式")) return "交易方式";
        return null;
    }

    private static String cleanPaymentMethod(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String canonical = AssetAccountRules.canonicalAssetName(raw, CHANNEL_TAOBAO);
        if (!canonical.isEmpty()) return canonical;
        return AssetAccountRules.canonicalAssetName(raw, "");
    }

    private static TimeParseResult extractOrderTime(List<String> lines) {
        String[] labels = {"付款时间", "支付时间", "成交时间", "创建时间", "下单时间"};
        for (String label : labels) {
            TimeParseResult parsed = extractTimeByLabel(lines, label);
            if (parsed.timestamp > 0L) return parsed;
        }
        return TimeParseResult.NONE;
    }

    private static TimeParseResult extractTimeByLabel(List<String> lines, String label) {
        int limit = findFirstIndex(lines, ORDER_SECTION_STOPS);
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (!line.startsWith(label)) continue;
            TimeParseResult inline = parseDateTime(line.substring(label.length()));
            if (inline.timestamp > 0L) return inline;
            for (int j = i + 1; j < Math.min(limit, i + 3); j++) {
                TimeParseResult parsed = parseDateTime(lines.get(j));
                if (parsed.timestamp > 0L) return parsed;
            }
        }
        return TimeParseResult.NONE;
    }

    private static TimeParseResult parseDateTime(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return TimeParseResult.NONE;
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

    private static int findFirstIndex(List<String> lines, String[] stops) {
        for (int i = 0; i < lines.size(); i++) {
            if (containsAnyExactOrPrefix(lines.get(i), stops)) return i;
        }
        return lines.size();
    }

    private static int indexOfPrefix(List<String> lines, String prefix, int limit) {
        for (int i = 0; i < limit; i++) {
            if (lines.get(i).startsWith(prefix)) return i;
        }
        return -1;
    }

    private static boolean isPiiLine(String line) {
        return line.contains("查看隐私号")
                || line.contains("收货地址")
                || line.contains("收货信息")
                || MASKED_PHONE.matcher(line).find();
    }

    private static boolean isShippingAddressLine(String line) {
        if (isAllowedStatusLine(line)) return false;
        for (String prefix : SHIPPING_ADDRESS_PREFIXES) {
            if (line.startsWith(prefix)) return true;
        }
        return false;
    }

    private static boolean isArrowOnly(String s) {
        return "v".equalsIgnoreCase(s)
                || "∨".equals(s)
                || "▾".equals(s)
                || "^".equals(s)
                || "∧".equals(s)
                || ">".equals(s)
                || "›".equals(s)
                || "》".equals(s);
    }

    private static boolean isExactIn(String value, String[] tokens) {
        for (String token : tokens) {
            if (token.equals(value)) return true;
        }
        return false;
    }

    private static boolean containsAny(String line, String[] tokens) {
        for (String token : tokens) {
            if (line.contains(token)) return true;
        }
        return false;
    }

    private static boolean containsAnyExactOrPrefix(String line, String[] tokens) {
        for (String token : tokens) {
            if (line.equals(token) || line.startsWith(token)) return true;
        }
        return false;
    }

    private static String stripDecor(String s) {
        String out = LEADING_DECOR.matcher(s).replaceAll("");
        return TRAILING_DECOR.matcher(out).replaceAll("").trim();
    }

    private static String stripTrailingArrows(String s) {
        return s.replaceAll("[\\s>›》↗]+$", "").trim();
    }

    private static long parseCents(String rawNum) {
        if (rawNum == null) return -1L;
        String clean = rawNum.replace(",", "").trim();
        if (clean.isEmpty()) return -1L;
        try {
            double val = Double.parseDouble(clean);
            if (!(val > 0d) || Double.isNaN(val) || Double.isInfinite(val)) return -1L;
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

    private static final class StatusCheck {
        static final StatusCheck DENIED = new StatusCheck(false, false);
        static final StatusCheck ALLOWED = new StatusCheck(true, false);
        static final StatusCheck ALLOWED_PARTIAL_REFUND = new StatusCheck(true, true);

        final boolean allowed;
        final boolean partialRefund;

        StatusCheck(boolean allowed, boolean partialRefund) {
            this.allowed = allowed;
            this.partialRefund = partialRefund;
        }
    }

    private static final class RefundInfo {
        static final RefundInfo EMPTY = new RefundInfo("", "");
        final String detail;
        final String channelHint;

        RefundInfo(String detail, String channelHint) {
            this.detail = detail;
            this.channelHint = channelHint;
        }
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
