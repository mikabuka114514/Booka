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
 * 拼多多（com.xunmeng.pinduoduo）订单详情页专属解析器（纯 Java、零 Android 依赖，可 JVM 单测）。
 *
 * <p>仅放行同时满足以下条件的单笔订单详情页：</p>
 * <ul>
 *   <li>存在唯一 {@code 订单编号}（支持 {@code 261227-100000000000001} 连字符格式与纯数字订单号）；</li>
 *   <li>无密码验证 / 待付款 / 待支付 / 待拼单 / 已取消 / 已关闭 / 退款中 / 退款成功等否决状态
 *       （忽略页面常驻操作按钮 {@code 申请退款} 与 {@code 7天无理由退货} 等保障标签）；</li>
 *   <li>存在明确已付款/终态状态（含 {@code 已签收}、{@code 待收货}、{@code 待发货}、{@code 已发货} 等）；</li>
 *   <li>存在唯一且锚定在 {@code 实付 / 实付款} 的正数金额（忽略 {@code 该规格拼单价}、{@code 合计拼单价}、
 *       {@code 共优惠}、{@code 店铺优惠}、{@code 平台优惠} 与底部推荐流商品价格）。</li>
 * </ul>
 *
 * <p>时间优先级：支付时间 → 下单时间 → 拼单时间；不同步提取优惠金额；
 * 不读取、不返回收货人、手机号、收货地址等个人隐私字段。</p>
 */
public final class PinduoduoOrderDetailParser {

    public static final String PKG_PINDUODUO = "com.xunmeng.pinduoduo";
    private static final String CHANNEL_PINDUODUO = "pinduoduo";

    private static final Pattern ORDER_ID_PATTERN =
            Pattern.compile("(?<!\\d)(?:\\d{6}-\\d{12,20}|\\d{10,32})(?!\\d)");
    private static final Pattern MERGED_ORDER_ID_PATTERN =
            Pattern.compile("订单编号\\s*[:：]?\\s*(?<!\\d)(\\d{6}-\\d{12,20}|\\d{10,32})(?!\\d)");

    private static final String PAID_SUFFIX_PATTERN =
            "(?:\\s*(?:[（(][^）)]{0,20}[）)]|免运费|包邮))?\\s*[>›》]?$";
    private static final Pattern MERGED_ACTUAL_PAID = Pattern.compile(
            "^(?:实付款|实付)\\s*[:：]?\\s*([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)"
                    + PAID_SUFFIX_PATTERN);
    private static final Pattern MERGED_ACTUAL_PAID_YUAN = Pattern.compile(
            "^(?:实付款|实付)\\s*[:：]?\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元"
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

    private static final Pattern DATE_TIME_SECONDS =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2}:\\d{2})");
    private static final Pattern DATE_TIME_MINUTES =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2})");

    private static final Pattern TERMINAL_LEADING_DECOR =
            Pattern.compile("^[\\s✓✔☑√○⊙•·]+");
    private static final Pattern TRAILING_DECOR =
            Pattern.compile("[\\s!！。>›》]+$");
    private static final Pattern MASKED_PHONE = Pattern.compile("1\\d{2}\\*{2,4}\\d{4}");
    private static final Pattern PLAIN_PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern ADDRESS_PATTERN = Pattern.compile(
            "\\d+\\s*[栋幢楼单元室号铺]|(?:省|市|区|县|镇|街道).{0,16}(?:路|街|巷|道|弄|村|号|栋|室)");
    private static final Pattern QUANTITY_LINE = Pattern.compile("^[xX×]\\s*\\d+$");

    private static final String[] PDD_ALLOWED_STATUS_EXACT = {
            "已签收", "待收货", "待发货", "已发货", "等待发货", "等待商家发货", "待商家发货",
            "已收货", "确认收货完成", "交易成功", "已完成", "交易完成",
            "支付成功", "付款成功", "支付完成", "付款完成",
            "拼单成功", "免拼成功", "已支付", "已付款", "下单成功"
    };

    private static final String[] PDD_NON_TERMINAL_VETO = {
            "待付款", "待支付", "待拼单", "未付款", "未支付",
            "付款倒计时", "支付倒计时", "剩余支付时间", "取消订单",
            "订单已取消", "交易取消", "交易关闭", "交易已关闭", "订单关闭", "已关闭", "已取消",
            "订单已失效", "已失效", "拼单失败", "拼单未成功", "已拒收", "包裹已拒收",
            "立即支付", "去支付", "去付款", "确认付款",
            "退款申请中", "退款处理中", "退款待处理", "退款中", "等待退款",
            "退货退款中", "售后处理中", "售后中", "退货中", "换货中", "平台介入中", "维权中",
            "仅退款", "部分退款", "售后完成",
            "退款成功", "退款已成功", "退款已完成", "退款到账", "退款已到账",
            "已全额退款", "已退款", "钱款已退回", "退货退款成功", "退货成功", "退货已完成", "已退货"
    };

    /** 拼多多订单页常驻按钮/保障词，不作为退款或非终态否决信号。 */
    private static final String[] BENIGN_ACTION_OR_POLICY_TOKENS = {
            "申请退款", "7天无理由退货", "七天无理由退货", "退货包运费", "极速退款", "闪电退款",
            "坏果包赔", "假一赔十", "退换无忧", "确认收货"
    };

    /** 仅在订单编号之后出现的强推荐流标记，用于截断底部猜你喜欢/广告商品。 */
    private static final String[] FEED_START_MARKERS = {
            "猜你喜欢", "为你推荐", "相似商品", "更多推荐", "看了又看",
            "本店已拼", "全店已拼", "即将售罄", "正品险", "已包邮",
            "活动特价】", "【活动特价"
    };

    private static final String[] ORDER_METADATA_PREFIXES = {
            "商品快照", "支付方式", "物流公司", "快递单号",
            "下单时间", "拼单时间", "支付时间", "发货时间", "成交时间", "收货时间",
            "已购规格", "该规格拼单价", "已购数量", "合计拼单价",
            "店铺优惠", "平台优惠", "查看更多订单", "收起"
    };

    private static final String[] PAY_METHOD_STOPS = {
            "物流公司", "快递单号", "下单时间", "拼单时间", "支付时间",
            "发货时间", "成交时间", "收货时间", "商品快照", "订单编号",
            "查看更多订单", "收起", "实付", "实付款"
    };

    private static final String[] DISCOUNT_WORDS = {
            "共优惠", "店铺优惠", "平台优惠", "优惠", "立减", "满减",
            "合计拼单价", "该规格拼单价", "拼单价"
    };

    private static final String[] POST_ORDER_ID_METADATA_STOPS = {
            "支付方式", "物流公司", "快递单号", "下单时间", "拼单时间",
            "支付时间", "发货时间", "成交时间", "收货时间"
    };

    private static final String[] TIME_FIELD_STOPS = {
            "支付时间", "下单时间", "拼单时间", "发货时间", "成交时间",
            "收货时间", "物流公司", "快递单号", "商品快照", "订单编号", "支付方式"
    };

    private static final String[] MERCHANT_NOISE_WORDS = {
            "已签收", "待收货", "待发货", "已发货", "包裹已签收", "取件码",
            "号码保护", "收货信息", "收货地址", "收货人", "展开",
            "联系商家", "申请退款", "分享商品", "无理由退货", "退货包运费",
            "共优惠", "店铺优惠", "平台优惠", "实付", "实付款", "免运费",
            "已购规格", "该规格拼单价", "已购数量", "合计拼单价", "拼单价",
            "订单编号", "商品快照", "查看更多", "支付方式", "物流公司",
            "快递单号", "下单时间", "拼单时间", "支付时间", "发货时间",
            "成交时间", "收货时间", "再次拼单", "查看物流", "确认收货",
            "复制", "预售", "极速退款", "闪电退款", "假一赔十",
            "本店已拼", "即将售罄", "正品险", "已包邮", "¥", "￥", "…", "..."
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

    private PinduoduoOrderDetailParser() {
    }

    public static boolean isPinduoduoPackage(String pkg) {
        return PKG_PINDUODUO.equals(pkg);
    }

    /**
     * 判断页面是否属于单笔拼多多订单详情页（含唯一订单编号且非账单/订单列表）。
     * 用于在专有解析器内拦住待付款/已取消/退款/缺终态/金额冲突等页面，防止漏到兜底误抓推荐流价格。
     */
    public static boolean looksLikeOrderDetailPage(List<String> lines) {
        if (lines == null || lines.isEmpty()) return false;
        if (hasMultipleOrderIdsBeforeCollapsedTail(lines)) return false;
        List<String> orderLines = sliceOrderSection(lines);
        if (ParsedBill.isBillListPage(safeJoinLines(orderLines))) return false;
        return !extractUniqueOrderId(orderLines).isEmpty();
    }

    public static Result parse(List<String> lines) {
        if (lines == null || lines.isEmpty()) return null;
        if (hasMultipleOrderIdsBeforeCollapsedTail(lines)) return null;
        List<String> orderLines = sliceOrderSection(lines);
        String joined = safeJoinLines(orderLines);
        if (ParsedBill.isBillListPage(joined)) return null;

        String orderId = extractUniqueOrderId(orderLines);
        if (orderId.isEmpty()) return null;

        if (!hasSafeAllowedStatus(orderLines)) return null;

        long amountCents = extractUniqueActualPaidCents(orderLines);
        if (amountCents <= 0L) return null;

        String payMethodRaw = extractPaymentMethodRaw(orderLines);
        String payMethod = cleanPaymentMethod(payMethodRaw);
        TimeParseResult timeResult = extractOrderTime(orderLines);
        String merchant = extractMerchant(orderLines);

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

    /**
     * 在因「更多 / 再次拼单 / 推荐流标记」截断前统计「查看更多订单」之前的不同订单编号数量，
     * 防止多笔订单列表页被截断成单笔后误放行。
     */
    private static boolean hasMultipleOrderIdsBeforeCollapsedTail(List<String> lines) {
        List<String> beforeCollapsedTail = new ArrayList<>();
        for (String raw : lines) {
            String line = safeTrim(raw);
            if (line.isEmpty()) continue;
            if (line.startsWith("查看更多订单")) break;
            beforeCollapsedTail.add(line);
        }
        return collectOrderIds(beforeCollapsedTail).size() > 1;
    }

    /**
     * 截取订单本体区域，排除「订单编号」之后出现的底部推荐商品流与底栏按钮噪声。
     */
    private static List<String> sliceOrderSection(List<String> lines) {
        List<String> out = new ArrayList<>();
        boolean seenOrderId = false;
        boolean seenCollapsedToggle = false;
        boolean seenOrderIdValue = false;

        for (int i = 0; i < lines.size(); i++) {
            String line = safeTrim(lines.get(i));
            if (line.isEmpty()) continue;

            if (seenOrderId) {
                if (isFeedStartMarker(line)) break;
                if (seenCollapsedToggle && !"收起".equals(line) && !line.startsWith("查看更多订单")) {
                    break;
                }
                if (line.startsWith("查看更多订单")) {
                    seenCollapsedToggle = true;
                    out.add(line);
                    continue;
                }
                if (seenOrderIdValue && ("更多".equals(line) || "再次拼单".equals(line))) {
                    break;
                }
            }

            out.add(line);
            if (line.startsWith("订单编号")) {
                seenOrderId = true;
                if (MERGED_ORDER_ID_PATTERN.matcher(line).find()) {
                    seenOrderIdValue = true;
                }
            } else if (seenOrderId && !seenOrderIdValue && ORDER_ID_PATTERN.matcher(line).find()) {
                seenOrderIdValue = true;
            }
        }
        return out;
    }

    private static boolean isFeedStartMarker(String line) {
        for (String marker : FEED_START_MARKERS) {
            if (line.contains(marker)) return true;
        }
        return false;
    }

    private static Set<String> collectOrderIds(List<String> lines) {
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = safeTrim(lines.get(i));
            if (line.isEmpty() || !line.startsWith("订单编号")) continue;

            Matcher merged = MERGED_ORDER_ID_PATTERN.matcher(line);
            if (merged.find()) {
                ids.add(merged.group(1));
                continue;
            }
            for (int j = i + 1; j < Math.min(lines.size(), i + 3); j++) {
                String next = safeTrim(lines.get(j));
                if (next.isEmpty() || "复制".equals(next)) continue;
                if (containsAnyExactOrPrefix(next, ORDER_METADATA_PREFIXES)) break;
                Matcher m = ORDER_ID_PATTERN.matcher(next);
                if (m.find()) {
                    ids.add(m.group());
                    break;
                }
            }
        }
        return ids;
    }

    private static String extractUniqueOrderId(List<String> lines) {
        Set<String> ids = collectOrderIds(lines);
        return ids.size() == 1 ? ids.iterator().next() : "";
    }

    private static boolean hasSafeAllowedStatus(List<String> orderLines) {
        StringBuilder filteredEvidence = new StringBuilder();
        for (String raw : orderLines) {
            String line = safeTrim(raw);
            if (line.isEmpty()) continue;
            // 先对原始行做否决词检查，避免「申请退款中」或「7天无理由退货 退款中」被保障词吞掉。
            for (String veto : PDD_NON_TERMINAL_VETO) {
                if (line.contains(veto)) return false;
            }
            if (isBenignActionOrPolicyLine(line)) continue;
            if (filteredEvidence.length() > 0) filteredEvidence.append('\n');
            filteredEvidence.append(line);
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

        // 要求独立状态行或「包裹已签收」行命中白名单，避免商品标题子串（如「已付款24小时发货」）误触发。
        for (String raw : orderLines) {
            if (isAllowedStatusLine(raw)) return true;
        }
        return false;
    }

    private static boolean isBenignActionOrPolicyLine(String line) {
        for (String token : BENIGN_ACTION_OR_POLICY_TOKENS) {
            if (line.equals(token) || line.equals(token + ">") || line.equals(token + "›")
                    || line.equals(token + "》")) {
                return true;
            }
            if (("7天无理由退货".equals(token) || "七天无理由退货".equals(token)
                    || "退货包运费".equals(token)) && line.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAllowedStatusLine(String raw) {
        String s = safeTrim(raw);
        if (s.isEmpty()) return false;
        if (s.startsWith("包裹已签收")) return true;
        if (s.length() > 16) return false;
        s = TERMINAL_LEADING_DECOR.matcher(s).replaceAll("");
        s = TRAILING_DECOR.matcher(s).replaceAll("");
        for (String token : PDD_ALLOWED_STATUS_EXACT) {
            if (token.equals(s)) return true;
        }
        return false;
    }

    /**
     * 仅采集锚定在「实付 / 实付款」的金额；无匹配或出现多个不同金额时返回 -1。
     */
    private static long extractUniqueActualPaidCents(List<String> orderLines) {
        Set<Long> candidates = new LinkedHashSet<>();
        for (int i = 0; i < orderLines.size(); i++) {
            String line = safeTrim(orderLines.get(i));
            if (line.isEmpty()) continue;
            // 展开页进入订单号后的元数据区时停止扫描，避免底部无标记广告误触实付。
            if (containsAnyExactOrPrefix(line, POST_ORDER_ID_METADATA_STOPS)) break;
            if (!isActualPaidAnchorLine(line)) continue;
            if (containsDiscountWord(line)) continue;

            Matcher merged = MERGED_ACTUAL_PAID.matcher(line);
            if (merged.matches()) {
                if (!isPrecededByMinus(line, merged.start(1))) {
                    String num = combineSplitFractionIfPresent(orderLines, i, merged.group(2));
                    long cents = parseCents(num);
                    if (cents > 0L) candidates.add(cents);
                }
                continue;
            }
            Matcher mergedYuan = MERGED_ACTUAL_PAID_YUAN.matcher(line);
            if (mergedYuan.matches()) {
                if (!isPrecededByMinus(line, mergedYuan.start(1))) {
                    long cents = parseCents(mergedYuan.group(1));
                    if (cents > 0L) candidates.add(cents);
                }
                continue;
            }
            if (!isLabel(line, "实付") && !isLabel(line, "实付款")) continue;

            int nextLimit = Math.min(orderLines.size(), i + 4);
            for (int j = i + 1; j < nextLimit; j++) {
                String next = safeTrim(orderLines.get(j));
                if (next.isEmpty()) continue;
                if (containsDiscountWord(next) || next.startsWith("订单编号")
                        || next.startsWith("已购规格")) {
                    break;
                }
                if ("¥".equals(next) || "￥".equals(next)) {
                    if (j + 1 < nextLimit) {
                        String numLine = safeTrim(orderLines.get(j + 1));
                        Matcher pm = PLAIN_NUMBER_LINE.matcher(numLine);
                        if (pm.matches()) {
                            String num = combineSplitFractionIfPresent(orderLines, j + 1, pm.group(1));
                            long cents = parseCents(num);
                            if (cents > 0L) candidates.add(cents);
                        }
                    }
                    break;
                }
                Matcher cm = CURRENCY_AMOUNT_LINE.matcher(next);
                if (cm.matches()) {
                    String num = combineSplitFractionIfPresent(orderLines, j, cm.group(2));
                    long cents = parseCents(num);
                    if (cents > 0L) candidates.add(cents);
                    break;
                }
                Matcher ym = PLAIN_YUAN_LINE.matcher(next);
                if (ym.matches()) {
                    long cents = parseCents(ym.group(1));
                    if (cents > 0L) candidates.add(cents);
                    break;
                }
                break;
            }
        }
        return candidates.size() == 1 ? candidates.iterator().next() : -1L;
    }

    /** 处理整数与小数位被拆成两个节点（如 "实付：" / "¥" / "2" / ".34" 或 "0" / ".01"）的渲染。 */
    private static String combineSplitFractionIfPresent(List<String> orderLines, int numIdx, String rawNum) {
        if (rawNum == null || rawNum.indexOf('.') >= 0) return rawNum;
        for (int k = numIdx + 1; k < Math.min(orderLines.size(), numIdx + 2); k++) {
            String next = safeTrim(orderLines.get(k));
            if (next.isEmpty()) continue;
            Matcher fm = SPLIT_FRACTION_LINE.matcher(next);
            if (fm.matches()) {
                return rawNum + fm.group(1);
            }
            break;
        }
        return rawNum;
    }

    private static boolean isActualPaidAnchorLine(String line) {
        return line.startsWith("实付款") || line.startsWith("实付");
    }

    private static String extractPaymentMethodRaw(List<String> orderLines) {
        for (int i = 0; i < orderLines.size(); i++) {
            String line = safeTrim(orderLines.get(i));
            if (line.isEmpty() || !hasLabelSeparatorOrEnd(line, "支付方式", false)) continue;

            String inline = stripTrailingArrows(line.substring("支付方式".length())
                    .replaceFirst("^[:：\\s]+", "")
                    .trim());
            if (!inline.isEmpty()) return inline;

            for (int j = i + 1; j < Math.min(orderLines.size(), i + 3); j++) {
                String next = stripTrailingArrows(safeTrim(orderLines.get(j)));
                if (next.isEmpty()) continue;
                if (containsAnyExactOrPrefix(next, PAY_METHOD_STOPS)) break;
                return next;
            }
        }
        return "";
    }

    private static String cleanPaymentMethod(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String canonical = AssetAccountRules.canonicalAssetName(raw, CHANNEL_PINDUODUO);
        if (!canonical.isEmpty()) return canonical;
        return AssetAccountRules.canonicalAssetName(raw, "");
    }

    private static TimeParseResult extractOrderTime(List<String> orderLines) {
        TimeParseResult payTime = extractTimeByLabel(orderLines, "支付时间");
        if (payTime.timestamp > 0L) return payTime;
        TimeParseResult createTime = extractTimeByLabel(orderLines, "下单时间");
        if (createTime.timestamp > 0L) return createTime;
        return extractTimeByLabel(orderLines, "拼单时间");
    }

    private static TimeParseResult extractTimeByLabel(List<String> orderLines, String label) {
        for (int i = 0; i < orderLines.size(); i++) {
            String line = safeTrim(orderLines.get(i));
            if (line.isEmpty() || !hasLabelSeparatorOrEnd(line, label, true)) continue;

            TimeParseResult inline = parseDateTime(line.substring(label.length()));
            if (inline.timestamp > 0L) return inline;

            for (int j = i + 1; j < Math.min(orderLines.size(), i + 3); j++) {
                String next = safeTrim(orderLines.get(j));
                if (next.isEmpty()) continue;
                if (containsAnyExactOrPrefix(next, TIME_FIELD_STOPS)) break;
                TimeParseResult parsed = parseDateTime(next);
                if (parsed.timestamp > 0L) return parsed;
            }
        }
        return TimeParseResult.NONE;
    }

    private static TimeParseResult parseDateTime(String raw) {
        String s = safeTrim(raw);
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

    /**
     * 仅从明确店铺/商户字段或收货地址块紧邻的店铺行提取商户名；
     * 严格过滤收货人、手机号、地址、商品名与按钮文本。
     */
    private static String extractMerchant(List<String> orderLines) {
        String labeled = extractLabeledMerchant(orderLines);
        if (!labeled.isEmpty()) return labeled;

        int addressEndIdx = findAddressBlockEnd(orderLines);
        if (addressEndIdx < 0) return "";

        for (int i = addressEndIdx + 1; i < Math.min(orderLines.size(), addressEndIdx + 6); i++) {
            String raw = safeTrim(orderLines.get(i));
            if (raw.isEmpty()) continue;
            if (isActualPaidAnchorLine(raw) || raw.startsWith("订单编号")
                    || raw.startsWith("联系商家") || raw.startsWith("申请退款")
                    || raw.startsWith("分享商品") || raw.startsWith("¥") || raw.startsWith("￥")) {
                break;
            }
            if (looksLikeAddressLine(raw)) continue;
            // 若紧邻下一行是商品单价或数量，说明当前行更可能是商品名而非店铺行。
            if (isFollowedByPriceOrQuantity(orderLines, i)) continue;
            String cand = stripTrailingArrows(raw);
            if (isValidMerchantCandidate(cand)) return cand;
        }
        return "";
    }

    private static boolean isFollowedByPriceOrQuantity(List<String> orderLines, int idx) {
        for (int j = idx + 1; j < Math.min(orderLines.size(), idx + 2); j++) {
            String next = safeTrim(orderLines.get(j));
            if (next.isEmpty()) continue;
            return next.startsWith("¥") || next.startsWith("￥") || QUANTITY_LINE.matcher(next).matches();
        }
        return false;
    }

    private static String extractLabeledMerchant(List<String> orderLines) {
        String[] labels = {"店铺名称", "商户全称", "店铺", "商家", "收款方"};
        for (int i = 0; i < orderLines.size(); i++) {
            String line = safeTrim(orderLines.get(i));
            if (line.isEmpty() || line.startsWith("店铺优惠")) continue;
            for (String label : labels) {
                if (!line.startsWith(label)) continue;
                String rest = line.substring(label.length());
                if (!rest.isEmpty() && rest.charAt(0) != ':' && rest.charAt(0) != '：'
                        && !Character.isWhitespace(rest.charAt(0))) {
                    continue;
                }
                String inline = stripTrailingArrows(rest.replaceFirst("^[:：\\s]+", "").trim());
                if (isValidMerchantCandidate(inline)) return inline;
                if (i + 1 < orderLines.size()) {
                    String next = stripTrailingArrows(safeTrim(orderLines.get(i + 1)));
                    if (isValidMerchantCandidate(next)) return next;
                }
            }
        }
        return "";
    }

    private static int findAddressBlockEnd(List<String> orderLines) {
        int anchor = -1;
        for (int i = 0; i < orderLines.size(); i++) {
            String line = safeTrim(orderLines.get(i));
            if (line.startsWith("实付") || line.startsWith("订单编号")) break;
            if (line.contains("号码保护中") || MASKED_PHONE.matcher(line).find()
                    || PLAIN_PHONE.matcher(line).find()) {
                anchor = i;
            }
        }
        if (anchor < 0) return -1;

        // 若锚点后短窗口内存在「展开」，整段地址（含未命中正则的地址行）全部跳过，防止隐私泄漏。
        for (int i = anchor + 1; i < Math.min(orderLines.size(), anchor + 4); i++) {
            String line = safeTrim(orderLines.get(i));
            if (line.isEmpty()) continue;
            if (line.startsWith("实付") || line.startsWith("订单编号")
                    || line.startsWith("联系商家") || line.startsWith("申请退款")
                    || line.startsWith("分享商品") || line.startsWith("¥") || line.startsWith("￥")) {
                break;
            }
            if (line.contains("展开")) {
                return i;
            }
        }

        int end = anchor;
        for (int i = anchor + 1; i < Math.min(orderLines.size(), anchor + 4); i++) {
            String line = safeTrim(orderLines.get(i));
            if (line.isEmpty()) continue;
            if (line.startsWith("实付") || line.startsWith("订单编号")) break;
            if (line.contains("号码保护中") || looksLikeAddressLine(line)) {
                end = i;
            } else {
                break;
            }
        }
        return end;
    }

    private static boolean hasLabelSeparatorOrEnd(String line, String label, boolean allowDigit) {
        if (!line.startsWith(label)) return false;
        if (line.length() == label.length()) return true;
        char next = line.charAt(label.length());
        return next == ':' || next == '：' || Character.isWhitespace(next)
                || (allowDigit && Character.isDigit(next));
    }

    private static boolean looksLikeAddressLine(String raw) {
        String s = safeTrim(raw);
        if (s.isEmpty()) return false;
        if (s.contains("号码保护") || s.contains("收货地址") || s.contains("收货人")) return true;
        if (MASKED_PHONE.matcher(s).find() || PLAIN_PHONE.matcher(s).find()) return true;
        return ADDRESS_PATTERN.matcher(s).find();
    }

    private static boolean isValidMerchantCandidate(String cand) {
        if (cand == null || cand.length() < 2 || cand.length() > 30) return false;
        if (isAllowedStatusLine(cand) || QUANTITY_LINE.matcher(cand).matches()) return false;
        if (looksLikeAddressLine(cand)) return false;
        for (String noise : MERCHANT_NOISE_WORDS) {
            if (cand.contains(noise)) return false;
        }
        return true;
    }

    private static boolean isLabel(String line, String label) {
        return line.equals(label) || line.equals(label + ":") || line.equals(label + "：");
    }

    private static boolean containsAnyExactOrPrefix(String line, String[] tokens) {
        for (String token : tokens) {
            if (line.equals(token) || line.startsWith(token)) return true;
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

    private static String stripTrailingArrows(String s) {
        return s.replaceAll("[\\s>›》]+$", "").trim();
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

    private static String safeTrim(String raw) {
        return raw == null ? "" : raw.trim();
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
