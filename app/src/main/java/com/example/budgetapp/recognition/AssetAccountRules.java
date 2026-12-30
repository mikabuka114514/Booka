package com.example.budgetapp.recognition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 「支付方式 / 收付款方式」→ 资产账户的识别规则（纯 Java，便于 JVM 单测）。
 *
 * <p>参考钱迹 / 一木记账等记账软件对支付宝、微信账单的资产映射口径：</p>
 * <ul>
 *   <li>支付宝账单里的「账户余额&amp;碰友日立减」「余额宝&amp;红包&amp;现金抵价券」是组合支付写法，
 *       「&amp;」后面是立减、红包、券等营销优惠，不是资产，不能拿整串去新建账户；</li>
 *   <li>「账户余额」「余额」统一归到「支付宝余额」，「零钱」「零钱通」归到「微信零钱 / 微信零钱通」；</li>
 *   <li>银行储蓄卡 / 信用卡保留卡名与尾号（如 (1234)）：同一张卡才复用同一个账户，不同尾号不合并；</li>
 *   <li>纯优惠串（「支付宝打车券」「阿宝专享」等）不生成任何资产账户；</li>
 *   <li>历史导入已经生成的「账户余额&amp;碰友日立减」这类脏账户不参与匹配，避免新账单继续挂到脏账户上。</li>
 * </ul>
 */
public final class AssetAccountRules {

    public static final String CHANNEL_WECHAT = "wechat";
    public static final String CHANNEL_ALIPAY = "alipay";

    private static final Pattern NO_DIGIT_PAREN = Pattern.compile("[(（][^()（）0-9０-９]{1,12}[)）]");
    private static final Pattern INSTALLMENT_PAREN = Pattern.compile(
            "\\((?:分)?\\d{1,2}期[^()]{0,10}\\)");
    private static final Pattern STATUS_BADGE_PREFIX = Pattern.compile(
            "^(?:临近还款|即将还款)+");
    private static final Pattern TRAILING_INSTALLMENT_SUFFIX = Pattern.compile(
            "(?<=.)(?:分\\d{1,2}期|\\d{1,2}期)(?:免息|无息|贴息)?(?=&|$)");
    private static final Pattern TAIL_LABEL = Pattern.compile(
            "[(（]\\s*(?:尾号|尾數|尾数|末四位|后四位|后4位)?\\s*[:：]?\\s*([0-9０-９]{4})\\s*[)）]");
    private static final Pattern TAIL_ONLY = Pattern.compile("\\((\\d{4})\\)");

    /** 营销优惠 / 券类关键词：出现在支付方式片段里说明这一段不是真实资金账户。 */
    private static final String[] PROMO_WORDS = {
            "红包", "立减", "满减", "随机减", "笔笔减", "减减卡", "抵价券", "抵扣券", "代金券", "优惠券",
            "消费券", "打车券", "现金券", "券", "优惠", "补贴", "津贴", "返现", "立返", "积分", "金币",
            "集分宝", "专享", "宝券", "支付有礼", "免单", "免息", "折扣", "抵扣", "抵现", "立减金",
            "抽奖", "赠送", "赠"
    };

    /** 提到具体钱包产品时仍算真实支付方式的折扣后缀（如「数字人民币立减」「花呗分期免息」）。 */
    private static final String[] DISCOUNT_SUFFIXES = {"立减", "满减", "随机减", "笔笔减", "优惠", "免息"};

    /** 具体钱包 / 信用产品：alias → 规范名，按 alias 长度从长到短匹配，避免「零钱」抢在「零钱通」前。 */
    private static final Map<String, String> WALLET_ALIAS_TO_CANONICAL = new LinkedHashMap<>();
    private static final List<Map.Entry<String, String>> WALLET_ALIASES;

    static {
        putWallet("微信零钱通", "零钱通", "微信零钱通");
        putWallet("微信零钱", "零钱", "微信零钱", "微信钱包");
        putWallet("微信分付", "微信分付", "分付");
        putWallet("微信经营账户", "微信经营账户", "经营账户");
        putWallet("支付宝余额", "支付宝余额", "账户余额", "支付宝账户余额");
        putWallet("余额宝", "余额宝");
        putWallet("花呗", "花呗", "花呗分期");
        putWallet("借呗", "借呗");
        putWallet("余利宝", "余利宝");
        putWallet("小荷包", "小荷包", "支付宝小荷包");
        putWallet("信用购", "信用购");
        putWallet("数字人民币", "数字人民币", "数字人民币钱包", "e-CNY", "eCNY");
        putWallet("京东白条", "京东白条", "白条");
        putWallet("京东小金库", "京东小金库", "小金库");
        putWallet("美团月付", "美团月付");
        putWallet("抖音月付", "抖音月付");
        putWallet("多多钱包", "多多钱包", "多多钱包余额");
        putWallet("云闪付", "云闪付");
        putWallet("Apple Pay", "Apple Pay");
        putWallet("Huawei Pay", "Huawei Pay");
        putWallet("Mi Pay", "Mi Pay");
        putWallet("亲情卡", "亲情卡", "支付宝亲情卡");

        WALLET_ALIASES = new ArrayList<>(WALLET_ALIAS_TO_CANONICAL.entrySet());
        Collections.sort(WALLET_ALIASES, new Comparator<Map.Entry<String, String>>() {
            @Override
            public int compare(Map.Entry<String, String> a, Map.Entry<String, String> b) {
                return Integer.compare(b.getKey().length(), a.getKey().length());
            }
        });
    }

    private AssetAccountRules() {
    }

    private static void putWallet(String canonical, String... aliases) {
        for (String alias : aliases) {
            if (alias == null) continue;
            // normalizeText 会去掉空格，这里 alias 也统一成无空格小写（如 Apple Pay → applepay）。
            String key = alias.toLowerCase(Locale.ROOT).replace(" ", "");
            if (!key.isEmpty()) WALLET_ALIAS_TO_CANONICAL.put(key, canonical);
        }
    }

    /**
     * 把账单里的支付方式规范成资产账户名；返回空串表示这不是真实资金账户（纯优惠 / 无效值），不应创建账户。
     *
     * <p>组合支付只取第一个真实资产（如「账户余额&amp;红包」→「支付宝余额」），因为一笔账单只有一个 assetId；
     * 与钱迹、一木记账等导入时按主支付方式归属账户的做法一致。</p>
     */
    public static String canonicalAssetName(String rawPaymentMethod, String channel) {
        String text = normalizeText(rawPaymentMethod);
        if (text.isEmpty() || isPlaceholder(text)) return "";
        String ch = normalizeChannel(channel);
        String[] parts = text.split("&");
        for (String part : parts) {
            String seg = part == null ? "" : part.trim();
            if (seg.isEmpty() || isPlaceholder(seg)) continue;
            String resolved = resolveSegment(seg, ch);
            if (!resolved.isEmpty()) return resolved;
        }
        return "";
    }

    private static String resolveSegment(String seg, String channel) {
        boolean promo = containsPromoWord(seg);
        String specific = matchSpecificWallet(seg);
        if (promo) {
            // 钱包/币种词 + 折扣后缀（「数字人民币立减」「花呗分期免息」）仍是真实支付方式；
            // 「余额宝红包」「支付宝打车券」「阿宝专享」之类纯优惠一律丢弃。
            if (!specific.isEmpty() && startsWithAlias(seg, specific) && containsDiscountSuffix(seg)) {
                return specific;
            }
            return "";
        }
        if (!specific.isEmpty()) return specific;

        String generic = matchGenericWallet(seg, channel);
        if (!generic.isEmpty()) return generic;

        // 银行卡 / 信用卡 / 自定义账户名：保留卡名与尾号，仅做银行全称规范化。
        return RecognitionRulePack.canonicalizeBankText(seg);
    }

    private static String matchSpecificWallet(String seg) {
        String lower = seg.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : WALLET_ALIASES) {
            String alias = entry.getKey();
            if (alias.isEmpty()) continue;
            if (lower.contains(alias)) return entry.getValue();
        }
        return "";
    }

    /** 判断 segment 是否以命中该规范名的 alias 开头（如「数字人民币立减」以「数字人民币」开头）。 */
    private static boolean startsWithAlias(String seg, String canonical) {
        String lower = seg.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : WALLET_ALIASES) {
            if (!canonical.equals(entry.getValue())) continue;
            String alias = entry.getKey();
            if (lower.startsWith(alias)) return true;
        }
        return false;
    }

    private static String matchGenericWallet(String seg, String channel) {
        if (seg.contains("支付宝") || seg.contains("账户余额")) {
            return "支付宝余额";
        }
        if (seg.contains("微信")) {
            return "微信零钱";
        }
        if ("余额".equals(seg) || "可用余额".equals(seg)) {
            if (CHANNEL_ALIPAY.equals(channel)) return "支付宝余额";
            if (CHANNEL_WECHAT.equals(channel)) return "微信零钱";
        }
        return "";
    }

    /**
     * 在现有资产名里找最合适的账户，返回下标；找不到返回 -1。
     *
     * <p>匹配顺序：规范名完全一致 → 原始支付方式完全一致 → 别名等价 → 银行全称规范化等价 → 卡号尾号规则。
     * 不再使用旧版无脑双向 {@code contains}（「余额」会误配「余额宝」、不同尾号的两张卡会混在一起）。</p>
     */
    public static int findExistingAssetIndex(String rawPaymentMethod, String channel, List<String> existingNames) {
        if (existingNames == null || existingNames.isEmpty()) return -1;
        String text = normalizeText(rawPaymentMethod);
        if (text.isEmpty() || isPlaceholder(text)) return -1;
        String ch = normalizeChannel(channel);
        String canonical = canonicalAssetName(text, ch);
        if (canonical.isEmpty()) return -1;

        // 1. 规范名完全一致（如已有「支付宝余额」）
        for (int i = 0; i < existingNames.size(); i++) {
            String name = normalizeText(existingNames.get(i));
            if (!name.isEmpty() && name.equalsIgnoreCase(canonical)) return i;
        }

        // 2. 原始单段支付方式完全一致（如已有「账户余额」「余额宝」，保留用户自己的命名）
        if (!text.contains("&")) {
            for (int i = 0; i < existingNames.size(); i++) {
                String name = normalizeText(existingNames.get(i));
                if (name.isEmpty() || isLegacyJunkName(name, ch)) continue;
                if (name.equalsIgnoreCase(text)) return i;
            }
        }

        // 3. 别名等价（已有「支付宝」「账户余额」「零钱」「余额」等都能对上规范名）
        for (int i = 0; i < existingNames.size(); i++) {
            String name = normalizeText(existingNames.get(i));
            if (name.isEmpty() || isLegacyJunkName(name, ch)) continue;
            String canonicalOfExisting = canonicalAssetName(name, ch);
            if (!canonicalOfExisting.isEmpty() && canonical.equalsIgnoreCase(canonicalOfExisting)) return i;
        }

        // 4. 银行全称 / 简称规范化后一致（如「招行信用卡」与「招商银行信用卡」）
        String canonicalBank = RecognitionRulePack.canonicalizeBankText(canonical);
        for (int i = 0; i < existingNames.size(); i++) {
            String name = normalizeText(existingNames.get(i));
            if (name.isEmpty() || isLegacyJunkName(name, ch)) continue;
            String bankOfExisting = RecognitionRulePack.canonicalizeBankText(name);
            if (!bankOfExisting.isEmpty() && canonicalBank.equalsIgnoreCase(bankOfExisting)) return i;
        }

        // 5. 银行卡尾号规则
        String tail = extractTail(canonical);
        if (!tail.isEmpty()) {
            String base = baseWithoutTail(canonical);
            for (int i = 0; i < existingNames.size(); i++) {
                String name = normalizeText(existingNames.get(i));
                if (name.isEmpty() || isLegacyJunkName(name, ch)) continue;
                String existingTail = extractTail(name);
                if (!existingTail.isEmpty()) continue; // 有别的尾号，不能合并到另一张卡
                if (sameBankBase(name, base)) return i;
            }
        } else {
            List<Integer> tailHits = new ArrayList<>();
            for (int i = 0; i < existingNames.size(); i++) {
                String name = normalizeText(existingNames.get(i));
                if (name.isEmpty() || isLegacyJunkName(name, ch)) continue;
                String existingTail = extractTail(name);
                if (existingTail.isEmpty()) continue;
                String existingBase = baseWithoutTail(name);
                if (sameBankBase(existingBase, canonical)) tailHits.add(i);
            }
            if (tailHits.size() == 1) return tailHits.get(0);
        }
        return -1;
    }

    /** 是否为旧版导入生成的脏账户名（「账户余额&amp;碰友日立减」「数字人民币立减」等）。 */
    private static boolean isLegacyJunkName(String normalizedName, String channel) {
        if (normalizedName == null || normalizedName.isEmpty()) return false;
        if (normalizedName.indexOf('&') >= 0) return true;
        if (containsPromoWord(normalizedName)) {
            String canonical = canonicalAssetName(normalizedName, channel);
            return !normalizedName.equalsIgnoreCase(canonical);
        }
        return false;
    }

    private static boolean sameBankBase(String a, String b) {
        String na = RecognitionRulePack.canonicalizeBankText(normalizeText(a));
        String nb = RecognitionRulePack.canonicalizeBankText(normalizeText(b));
        if (na.isEmpty() || nb.isEmpty()) return false;
        if (na.equalsIgnoreCase(nb)) return true;
        // 去掉「储蓄卡 / 信用卡」之外的俗称差异交给银行规范化；这里只做等值比较，避免把不同卡种混在一起。
        return false;
    }

    /** 文本清洗：全角括号 / & → 半角，压缩空格，去掉括号里的非数字说明，尾号标注统一成 (1234)。 */
    static String normalizeText(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '＆') c = '&';
            else if (c == '（') c = '(';
            else if (c == '）') c = ')';
            if (c >= '０' && c <= '９') c = (char) ('0' + (c - '０'));
            if (c == '\u3000' || c == '\u00A0') c = ' ';
            sb.append(c);
        }
        String s = sb.toString().trim().replaceAll("\\s+", "");
        // 「账户余额(个人余额)」「微信零钱(推荐)」这类说明性括号不影响账户归属；带数字的尾号括号保留。
        s = NO_DIGIT_PAREN.matcher(s).replaceAll("");
        // 去掉「临近还款」等账单状态角标前缀（如「临近还款 京东白条(分6期免息)」）
        s = STATUS_BADGE_PREFIX.matcher(s).replaceAll("");
        // 去掉分期括号说明（如「(分6期免息)」「(12期)」），保留4位银行卡尾号括号
        s = INSTALLMENT_PAREN.matcher(s).replaceAll("");
        Matcher tailMatcher = TAIL_LABEL.matcher(s);
        StringBuffer tailBuf = new StringBuffer();
        while (tailMatcher.find()) {
            String digits = tailMatcher.group(1);
            digits = toAsciiDigits(digits);
            tailMatcher.appendReplacement(tailBuf, Matcher.quoteReplacement("(" + digits + ")"));
        }
        tailMatcher.appendTail(tailBuf);
        s = tailBuf.toString().trim();
        // 去掉无括号的分期尾缀（如「京东白条分6期免息」「花呗12期」）
        return TRAILING_INSTALLMENT_SUFFIX.matcher(s).replaceAll("").trim();
    }

    private static String toAsciiDigits(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '０' && c <= '９') c = (char) ('0' + (c - '０'));
            sb.append(c);
        }
        return sb.toString();
    }

    private static boolean containsPromoWord(String text) {
        if (text == null || text.isEmpty()) return false;
        for (String word : PROMO_WORDS) {
            if (text.contains(word)) return true;
        }
        return false;
    }

    private static boolean containsDiscountSuffix(String text) {
        if (text == null) return false;
        for (String word : DISCOUNT_SUFFIXES) {
            if (text.contains(word)) return true;
        }
        return false;
    }

    private static boolean isPlaceholder(String text) {
        if (text == null) return true;
        String t = text.trim();
        return t.isEmpty() || "/".equals(t) || "-".equals(t) || "—".equals(t)
                || "无".equals(t) || "无账户".equals(t) || "不关联资产".equals(t) || "其他".equals(t)
                || "N/A".equalsIgnoreCase(t) || "null".equalsIgnoreCase(t);
    }

    private static String normalizeChannel(String channel) {
        if (channel == null) return "";
        String c = channel.trim().toLowerCase(Locale.ROOT);
        if (c.contains("wechat") || c.contains("weixin") || c.contains("微信")) return CHANNEL_WECHAT;
        if (c.contains("alipay") || c.contains("支付宝")) return CHANNEL_ALIPAY;
        return c;
    }

    private static String extractTail(String normalizedName) {
        if (normalizedName == null) return "";
        Matcher m = TAIL_ONLY.matcher(normalizedName);
        return m.find() ? m.group(1) : "";
    }

    private static String baseWithoutTail(String normalizedName) {
        if (normalizedName == null) return "";
        return TAIL_ONLY.matcher(normalizedName).replaceAll("");
    }
}