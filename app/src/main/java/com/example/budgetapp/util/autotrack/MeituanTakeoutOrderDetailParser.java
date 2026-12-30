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
 * 美团外卖订单详情页专属解析器（覆盖 {@code com.sankuai.meituan} 内嵌外卖与独立版
 * {@code com.sankuai.meituan.takeoutnew}；纯 Java、零 Android 依赖，可 JVM 单测）。
 *
 * <p>复用 {@link MeituanOrderDetailParser} 的保守门控模式：</p>
 * <ul>
 *   <li>显式排除团购独有标记（{@code 团购详情 / 使用须知 / N 家适用门店}），避免与团购解析器互相误吞；</li>
 *   <li>要求外卖结构锚点（无订单号视图需 ≥2 项外卖结构锚点 + 订单专属信号；含唯一订单号时仍需 ≥1 项外卖锚点）；</li>
 *   <li>放行已完成 / 已送达 / 已取餐及已付款履约中状态（{@code 商家已接单 / 骑手已接单 / 配送中} 等）；</li>
 *   <li>硬拦截密码验证、全部退款/部分退款/售后、待付款、已取消、已关闭及 {@code ¥0 / ¥0.00} 订单；</li>
 *   <li>严格锚定 {@code 实付 / 实付款 / 实付金额 / 合计实付} 提取唯一正数金额（支持行内
 *       {@code 已优惠¥12 实付¥29} 与整数/小数拆分，忽略菜品价、打包费、配送费、小计与优惠）；</li>
 *   <li>时间优先级 {@code 支付时间 → 付款时间 → 成交时间 → 下单时间 → 创建时间 → 送达时间}
 *       （忽略 {@code 预计送达 / 期望送达 / 营业时间}）；自动过滤收货人、手机号、号码保护与配送地址隐私行。</li>
 * </ul>
 */
public final class MeituanTakeoutOrderDetailParser {

    public static final String PKG_MEITUAN = ChannelRegistry.PKG_MEITUAN;
    public static final String PKG_MEITUAN_WAIMAI = ChannelRegistry.PKG_MEITUAN_WAIMAI;
    private static final String CHANNEL_MEITUAN = "meituan";
    private static final String DEFAULT_MERCHANT_FALLBACK = "美团外卖";
    static final int MAX_SOURCE_TEXT_LENGTH = 4000;

    private static final Pattern ORDER_ID_TOKEN =
            Pattern.compile("(?<!\\d)(\\d{10,32})(?!\\d)");
    private static final Pattern MERGED_LABELED_ORDER_ID =
            Pattern.compile("(?:美团订单号|外卖订单号|订单号码|订单编号|订单号)\\s*[:：]?\\s*(?<!\\d)(\\d{10,32})(?!\\d)");

    private static final Pattern APPLICABLE_STORE_COUNT =
            Pattern.compile("\\d+\\s*家适用门店");
    private static final Pattern QUANTITY_LINE =
            Pattern.compile("^(?:[xX×]\\s*\\d+|数量\\s*[:：]?\\s*\\d+|共\\s*\\d+\\s*件)$");
    private static final Pattern PURE_DIGITS_LINE =
            Pattern.compile("^\\d{1,8}$");

    private static final String PAID_SUFFIX_PATTERN =
            "(?:\\s*[（(][^）)]{0,16}[）)])?\\s*[>›》↗v∨▾^∧]?$";
    private static final Pattern INLINE_ACTUAL_PAID = Pattern.compile(
            "(合计实付|实付款|实付金额|实付)\\s*[:：]?\\s*(?:([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)|(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元)");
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
            "(?:^|[\\s，,、;；\\d])(?:合计实付|实付款|实付金额|实付)(?:\\s*[:：]?\\s*(?:[¥￥]|\\d)|\\s*$)");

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
            "\\d+\\s*[栋幢楼单元室号铺层]|\\d+-\\d+\\s*号|(?:路|街|巷|道|弄)\\s*\\d+|(?:省|市|区|县|街道).{0,16}(?:路|街|巷|道|弄|号|栋|室)");
    private static final Pattern STATUS_LABEL_PREFIX =
            Pattern.compile("^(?:订单状态|当前状态)\\s*[:：]\\s*(.+)$");
    private static final Pattern MERCHANT_TRAILING_ACTIONS =
            Pattern.compile("\\s*(?:联系商家|致电商家|进店)[\\s>›》]*$");

    private static final String[] SECURITY_OR_AUTH_VETO = {
            "请输入支付密码", "输入支付密码", "密码输入框", "使用密码",
            "指纹支付", "面容支付", "指纹验证", "面容验证", "人脸验证",
            "安全键盘", "密码键盘"
    };

    private static final String[] ALLOWED_STATUS_EXACT = {
            "订单已完成", "已完成", "已送达", "订单已送达", "已取餐",
            "交易成功", "交易完成", "支付成功", "付款成功", "已付款", "已支付",
            "商家已接单", "骑手已接单", "骑手正赶往商家", "骑手正在配送",
            "正在配送", "配送中", "备餐中", "商家正在备餐", "商品备货中",
            "待收货", "待取餐", "已发货"
    };

    private static final String[] ORDER_ONLY_VETO_STATUS_EXACT = {
            "参团失败", "拼团失败", "退款成功", "已退款", "退款中", "部分退款",
            "部分退款成功", "已部分退款", "待付款", "待支付", "已取消",
            "订单已取消", "交易关闭", "已关闭", "已失效", "订单已失效"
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
            "已取消", "已关闭", "已失效", "订单已失效"
    };

    private static final String[] UNPAID_OR_CHECKOUT_BUTTON_EXACT = {
            "立即支付", "去支付", "去付款", "立即付款", "确认付款", "提交订单", "去结算"
    };

    private static final String[] OTHER_ID_LABELS = {
            "交易单号", "支付单号", "商户单号", "支付宝交易号", "微信交易号",
            "取餐号", "取餐码", "取单码", "验证码", "核销码", "骑手电话", "快递单号", "物流单号"
    };

    private static final String[] TAKEOUT_ANCHOR_KEYWORDS = {
            "配送费", "打包费", "餐盒费", "美团配送", "商家配送", "美团专送", "美团快送",
            "骑手已接单", "致电骑手", "联系骑手", "骑手正在", "骑手正赶往", "查看骑手照片",
            "预计送达", "期望送达", "送达时间", "订单已送达", "已送达",
            "配送地址", "配送信息", "取餐号", "取餐码", "取单码", "到店自取",
            "放心吃", "准时宝", "食无忧", "号码保护",
            "商品费用", "费用明细", "支付方式/期望时间", "安心闪购", "拼单信息",
            "商品明细", "团购抵扣", "美团订单号"
    };

    private static final String[] HEADER_END_STOPS = {
            "商品详情", "餐品详情", "配送信息", "收货信息", "配送地址", "收货地址",
            "订单信息", "猜测", "猜你喜欢", "为你推荐", "周边推荐", "附近推荐", "更多推荐"
    };

    private static final String[] PRICE_SECTION_STOPS = {
            "配送信息", "收货信息", "配送地址", "收货地址", "联系人", "联系电话",
            "猜你喜欢", "为你推荐", "相似推荐", "周边推荐", "附近推荐", "更多推荐"
    };

    private static final String[] ORDER_INFO_STOPS = {
            "猜你喜欢", "为你推荐", "相似推荐", "周边推荐", "附近推荐", "更多推荐"
    };

    private static final String[] ORDER_ID_SCAN_STOPS = {
            "支付方式", "付款方式", "支付渠道", "下单时间", "支付时间", "付款时间",
            "送达时间", "配送信息", "收货信息", "配送地址", "收货地址",
            "猜你喜欢", "为你推荐", "周边推荐", "附近推荐", "更多推荐"
    };

    private static final String[] PAY_METHOD_STOPS = {
            "支付时间", "付款时间", "成交时间", "下单时间", "创建时间", "送达时间",
            "美团订单号", "订单号码", "订单编号", "订单号", "外卖订单号",
            "配送信息", "收货信息", "配送地址", "收货地址",
            "猜你喜欢", "为你推荐", "更多推荐"
    };

    private static final String[] TIME_FIELD_STOPS = {
            "支付时间", "付款时间", "成交时间", "下单时间", "创建时间", "送达时间",
            "预计送达", "期望送达", "美团订单号", "订单号码", "订单编号", "订单号", "外卖订单号",
            "支付方式", "付款方式", "配送方式", "配送地址", "收货地址",
            "配送信息", "收货信息", "猜你喜欢", "为你推荐", "更多推荐"
    };

    private static final String[] DISCOUNT_WORDS = {
            "已优惠", "共优惠", "共减", "已减", "立减", "满减", "优惠", "红包", "券后"
    };

    private static final String[] PII_ADDRESS_BLOCK_LABELS = {
            "配送地址", "收货地址", "收货信息", "收货人", "联系人", "联系电话"
    };

    private static final String[] PII_INLINE_LABELS = {
            "号码保护", "查看隐私号", "隐私号保护"
    };

    private static final String[] PII_BLOCK_STOPS = {
            "配送服务", "骑手", "美团配送", "商家配送", "美团专送", "美团快送",
            "订单信息", "美团订单号", "订单号码", "订单编号", "订单号", "外卖订单号",
            "下单时间", "支付时间", "付款时间", "支付方式", "付款方式", "支付方式/期望时间",
            "打包费", "餐盒费", "配送费", "小计", "实付", "实付款", "实付金额", "合计实付",
            "商品费用", "费用明细", "安心闪购", "专属权益",
            "商品详情", "餐品详情", "商品明细", "查看更多", "猜你喜欢", "为你推荐", "更多推荐", "再来一单"
    };

    private static final String[] MERCHANT_NOISE_EXACT = {
            "更多", "收藏", "默认", "联系", "地址", "复制", "评价", "催单",
            "订单详情", "查看更多", "查看详情", "查看权益", "查看进度"
    };

    private static final String[] MERCHANT_NOISE_WORDS = {
            "美团外卖", "感谢您", "订单已完成", "已完成", "已送达", "已取餐",
            "商家已接单", "骑手已接单", "骑手正", "配送中", "正在配送", "备餐中",
            "待付款", "待支付", "已取消", "已关闭", "支付超时", "退款成功", "已退款", "退款中",
            "联系商家", "致电商家", "致电骑手", "联系骑手", "查看骑手照片", "申请退款", "退款/售后",
            "再来一单", "查看详情", "查看进度", "查看权益", "查看更多", "更多推荐",
            "打赏骑手", "修改地址", "商品费用", "费用明细", "商品明细",
            "安心闪购", "专属权益", "普通会员", "黄金会员", "铂金会员", "黑钻会员",
            "本单成长值", "成长值", "服务保障中", "保障已结束", "保障中",
            "拼单信息", "拼单成功", "取单码", "团购抵扣", "新人特价", "7天无理由退货",
            "放心吃", "准时宝", "食无忧", "超时赔付", "号码保护", "支付方式/期望时间",
            "配送费", "打包费", "餐盒费", "美团配送", "商家配送", "美团专送", "美团快送",
            "预计送达", "期望送达", "送达时间", "配送信息", "配送地址", "收货地址", "收货信息",
            "订单信息", "美团订单号", "订单号码", "订单编号", "外卖订单号",
            "下单时间", "支付时间", "付款时间",
            "支付方式", "付款方式", "实付", "实付款", "小计", "已优惠", "共减", "满减", "红包",
            "营业中", "休息中", "距你", "¥", "￥"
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

    private MeituanTakeoutOrderDetailParser() {
    }

    public static boolean isMeituanPackage(String pkg) {
        return PKG_MEITUAN.equals(pkg) || (pkg != null && pkg.startsWith(PKG_MEITUAN + "."));
    }

    public static String resolveAppName(String pkg) {
        return DEFAULT_MERCHANT_FALLBACK;
    }

    /** 构建美团外卖订单详情确认弹窗数据（纯 Java 可单测，sourceText 自动过滤隐私行）。 */
    public static AutoTrackConfirmItem buildConfirmItem(
            Result parsed, List<String> lines, String pkg, long nowMs) {
        if (parsed == null) return null;
        String resolvedPkg = (pkg == null || pkg.isEmpty()) ? PKG_MEITUAN_WAIMAI : pkg;
        String remark = parsed.merchant.isEmpty() ? DEFAULT_MERCHANT_FALLBACK : parsed.merchant;
        AutoTrackConfirmItem item = new AutoTrackConfirmItem();
        item.amount = parsed.amount;
        item.type = 0;
        item.category = "餐饮";
        item.merchant = parsed.merchant;
        item.summary = remark;
        item.remark = remark;
        item.appName = resolveAppName(resolvedPkg);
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

    /** 过滤配送地址、收货信息、联系人、手机号、号码保护与用户距离等隐私行。 */
    public static List<String> filterPiiLines(List<String> lines) {
        List<String> out = new ArrayList<>();
        int skipFollowUp = 0;
        for (String line : normalizeLines(lines)) {
            if (skipFollowUp > 0) {
                if (containsAnyExactOrPrefix(line, PII_BLOCK_STOPS)) {
                    skipFollowUp = 0;
                } else {
                    skipFollowUp--;
                    continue;
                }
            }
            if (isDistanceLine(line)) {
                skipFollowUp = 1;
                continue;
            }
            if (containsAnyExactOrPrefix(line, PII_ADDRESS_BLOCK_LABELS)) {
                skipFollowUp = 4;
                continue;
            }
            if (isInlinePiiLine(line) || STREET_ADDRESS_PATTERN.matcher(line).find()) continue;
            out.add(line);
        }
        return out;
    }

    /**
     * 判断页面是否属于单笔美团外卖订单详情页。
     * 命中退款成功、¥0、金额冲突、待付款或已取消页时返回 true 以阻断通用兜底误抓菜品/原价。
     */
    public static boolean looksLikeOrderDetailPage(List<String> lines) {
        List<String> norm = normalizeLines(lines);
        if (norm.isEmpty()) return false;
        if (hasGroupBuyOnlyMarker(norm)) return false;
        if (ParsedBill.isBillListPage(safeJoinLines(norm))) return false;
        Set<String> orderIds = collectDistinctOrderIds(norm);
        if (orderIds.size() > 1) return false;
        return hasTakeoutOrderDetailAnchor(norm, orderIds.size() == 1);
    }

    public static Result parse(List<String> lines) {
        List<String> norm = normalizeLines(lines);
        if (norm.isEmpty()) return null;
        if (hasGroupBuyOnlyMarker(norm)) return null;
        if (ParsedBill.isBillListPage(safeJoinLines(norm))) return null;

        Set<String> orderIds = collectDistinctOrderIds(norm);
        if (orderIds.size() > 1) return null;
        boolean hasUniqueOrderId = orderIds.size() == 1;
        if (!hasTakeoutOrderDetailAnchor(norm, hasUniqueOrderId)) return null;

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
                if (!trimmed.isEmpty()) out.add(trimmed);
            }
        }
        return out;
    }

    private static boolean hasGroupBuyOnlyMarker(List<String> lines) {
        for (String line : lines) {
            if (line.equals("团购详情") || line.startsWith("团购详情")
                    || line.equals("使用须知") || line.startsWith("使用须知")
                    || APPLICABLE_STORE_COUNT.matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasTakeoutOrderDetailAnchor(List<String> lines, boolean hasUniqueOrderId) {
        Set<String> takeoutSignals = new LinkedHashSet<>();
        boolean hasOrderOnlySignal = false;
        boolean hasCheckoutButton = false;

        for (String line : lines) {
            if (isInlinePiiLine(line)) continue;
            for (String kw : TAKEOUT_ANCHOR_KEYWORDS) {
                if (line.contains(kw)) {
                    takeoutSignals.add(kw);
                }
            }
            if (ANCHORED_ACTUAL_PAID_SIGNAL.matcher(line).find()
                    || isOrderOnlyStatusLine(line)) {
                hasOrderOnlySignal = true;
            }
            String clean = stripDecor(line);
            if ("提交订单".equals(clean) || "去结算".equals(clean)) {
                hasCheckoutButton = true;
            }
        }

        if (hasUniqueOrderId) {
            return !takeoutSignals.isEmpty();
        }
        if (hasCheckoutButton) return false;
        return takeoutSignals.size() >= 2 && hasOrderOnlySignal;
    }

    private static boolean isOrderOnlyStatusLine(String line) {
        String clean = stripDecor(line);
        if (clean.isEmpty() || clean.length() > 16) return false;
        return isExactIn(clean, ALLOWED_STATUS_EXACT)
                || isExactIn(clean, ORDER_ONLY_VETO_STATUS_EXACT);
    }

    private static Set<String> collectDistinctOrderIds(List<String> lines) {
        int limit = findFirstIndex(lines, ORDER_INFO_STOPS);
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (isInlinePiiLine(line)) continue;
            boolean hasLabel = line.contains("美团订单号") || line.contains("外卖订单号")
                    || line.contains("订单号码") || line.contains("订单编号") || line.contains("订单号");
            if (!hasLabel) continue;
            if (containsAny(line, OTHER_ID_LABELS)
                    && !line.contains("美团订单号")
                    && !line.contains("订单号码") && !line.contains("订单编号")) {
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
        for (String line : lines) {
            if (containsAny(line, SECURITY_OR_AUTH_VETO)) return false;
        }
        for (String line : lines) {
            if (isExactIn(stripDecor(line), UNPAID_OR_CHECKOUT_BUTTON_EXACT)) return false;
        }

        int headerEnd = findFirstIndex(lines, HEADER_END_STOPS);
        StringBuilder filteredEvidence = new StringBuilder();
        for (int i = 0; i < headerEnd; i++) {
            String line = lines.get(i);
            if (isInlinePiiLine(line) || containsAnyExactOrPrefix(line, PII_ADDRESS_BLOCK_LABELS)) {
                continue;
            }
            if (containsAny(line, NON_TERMINAL_OR_REFUND_VETO)) return false;
            if (isBenignPolicyOrActionLine(line)) continue;
            if (filteredEvidence.length() > 0) filteredEvidence.append('\n');
            filteredEvidence.append(line);
        }

        int orderInfoIdx = indexOfPrefix(lines, "订单信息", lines.size());
        if (orderInfoIdx >= 0) {
            int orderInfoEnd = findFirstIndexAfter(lines, orderInfoIdx + 1, ORDER_INFO_STOPS);
            for (int i = orderInfoIdx + 1; i < orderInfoEnd; i++) {
                Matcher sm = STATUS_LABEL_PREFIX.matcher(lines.get(i));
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
            if (isInlinePiiLine(line) || isBenignPolicyOrActionLine(line)) continue;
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

    private static boolean isAllowedStatusLine(String raw) {
        String clean = stripDecor(raw);
        if (clean.isEmpty() || clean.length() > 16) return false;
        return isExactIn(clean, ALLOWED_STATUS_EXACT);
    }

    private static boolean isBenignPolicyOrActionLine(String line) {
        String clean = stripDecor(line);
        if ("申请退款".equals(clean) || "退款/售后".equals(clean)) return true;
        return line.contains("放心吃")
                || line.contains("准时宝")
                || line.contains("食无忧")
                || line.contains("超时赔付")
                || line.contains("随时退")
                || line.contains("过期自动退");
    }

    /**
     * 严格仅提取锚定在「实付款 / 实付金额 / 合计实付」或「实付」的金额。
     * 订单级「实付款 / 实付金额 / 合计实付」优先级高于商品行「实付」（如闪购商品券抵扣后
     * 商品行显示「实付 ¥0」，订单合计显示「实付款 ¥1」）。
     * 若命中 ¥0、无匹配或同级存在多个不同实付值冲突，返回 -1。
     */
    private static long extractUniqueActualPaidCents(List<String> lines) {
        Set<Long> orderLevelPaid = new LinkedHashSet<>();
        Set<Long> plainPaid = new LinkedHashSet<>();

        int priceEnd = findFirstIndex(lines, PRICE_SECTION_STOPS);
        collectActualPaidInRange(lines, 0, priceEnd, orderLevelPaid, plainPaid);

        int orderInfoIdx = indexOfPrefix(lines, "订单信息", lines.size());
        if (orderInfoIdx >= 0 && orderInfoIdx >= priceEnd) {
            int orderInfoEnd = findFirstIndexAfter(lines, orderInfoIdx + 1, ORDER_INFO_STOPS);
            collectActualPaidInRange(lines, orderInfoIdx + 1, orderInfoEnd, orderLevelPaid, plainPaid);
        }

        Set<Long> chosen = !orderLevelPaid.isEmpty() ? orderLevelPaid : plainPaid;
        if (chosen.contains(-1L) || chosen.size() != 1) return -1L;
        long cents = chosen.iterator().next();
        return cents > 0L ? cents : -1L;
    }

    private static void collectActualPaidInRange(List<String> lines, int start, int end,
                                                 Set<Long> orderLevelOut, Set<Long> plainOut) {
        for (int i = start; i < end; i++) {
            String line = lines.get(i);
            if (!ANCHORED_ACTUAL_PAID_SIGNAL.matcher(line).find()) continue;

            Matcher inline = INLINE_ACTUAL_PAID.matcher(line);
            boolean matchedInline = false;
            while (inline.find()) {
                String label = inline.group(1);
                String currency = inline.group(2);
                if (currency != null && isPrecededByMinus(line, inline.start(2))) continue;
                String rawNum = currency != null ? inline.group(3) : inline.group(4);
                Set<Long> target = isOrderLevelPaidLabel(label) ? orderLevelOut : plainOut;
                if (currency != null && isOnlyTrailingDecor(line.substring(inline.end()))) {
                    rawNum = combineSplitFractionIfPresent(lines, i, end, rawNum);
                    if (rawNum == null) {
                        target.add(-1L);
                        return;
                    }
                }
                long cents = parseNonNegativeCents(rawNum);
                if (cents >= 0L) {
                    target.add(cents);
                    matchedInline = true;
                }
            }
            if (matchedInline) continue;

            if (!isExactPaidLabel(line)) continue;
            Set<Long> target = isOrderLevelPaidLabel(stripLabelColon(line)) ? orderLevelOut : plainOut;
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
                                target.add(-1L);
                                return;
                            }
                            long cents = parseNonNegativeCents(num);
                            if (cents >= 0L) target.add(cents);
                        }
                    }
                    break;
                }
                Matcher cm = CURRENCY_AMOUNT_LINE.matcher(next);
                if (cm.matches()) {
                    String num = combineSplitFractionIfPresent(lines, j, end, cm.group(2));
                    if (num == null) {
                        target.add(-1L);
                        return;
                    }
                    long cents = parseNonNegativeCents(num);
                    if (cents >= 0L) target.add(cents);
                    break;
                }
                Matcher ym = PLAIN_YUAN_LINE.matcher(next);
                if (ym.matches()) {
                    long cents = parseNonNegativeCents(ym.group(1));
                    if (cents >= 0L) target.add(cents);
                    break;
                }
                break;
            }
        }
    }

    private static boolean isOrderLevelPaidLabel(String bareLabel) {
        return "实付款".equals(bareLabel)
                || "实付金额".equals(bareLabel)
                || "合计实付".equals(bareLabel);
    }

    private static String stripLabelColon(String line) {
        if (line.endsWith(":") || line.endsWith("：")) {
            return line.substring(0, line.length() - 1).trim();
        }
        return line;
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

    private static boolean isExactPaidLabel(String line) {
        return isLabel(line, "实付") || isLabel(line, "实付款")
                || isLabel(line, "实付金额") || isLabel(line, "合计实付");
    }

    private static String extractPaymentMethodRaw(List<String> lines) {
        int limit = findFirstIndex(lines, ORDER_INFO_STOPS);
        String[] labels = {"支付方式", "付款方式", "支付渠道"};
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            for (String label : labels) {
                if (!hasLabelSeparatorOrEnd(line, label, false)) continue;
                String inline = stripTrailingArrows(line.substring(label.length())
                        .replaceFirst("^[:：\\s]+", "").trim());
                if (!inline.isEmpty()) return inline;

                for (int j = i + 1; j < Math.min(limit, i + 3); j++) {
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

    /** 时间优先级：支付时间 → 付款时间 → 成交时间 → 下单时间 → 创建时间 → 送达时间（忽略预计/期望送达）。 */
    private static TimeParseResult extractOrderTime(List<String> lines) {
        String[] labels = {"支付时间", "付款时间", "成交时间", "下单时间", "创建时间", "送达时间"};
        for (String label : labels) {
            TimeParseResult parsed = extractTimeByLabel(lines, label);
            if (parsed.timestamp > 0L) return parsed;
        }
        return TimeParseResult.NONE;
    }

    private static TimeParseResult extractTimeByLabel(List<String> lines, String label) {
        int limit = findFirstIndex(lines, ORDER_INFO_STOPS);
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (!hasLabelSeparatorOrEnd(line, label, true)) continue;
            if (isEstimatedOrBusinessTimeLine(line)) continue;

            TimeParseResult inline = parseDateTime(line.substring(label.length()));
            if (inline.timestamp > 0L) return inline;

            for (int j = i + 1; j < Math.min(limit, i + 3); j++) {
                String next = lines.get(j);
                if (containsAnyExactOrPrefix(next, TIME_FIELD_STOPS)
                        || isEstimatedOrBusinessTimeLine(next)) {
                    break;
                }
                TimeParseResult parsed = parseDateTime(next);
                if (parsed.timestamp > 0L) return parsed;
            }
        }
        return TimeParseResult.NONE;
    }

    private static boolean isEstimatedOrBusinessTimeLine(String line) {
        return line.contains("预计送达")
                || line.contains("期望送达")
                || line.contains("尽快送达")
                || line.contains("有效日期")
                || line.contains("有效期")
                || line.contains("到期")
                || line.contains("营业中")
                || line.contains("营业时间");
    }

    private static TimeParseResult parseDateTime(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty() || isEstimatedOrBusinessTimeLine(s)) return TimeParseResult.NONE;
        Matcher secMatcher = DATE_TIME_SECONDS.matcher(s);
        if (secMatcher.find()) {
            String norm = secMatcher.group(1) + "-" + secMatcher.group(2) + "-" + secMatcher.group(3)
                    + " " + secMatcher.group(4);
            long ms = tryParseDate(norm, "yyyy-M-d H:mm:ss");
            if (ms > 0L) return new TimeParseResult(ms, ConfirmDedupPolicy.TIME_PRECISION_SECOND);
        }
        Matcher minMatcher = DATE_TIME_MINUTES.matcher(s);
        if (minMatcher.find()) {
            String norm = minMatcher.group(1) + "-" + minMatcher.group(2) + "-" + minMatcher.group(3)
                    + " " + minMatcher.group(4);
            long ms = tryParseDate(norm, "yyyy-M-d H:mm");
            if (ms > 0L) return new TimeParseResult(ms, ConfirmDedupPolicy.TIME_PRECISION_MINUTE);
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

    private static String extractMerchant(List<String> lines) {
        int limit = findFirstIndex(lines, PRICE_SECTION_STOPS);

        // 1. 显式商户字段优先
        String labeled = extractLabeledMerchant(lines, limit);
        if (!labeled.isEmpty()) return labeled;

        // 2. 紧随「商品费用 / 拼单成功 / 拼单信息」或「取单码+号码」之后的店铺名
        for (int i = 0; i < limit; i++) {
            String clean = stripDecor(lines.get(i));
            if (!"商品费用".equals(clean) && !"拼单成功".equals(clean) && !"拼单信息".equals(clean)
                    && !"取单码".equals(clean)) {
                continue;
            }
            for (int j = i + 1; j < Math.min(limit, i + 4); j++) {
                String cand = cleanMerchantCandidate(lines.get(j));
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }

        // 3. 紧邻「联系商家 / 致电商家 / 进店」之前的店铺名
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            if (!"联系商家".equals(line) && !"致电商家".equals(line) && !"进店".equals(line)) {
                continue;
            }
            for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
                String cand = cleanMerchantCandidate(lines.get(j));
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }

        // 4. 兜底：在「打包费 / 配送费 / 餐盒费」之前的头部区查找店铺名（避开商品单价/数量行）
        int feeIdx = findFirstIndex(lines, new String[]{"打包费", "餐盒费", "配送费"});
        int scanEnd = Math.min(limit, feeIdx);
        for (int i = 0; i < scanEnd; i++) {
            String raw = lines.get(i);
            if (isFollowedByPriceOrQuantity(lines, i, scanEnd)) continue;
            if (isInlinePiiLine(raw) || containsAnyExactOrPrefix(raw, PII_ADDRESS_BLOCK_LABELS)) {
                continue;
            }
            String cand = cleanMerchantCandidate(raw);
            if (isValidMerchantCandidate(cand)) return cand;
        }
        return "";
    }

    private static String extractLabeledMerchant(List<String> lines, int limit) {
        String[] labels = {"店铺名称", "商户全称", "门店名称", "商家名称", "店铺", "商家", "收款方"};
        for (int i = 0; i < limit; i++) {
            String line = lines.get(i);
            for (String label : labels) {
                if (!hasLabelSeparatorOrEnd(line, label, false)) continue;
                String inline = cleanMerchantCandidate(line.substring(label.length())
                        .replaceFirst("^[:：\\s]+", ""));
                if (isValidMerchantCandidate(inline)) return inline;
                if (i + 1 < limit) {
                    String next = cleanMerchantCandidate(lines.get(i + 1));
                    if (isValidMerchantCandidate(next)) return next;
                }
            }
        }
        return "";
    }

    private static boolean isFollowedByPriceOrQuantity(List<String> lines, int idx, int end) {
        for (int j = idx + 1; j < Math.min(end, idx + 2); j++) {
            String next = lines.get(j);
            if (next.isEmpty()) continue;
            return next.startsWith("¥") || next.startsWith("￥") || QUANTITY_LINE.matcher(next).matches();
        }
        return false;
    }

    private static String cleanMerchantCandidate(String raw) {
        if (raw == null) return "";
        String s = MERCHANT_TRAILING_ACTIONS.matcher(raw.trim()).replaceAll("");
        return stripTrailingArrows(s);
    }

    private static boolean isValidMerchantCandidate(String cand) {
        if (cand == null || cand.length() < 2 || cand.length() > 40) return false;
        if (isAllowedStatusLine(cand)
                || isExactIn(cand, ORDER_ONLY_VETO_STATUS_EXACT)
                || isExactIn(cand, MERCHANT_NOISE_EXACT)
                || isInlinePiiLine(cand)
                || QUANTITY_LINE.matcher(cand).matches()
                || PURE_DIGITS_LINE.matcher(cand).matches()
                || STREET_ADDRESS_PATTERN.matcher(cand).find()) {
            return false;
        }
        for (String noise : MERCHANT_NOISE_WORDS) {
            if (cand.contains(noise)) return false;
        }
        return true;
    }

    private static boolean isDistanceLine(String line) {
        return DISTANCE_LINE.matcher(line).find();
    }

    private static boolean isInlinePiiLine(String line) {
        if (line.isEmpty()) return false;
        if (isDistanceLine(line)) return true;
        if (MASKED_PHONE.matcher(line).find() || PLAIN_PHONE.matcher(line).find()) return true;
        return containsAny(line, PII_INLINE_LABELS);
    }

    private static boolean isOnlyTrailingDecor(String tail) {
        if (tail == null || tail.isEmpty()) return true;
        return tail.replaceAll("[\\s>›》↗v∨▾^∧元]+", "").isEmpty();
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
