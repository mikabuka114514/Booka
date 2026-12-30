package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.AssetAccountRules;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 京东（com.jingdong.app.mall）订单详情页专属解析器（纯 Java、零 Android 依赖，可 JVM 单测）。
 *
 * <p>仅放行同时满足以下条件的单笔订单详情页：</p>
 * <ul>
 *   <li>存在唯一 {@code 订单编号}（排除订单列表与多单页）；</li>
 *   <li>无密码验证 / 待付款 / 待收货 / 待发货 / 已取消 / 已关闭 / 退款等非成功状态否决；</li>
 *   <li>存在明确终态（如独立行「完成 / 已完成 / 交易完成 / 已收货 / 交易成功 / 支付成功 / 付款成功」）；</li>
 *   <li>存在唯一且锚定在 {@code 实付款 / 实付 / 先享后付} 区域的 {@code 合计 ¥x} 金额
 *       （拒绝原价、{@code 到手¥}、{@code 共减¥} 等干扰价格，冲突则跳过）。</li>
 * </ul>
 *
 * <p>不读取、不存储收货人、手机号、收货地址等个人隐私字段。</p>
 */
public final class JdOrderDetailParser {

    public static final String PKG_JD = "com.jingdong.app.mall";
    private static final String CHANNEL_JD_MALL = "jd_mall";

    private static final Pattern ORDER_ID_PATTERN = Pattern.compile("\\d{8,32}");
    private static final Pattern MERGED_ORDER_ID_PATTERN =
            Pattern.compile("订单编号\\s*[:：]?\\s*(\\d{8,32})");

    private static final Pattern TOTAL_AMOUNT_INLINE =
            Pattern.compile("合计\\s*([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)");
    private static final Pattern TOTAL_AMOUNT_YUAN =
            Pattern.compile("合计\\s*[:：]?\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元");
    private static final Pattern TOTAL_ENDS_WITH_CURRENCY =
            Pattern.compile("合计\\s*[:：]?\\s*[¥￥]$");
    private static final Pattern CURRENCY_AMOUNT_LINE =
            Pattern.compile("^([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*[>›》]?$");
    private static final Pattern PLAIN_AMOUNT_LINE =
            Pattern.compile("^(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元?\\s*[>›》]?$");
    private static final Pattern PLAIN_YUAN_LINE =
            Pattern.compile("^(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*元\\s*[>›》]?$");
    private static final Pattern SPLIT_FRACTION_LINE =
            Pattern.compile("^\\.(\\d{1,2})\\s*元?\\s*[>›》]?$");
    private static final Pattern SPLIT_FRACTION_DIGITS =
            Pattern.compile("^(\\d{1,2})\\s*元?\\s*[>›》]?$");
    private static final Pattern MALFORMED_FRACTION_LINE =
            Pattern.compile("^\\.(?:\\d{3,}|\\d*\\.)");
    private static final Pattern MERGED_ACTUAL_PAID =
            Pattern.compile("^(?:实付款|实付)\\s*[:：]?\\s*([¥￥])\\s*(\\d[\\d,]*(?:\\.\\d{1,2})?)\\s*[>›》]?$");

    private static final Pattern DATE_TIME_SECONDS =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2}:\\d{2})");
    private static final Pattern DATE_TIME_MINUTES =
            Pattern.compile("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})\\s+(\\d{1,2}:\\d{2})");

    private static final Pattern TERMINAL_LEADING_DECOR =
            Pattern.compile("^[\\s✓✔☑√○⊙•·]+");
    private static final Pattern TRAILING_DECOR =
            Pattern.compile("[\\s!！。>›》]+$");
    private static final Pattern MASKED_PHONE = Pattern.compile("1\\d{2}\\*{2,4}\\d{4}");
    private static final Pattern CN_MOBILE_PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    private static final String[] JD_TERMINAL_EXACT = {
            "完成", "已完成", "交易完成", "已收货", "确认收货完成",
            "交易成功", "支付成功", "付款成功"
    };

    private static final String[] JD_NON_TERMINAL_VETO = {
            "待付款", "待支付", "待收货", "待发货", "未付款", "未支付",
            "等待付款", "等待收货", "已发货", "运输中", "派送中", "正在出库",
            "部分退款", "退货中", "售后中", "换货中",
            "付款倒计时", "支付倒计时", "剩余支付时间", "取消订单",
            "订单已取消", "交易取消", "订单取消", "交易关闭", "订单关闭",
            "已关闭", "已取消", "立即支付", "去支付", "去付款", "确认付款"
    };

    private static final String[] PRIVACY_SECTION_LABELS = {
            "收货信息", "收货地址", "期望配送时间", "收货方式", "联系人", "联系电话"
    };

    private static final String[] PRIVACY_SECTION_STOPS = {
            "收起", "全部订单信息", "安心保障", "快速解决问题", "更多",
            "查看物流", "查看发票", "退款/售后", "评价晒单", "再次购买",
            "订单编号", "实付款", "实付", "先享后付", "支付方式",
            "支付时间", "下单时间", "交易快照", "配送方式"
    };

    private static final String[] PRICE_SECTION_STOPS = {
            "订单编号", "支付方式", "支付时间", "下单时间", "交易快照",
            "配送方式", "收货信息", "收货地址", "全部订单信息",
            "安心保障", "快速解决问题"
    };

    private static final String[] PAY_METHOD_STOPS = {
            "支付时间", "下单时间", "交易快照", "配送方式", "收货信息",
            "收货地址", "期望配送时间", "收货方式", "全部订单信息",
            "安心保障", "快速解决问题", "订单编号", "实付款", "实付"
    };

    private static final String[] DISCOUNT_WORDS = {
            "共减", "已减", "优惠", "立减", "满减", "到手", "原价"
    };

    private static final String[] STATUS_BADGE_WORDS = {
            "临近还款", "即将还款"
    };

    private static final String[] MERCHANT_NOISE_WORDS = {
            "收货信息", "收货地址", "订单编号", "实付款", "先享后付",
            "支付方式", "支付时间", "下单时间", "交易快照", "配送方式",
            "回头客", "月销", "好评", "退货率", "万人下单", "到手",
            "共减", "京东快递", "送货上门", "无理由退货", "7天价保",
            "数量", "评价晒单", "送朋友", "加购物车", "退款/售后",
            "查看物流", "查看发票", "再次购买", "全部订单信息",
            "安心保障", "快速解决问题", "专属客服", "店铺客服", "进店",
            "京豆", "复制", "¥", "￥"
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

    private JdOrderDetailParser() {
    }

    public static boolean isJdPackage(String pkg) {
        return PKG_JD.equals(pkg);
    }

    /**
     * 判断页面是否属于单笔京东订单详情页（包含唯一有效订单编号且非账单/订单列表）。
     * 用于在专有解析器内拦住待付款/已取消/缺终态/多价格干扰等订单详情页，避免漏到通用兜底误抓。
     */
    public static boolean looksLikeOrderDetailPage(List<String> lines) {
        if (lines == null || lines.isEmpty()) return false;
        if (ParsedBill.isBillListPage(safeJoinLines(lines))) return false;
        return collectDistinctOrderIds(lines).size() == 1;
    }

    /**
     * 判断页面是否为京东多单订单列表或账单列表页（≥2 个不同订单编号或命中账单列表特征）。
     * 在专有解析器内直接拦截，避免多单列表漏进统一规则管道被 {@code jd_mall} 新关键词误触发。
     */
    public static boolean isOrderListPage(List<String> lines) {
        if (lines == null || lines.isEmpty()) return false;
        if (ParsedBill.isBillListPage(safeJoinLines(lines))) return true;
        return collectDistinctOrderIds(lines).size() >= 2;
    }

    /**
     * 过滤展开页中的收货人、收货地址、联系电话与期望配送时间等隐私段落，用于构造内存 {@code sourceText}。
     */
    public static String sanitizeSourceText(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        boolean skippingPrivacy = false;
        for (String raw : lines) {
            String line = safeTrim(raw);
            if (line.isEmpty()) continue;
            if (containsAnyExactOrPrefix(line, PRIVACY_SECTION_LABELS)) {
                skippingPrivacy = true;
                continue;
            }
            if (skippingPrivacy) {
                if (containsAnyExactOrPrefix(line, PRIVACY_SECTION_STOPS)) {
                    skippingPrivacy = false;
                } else {
                    continue;
                }
            }
            if (MASKED_PHONE.matcher(line).find() || CN_MOBILE_PHONE.matcher(line).find()) {
                continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }

    public static Result parse(List<String> lines) {
        if (lines == null || lines.isEmpty()) return null;
        String joined = safeJoinLines(lines);
        if (ParsedBill.isBillListPage(joined)) return null;

        Set<String> orderIds = collectDistinctOrderIds(lines);
        if (orderIds.size() != 1) return null;
        String orderId = orderIds.iterator().next();

        if (!hasSafeTerminalStatus(lines, joined)) return null;

        long amountCents = extractUniqueAnchoredAmountCents(lines);
        if (amountCents <= 0L) return null;

        String payMethodRaw = extractPaymentMethodRaw(lines);
        String payMethod = cleanPaymentMethod(payMethodRaw);
        TimeParseResult timeResult = extractOrderTime(lines);
        String merchant = extractMerchant(lines);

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

    private static Set<String> collectDistinctOrderIds(List<String> lines) {
        Set<String> ids = new LinkedHashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = safeTrim(lines.get(i));
            if (line.isEmpty() || !line.contains("订单编号")) continue;

            Matcher merged = MERGED_ORDER_ID_PATTERN.matcher(line);
            if (merged.find()) {
                ids.add(merged.group(1));
                continue;
            }
            for (int j = i + 1; j < Math.min(lines.size(), i + 3); j++) {
                String next = safeTrim(lines.get(j));
                if (next.isEmpty() || "复制".equals(next)) continue;
                Matcher m = ORDER_ID_PATTERN.matcher(next);
                if (m.find()) {
                    ids.add(m.group());
                    break;
                }
            }
        }
        return ids;
    }

    private static boolean hasSafeTerminalStatus(List<String> lines, String joined) {
        NormalizedTransaction.Status status = TransactionStatusResolver.resolve(joined);
        if (status == NormalizedTransaction.Status.FAILED
                || status == NormalizedTransaction.Status.CANCELLED
                || status == NormalizedTransaction.Status.REFUND_PENDING
                || status == NormalizedTransaction.Status.REFUND_SUCCESS
                || status == NormalizedTransaction.Status.PENDING
                || status == NormalizedTransaction.Status.PROCESSING) {
            return false;
        }
        for (String raw : lines) {
            String line = safeTrim(raw);
            if (line.isEmpty()) continue;
            for (String veto : JD_NON_TERMINAL_VETO) {
                if (line.contains(veto)) return false;
            }
        }
        // 不再依赖全文子串命中 SUCCESS（避免客服/说明文案含「已支付/支付成功」误放行），强制要求独立终态行。
        for (String raw : lines) {
            if (isTerminalStatusLine(raw)) return true;
        }
        return false;
    }

    private static boolean isTerminalStatusLine(String raw) {
        String s = safeTrim(raw);
        if (s.isEmpty() || s.length() > 16) return false;
        s = TERMINAL_LEADING_DECOR.matcher(s).replaceAll("");
        s = TRAILING_DECOR.matcher(s).replaceAll("");
        for (String token : JD_TERMINAL_EXACT) {
            if (token.equals(s)) return true;
        }
        return false;
    }

    /**
     * 仅采集锚定在「实付款 / 实付 / 先享后付」区域的「合计 ¥x」金额。
     * 若没有锚定金额或出现多个不同金额（冲突），返回 -1。
     */
    private static long extractUniqueAnchoredAmountCents(List<String> lines) {
        Set<Long> candidates = new LinkedHashSet<>();
        boolean afterPayMethodLabel = false;

        for (int i = 0; i < lines.size(); i++) {
            String line = safeTrim(lines.get(i));
            if (line.isEmpty()) continue;

            if (isLabel(line, "支付方式")) {
                afterPayMethodLabel = true;
                continue;
            }
            if (containsAnyExactOrPrefix(line, PAY_METHOD_STOPS)) {
                afterPayMethodLabel = false;
            }

            boolean isActualPaidAnchor = isActualPaidAnchorLine(line);
            boolean isPayAfterDeliveryAnchor = !afterPayMethodLabel && isPayAfterDeliveryAnchorLine(line);
            if (!isActualPaidAnchor && !isPayAfterDeliveryAnchor) continue;

            // 先在当前行及后续短窗口内严格查找「合计 ¥x」
            boolean foundTotalInWindow = collectTotalAmountsInWindow(lines, i, candidates);
            if (!foundTotalInWindow && isActualPaidAnchor && !containsDiscountWord(line)) {
                collectDirectActualPaidAmount(lines, i, candidates);
            }
        }
        if (candidates.contains(-1L) || candidates.size() != 1) return -1L;
        return candidates.iterator().next();
    }

    private static boolean collectTotalAmountsInWindow(List<String> lines, int anchorIdx, Set<Long> out) {
        int end = Math.min(lines.size(), anchorIdx + 9);
        boolean found = false;
        for (int j = anchorIdx; j < end; j++) {
            String cur = safeTrim(lines.get(j));
            if (cur.isEmpty()) continue;
            if (j > anchorIdx && containsAnyExactOrPrefix(cur, PRICE_SECTION_STOPS)) break;
            if (j > anchorIdx && (isActualPaidAnchorLine(cur) || isPayAfterDeliveryAnchorLine(cur))) break;

            if (!cur.contains("合计")) continue;

            Matcher inline = TOTAL_AMOUNT_INLINE.matcher(cur);
            boolean matchedCur = false;
            while (inline.find()) {
                if (isPrecededByMinus(cur, inline.start(1))) continue;
                String num = inline.group(2);
                if (isOnlyTrailingDecor(cur.substring(inline.end()))) {
                    num = mergeSplitFraction(lines, j, end, num);
                    if (num == null) {
                        out.add(-1L);
                        return true;
                    }
                }
                long cents = parseCents(num);
                if (cents > 0L) {
                    out.add(cents);
                    found = true;
                    matchedCur = true;
                }
            }
            Matcher yuan = TOTAL_AMOUNT_YUAN.matcher(cur);
            while (yuan.find()) {
                long cents = parseCents(yuan.group(1));
                if (cents > 0L) {
                    out.add(cents);
                    found = true;
                    matchedCur = true;
                }
            }
            if (matchedCur) continue;

            // 处理「合计」与「¥15.04」/「¥」「15」「.04」/「合计 ¥」「15」「.04」拆成多个节点的场景
            boolean endsWithCurrency = TOTAL_ENDS_WITH_CURRENCY.matcher(cur).matches();
            int nextLimit = Math.min(end, j + 4);
            for (int k = j + 1; k < nextLimit; k++) {
                String next = safeTrim(lines.get(k));
                if (next.isEmpty()) continue;
                if (containsAnyExactOrPrefix(next, PRICE_SECTION_STOPS) || containsDiscountWord(next)) break;
                if ("¥".equals(next) || "￥".equals(next)) {
                    for (int mIdx = k + 1; mIdx < Math.min(end, k + 3); mIdx++) {
                        String numLine = safeTrim(lines.get(mIdx));
                        if (numLine.isEmpty()) continue;
                        Matcher pm = PLAIN_AMOUNT_LINE.matcher(numLine);
                        if (pm.matches()) {
                            String num = mergeSplitFraction(lines, mIdx, end, pm.group(1));
                            if (num == null) {
                                out.add(-1L);
                                return true;
                            }
                            long cents = parseCents(num);
                            if (cents > 0L) {
                                out.add(cents);
                                found = true;
                            }
                        }
                        break;
                    }
                    break;
                }
                if (endsWithCurrency) {
                    Matcher pm = PLAIN_AMOUNT_LINE.matcher(next);
                    if (pm.matches()) {
                        String num = mergeSplitFraction(lines, k, end, pm.group(1));
                        if (num == null) {
                            out.add(-1L);
                            return true;
                        }
                        long cents = parseCents(num);
                        if (cents > 0L) {
                            out.add(cents);
                            found = true;
                        }
                        break;
                    }
                }
                Matcher cm = CURRENCY_AMOUNT_LINE.matcher(next);
                if (cm.matches()) {
                    String num = mergeSplitFraction(lines, k, end, cm.group(2));
                    if (num == null) {
                        out.add(-1L);
                        return true;
                    }
                    long cents = parseCents(num);
                    if (cents > 0L) {
                        out.add(cents);
                        found = true;
                    }
                    break;
                }
                Matcher ym = PLAIN_YUAN_LINE.matcher(next);
                if (ym.matches()) {
                    String num = mergeSplitFraction(lines, k, end, ym.group(1));
                    if (num == null) {
                        out.add(-1L);
                        return true;
                    }
                    long cents = parseCents(num);
                    if (cents > 0L) {
                        out.add(cents);
                        found = true;
                    }
                    break;
                }
                break;
            }
        }
        return found;
    }

    private static void collectDirectActualPaidAmount(List<String> lines, int anchorIdx, Set<Long> out) {
        int end = Math.min(lines.size(), anchorIdx + 5);
        String anchor = safeTrim(lines.get(anchorIdx));
        Matcher merged = MERGED_ACTUAL_PAID.matcher(anchor);
        if (merged.matches()) {
            String num = mergeSplitFraction(lines, anchorIdx, end, merged.group(2));
            if (num == null) {
                out.add(-1L);
                return;
            }
            long cents = parseCents(num);
            if (cents > 0L) out.add(cents);
            return;
        }
        if (!isLabel(anchor, "实付款") && !isLabel(anchor, "实付")) return;
        for (int j = anchorIdx + 1; j < Math.min(lines.size(), anchorIdx + 2); j++) {
            String next = safeTrim(lines.get(j));
            if (next.isEmpty()) continue;
            if (containsDiscountWord(next) || containsAnyExactOrPrefix(next, PRICE_SECTION_STOPS)) return;
            Matcher cm = CURRENCY_AMOUNT_LINE.matcher(next);
            if (cm.matches()) {
                String num = mergeSplitFraction(lines, j, end, cm.group(2));
                if (num == null) {
                    out.add(-1L);
                    return;
                }
                long cents = parseCents(num);
                if (cents > 0L) out.add(cents);
            }
        }
    }

    /**
     * 兼容京东大字号整数 + 小字号小数拆成相邻节点的场景（如「¥15」+「.04」或「¥15」+「.」+「04」）。
     * 若紧邻下一行是畸形小数（如「.123」），返回 {@code null} 触发 fail-closed 跳过。
     */
    private static String mergeSplitFraction(List<String> lines, int numberIdx, int end, String number) {
        if (number == null || number.indexOf('.') >= 0) return number;
        int idx = numberIdx + 1;
        while (idx < end && safeTrim(lines.get(idx)).isEmpty()) {
            idx++;
        }
        if (idx >= end) return number;
        String next = safeTrim(lines.get(idx));
        if (MALFORMED_FRACTION_LINE.matcher(next).find()) {
            return null;
        }
        Matcher frac = SPLIT_FRACTION_LINE.matcher(next);
        if (frac.matches()) {
            return number + "." + frac.group(1);
        }
        if (".".equals(next)) {
            int digitIdx = idx + 1;
            while (digitIdx < end && safeTrim(lines.get(digitIdx)).isEmpty()) {
                digitIdx++;
            }
            if (digitIdx < end) {
                Matcher digits = SPLIT_FRACTION_DIGITS.matcher(safeTrim(lines.get(digitIdx)));
                if (digits.matches()) {
                    return number + "." + digits.group(1);
                }
            }
            return null;
        }
        return number;
    }

    private static boolean isOnlyTrailingDecor(String tail) {
        if (tail == null || tail.isEmpty()) return true;
        return tail.replaceAll("[\\s>›》元]+", "").isEmpty();
    }

    private static boolean isActualPaidAnchorLine(String line) {
        return line.startsWith("实付款") || line.startsWith("实付");
    }

    private static boolean isPayAfterDeliveryAnchorLine(String line) {
        return line.equals("先享后付")
                || line.equals("先享后付:")
                || line.equals("先享后付：")
                || line.startsWith("先享后付 ")
                || line.startsWith("先享后付:")
                || line.startsWith("先享后付：");
    }

    private static boolean isPrecededByMinus(String text, int idx) {
        for (int i = idx - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;
            return c == '-' || c == '−';
        }
        return false;
    }

    private static String extractPaymentMethodRaw(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            String line = safeTrim(lines.get(i));
            if (line.isEmpty() || !line.startsWith("支付方式")) continue;

            String inline = line.substring("支付方式".length())
                    .replaceFirst("^[:：\\s]+", "")
                    .trim();
            inline = stripTrailingArrows(inline);
            if (!inline.isEmpty()) {
                if (isOnlyStatusBadge(inline) && i + 1 < lines.size()) {
                    String next = stripTrailingArrows(safeTrim(lines.get(i + 1)));
                    if (!next.isEmpty() && !containsAnyExactOrPrefix(next, PAY_METHOD_STOPS)) {
                        return inline + " " + next;
                    }
                }
                return inline;
            }

            StringBuilder sb = new StringBuilder();
            for (int j = i + 1; j < Math.min(lines.size(), i + 4); j++) {
                String next = stripTrailingArrows(safeTrim(lines.get(j)));
                if (next.isEmpty()) continue;
                if (containsAnyExactOrPrefix(next, PAY_METHOD_STOPS)) break;
                if (sb.length() > 0) sb.append(' ');
                sb.append(next);
                if (!isOnlyStatusBadge(next)) break;
            }
            return sb.toString().trim();
        }
        return "";
    }

    private static String cleanPaymentMethod(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String canonical = AssetAccountRules.canonicalAssetName(raw, CHANNEL_JD_MALL);
        if (!canonical.isEmpty()) return canonical;
        return AssetAccountRules.canonicalAssetName(raw, "");
    }

    private static boolean isOnlyStatusBadge(String s) {
        for (String badge : STATUS_BADGE_WORDS) {
            if (badge.equals(s)) return true;
        }
        return false;
    }

    private static TimeParseResult extractOrderTime(List<String> lines) {
        TimeParseResult payTime = extractTimeByLabel(lines, "支付时间");
        if (payTime.timestamp > 0L) return payTime;
        return extractTimeByLabel(lines, "下单时间");
    }

    private static TimeParseResult extractTimeByLabel(List<String> lines, String label) {
        for (int i = 0; i < lines.size(); i++) {
            String line = safeTrim(lines.get(i));
            if (line.isEmpty() || !line.startsWith(label)) continue;

            TimeParseResult inline = parseDateTime(line.substring(label.length()));
            if (inline.timestamp > 0L) return inline;

            for (int j = i + 1; j < Math.min(lines.size(), i + 3); j++) {
                String next = safeTrim(lines.get(j));
                if (next.isEmpty()) continue;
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

    private static String extractMerchant(List<String> lines) {
        // 优先从「自营 + 店铺名」提取
        for (int i = 0; i < lines.size(); i++) {
            String line = safeTrim(lines.get(i));
            if (line.isEmpty() || !line.startsWith("自营")) continue;

            String inline = cleanMerchantCandidate(line.substring("自营".length()));
            if (isValidMerchantCandidate(inline)) return inline;

            for (int j = i + 1; j < Math.min(lines.size(), i + 3); j++) {
                String cand = cleanMerchantCandidate(lines.get(j));
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }
        // 兜底：从「进店」按钮之前的相邻行提取店铺名
        for (int i = 0; i < lines.size(); i++) {
            String line = stripTrailingArrows(safeTrim(lines.get(i)));
            if (!"进店".equals(line)) continue;
            for (int j = i - 1; j >= Math.max(0, i - 3); j--) {
                String cand = cleanMerchantCandidate(lines.get(j));
                if (isValidMerchantCandidate(cand)) return cand;
            }
        }
        return "";
    }

    private static String cleanMerchantCandidate(String raw) {
        String s = safeTrim(raw);
        if (s.isEmpty()) return "";
        if (s.startsWith("自营")) {
            s = s.substring("自营".length()).trim();
        }
        s = s.replaceFirst("\\s*进店\\s*[>›》]?$", "").trim();
        return stripTrailingArrows(s);
    }

    private static boolean isValidMerchantCandidate(String cand) {
        if (cand == null || cand.length() < 2 || cand.length() > 40) return false;
        if ("自营".equals(cand) || isTerminalStatusLine(cand)) return false;
        if (MASKED_PHONE.matcher(cand).find() || CN_MOBILE_PHONE.matcher(cand).find()) return false;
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
