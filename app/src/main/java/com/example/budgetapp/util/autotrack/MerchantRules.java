package com.example.budgetapp.util.autotrack;

import com.example.budgetapp.recognition.RecognitionRulePack;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 商户名提取规则。
 *
 * <p>正则逐字抄录自附件1 base1_report.md R3/R4/R5，出处见各常量注释。</p>
 */
public final class MerchantRules {

    /**
     * 商户名：中文开头、后接中文/字母/数字/连字符/括号/间隔号，直到遇到正负号或货币符号。
     * 出处：附件1 R4，{@code Lyh/c.c}；已移除原误截断「第一医院」「一点点」的无边界汉字「一」。
     */
    public static final Pattern MERCHANT =
            Pattern.compile("([\\u4e00-\\u9fa5][\\u4e00-\\u9fa5a-zA-Z0-9\\-()（）·]+)\\s*[\\-+¥￥]");

    /**
     * 银行渠道名。
     * 出处：附件1 R3，{@code Lyh/c.d(Ljava/lang/String;)Ljava/lang/String;}。
     */
    public static final Pattern BANK_CARD =
            Pattern.compile("((?:招商|工商|建设|农业|中国|交通|邮储|民生|中信|光大|浦发|兴业|平安|广发|华夏)银行[^\\s,，]*卡)");

    /**
     * 转账收款对象。
     * 出处：附件1 R5，{@code Lyh/c.e(Ljava/lang/String;)Ljava/lang/String;}。
     */
    public static final Pattern TRANSFER_TO = Pattern.compile("转给\\s*(.+)");

    /**
     * 卡号 / 尾号（账户识别辅助）。
     * 出处：附件1 R21，{@code zh/n} 与 {@code zh/d} {@code <clinit>}。
     */
    public static final Pattern CARD_NO = Pattern.compile("卡号[:：]?([\\d*]{4,})");
    public static final Pattern CARD_TAIL = Pattern.compile("尾号\\s*(\\d{4,19})");

    /** 商户名最大长度与输入文本上限，避免异常超长文本触发正则开销。 */
    private static final int MAX_MERCHANT_LEN = 40;
    private static final int MAX_EXTRACT_LEN = 2000;

    /** 金额行：-0.97 / ¥28.50 / 28.50元 / -¥35.50。 */
    private static final Pattern AMOUNT_LINE = Pattern.compile(
            "^\\s*[+\\-−]?\\s*[¥￥]?\\s*[+\\-−]?\\s*\\d[\\d,]*(?:\\.\\d{1,2})?\\s*元?\\s*$");

    /** 含金额符号的行（可能是「实付金额 ¥35.50」）。 */
    private static final Pattern AMOUNT_SYMBOL = Pattern.compile(
            "[¥￥]\\s*[+\\-−]?\\s*\\d|[+\\-−]\\s*[¥￥]?\\s*\\d[\\d,]*\\.\\d{1,2}");

    /**
     * 行尾金额（OCR 同一视觉行常把左侧商户名和右侧原价/实付价拼成一行，
     * 如「浈江区禧邻安便利店（个体工商户） ¥ 6.00」）。
     */
    private static final Pattern TRAILING_AMOUNT = Pattern.compile(
            "\\s*[+\\-−]?\\s*[¥￥]\\s*\\d[\\d,]*(?:\\.\\d{1,2})?\\s*元?\\s*$");

    /** 日期时间行（不能当作商户名）。 */
    private static final Pattern DATE_TIME = Pattern.compile(
            "\\d{4}[-/年.]\\d{1,2}[-/月.]\\d{1,2}|\\d{1,2}:\\d{2}");

    /** 商户常见后缀 / 场景词（提升标题兜底的命中率）。 */
    private static final String[] MERCHANT_SUFFIX_HINTS = {
            "店", "铺", "小铺", "馆", "摊", "坊", "超市", "便利店", "商行", "百货", "广场",
            "市场", "商城", "旗舰店", "专卖店", "专营店", "公司", "集团", "餐厅", "饭店",
            "酒楼", "食堂", "咖啡", "奶茶", "茶饮", "药房", "药店", "医院", "诊所",
            "酒店", "影城", "影院", "工作室", "中心", "科技", "网络", "信息", "服务",
            "出行", "交通", "文旅", "书店", "驿站", "菜场", "菜市场"
    };

    private static final java.util.regex.Pattern DIGIT_ANY = java.util.regex.Pattern.compile("\\d");

    /** 明显不是商户名的字段/按钮词（完整匹配，避免误伤「山姆会员商店」「成功超市」「顺丰速运服务站」）。 */
    private static final String[] TITLE_LABEL_EXACT_BLOCKLIST = {
            "金额", "说明", "方式", "时间", "状态", "详情", "账单", "付款", "收款",
            "支付", "退款", "余额", "优惠", "分类", "标签", "编号", "卡号", "尾号",
            "原价", "优惠金额", "已优惠", "立减", "减免", "折扣", "满减", "服务费", "手续费",
            "订单", "备注", "全部", "返回", "管理", "首页", "消息", "我的", "服务", "会员", "交易服务",
            "成功", "失败", "完成", "处理中", "待支付", "已关闭", "已取消",
            "收入", "支出", "转账", "到账", "刷新", "加载", "测评", "直播", "推荐",
            "森林能量", "蚂蚁森林"
    };
    /** 含这些强非商户特征词时仍按子串拦截（排除「服务/会员/成功/管理/推荐」以免误伤「山姆会员商店」「顺丰速运服务站」「成功超市」）。 */
    private static final String[] TITLE_LABEL_SUBSTR_BLOCKLIST = {
            "金额", "说明", "方式", "时间", "状态", "详情", "账单", "付款", "收款",
            "支付", "退款", "余额", "优惠", "分类", "标签", "编号", "卡号", "尾号",
            "原价", "优惠金额", "已优惠", "立减", "减免", "折扣", "满减", "服务费", "手续费",
            "订单", "备注", "全部", "返回", "首页", "消息", "我的", "交易服务",
            "失败", "完成", "处理中", "待支付", "已关闭", "已取消",
            "收入", "支出", "转账", "到账", "刷新", "加载", "测评", "直播",
            "森林能量", "蚂蚁森林"
    };

    /** 非商户类字段标签：这类标签下一行的值（备注内容、时间、账户名、单号等）不能当作页面标题商户。 */
    private static final String[] VALUE_ONLY_LABELS = {
            "转账备注", "备注", "付款备注", "收款备注", "订单备注", "交易附言", "附言", "交易摘要",
            "转账说明", "收款理由", "转账附言", "付款附言", "收款方备注",
            "创建时间", "交易时间", "支付时间", "付款时间", "收款时间", "到账时间", "退款时间", "完成时间",
            "对方账户", "收款账户", "付款账户", "转出账户", "转入账户", "到账账户",
            "付款方式", "支付方式", "收款方式", "交易方式", "提现到", "到账银行", "银行卡",
            "交易单号", "商户单号", "订单号", "订单编号", "商家订单号", "交易订单号",
            "转账单号", "业务流水号", "交易流水号", "流水号", "凭证号"
    };

    private MerchantRules() {
    }

    /**
     * 从文本中提取商户名。依次尝试：银行名 → 转给对象 → 通用商户正则。
     *
     * @return 商户名，未识别返回空串
     */
    public static String extract(String text) {
        if (text == null || text.isEmpty()) return "";
        if (text.length() > MAX_EXTRACT_LEN) {
            text = text.substring(0, MAX_EXTRACT_LEN);
        }

        Matcher m = BANK_CARD.matcher(text);
        if (m.find()) {
            String v = m.group(1).trim();
            if (!v.isEmpty()) return v;
        }

        m = TRANSFER_TO.matcher(text);
        if (m.find()) {
            String v = m.group(1).trim();
            // 只取第一行，避免吞掉后续文本
            int nl = v.indexOf('\n');
            if (nl > 0) v = v.substring(0, nl).trim();
            if (!v.isEmpty() && v.length() <= MAX_MERCHANT_LEN) return v;
        }

        m = MERCHANT.matcher(text);
        if (m.find()) {
            String v = MerchantNameFilter.sanitize(m.group(1).trim());
            if (!v.isEmpty() && v.length() <= MAX_MERCHANT_LEN) return v;
        }
        return "";
    }

    /**
     * 从页面文本行中提取「金额上方 / 页面顶部」的商户标题。
     *
     * <p>微信、支付宝等账单详情页通常把真实商户名放在金额上方的大标题位置，
     * 不带「收款方：」等标签；当「商品说明」被客服 QQ、订单号污染时，
     * 需要回退到这条标题路径，避免摘要出现客服信息。</p>
     *
     * @param lines 页面文本行（按阅读顺序）
     * @return 最像商户名的标题，未识别返回空串
     */
    public static String extractFromLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";

        // 主金额所在行（与 ParsedBill 的金额提取口径一致，避免标题兜底锚定到别的数字上）
        AmountRules.AmountCandidate cand = AmountRules.findPrimaryAmount(lines);
        if (cand == null) return "";
        int amountLineIndex = cand.lineIndex;
        String remarkValue = LabelValueExtractor.extractRemark(lines);

        // 只向上回溯 3 行找紧邻金额的标题；不再全页打分，避免把顶部导航「下拉刷新」、
        // 视频标签「测评」等页面任意位置的文字当成商户名。
        int from = amountLineIndex - 1;
        // 微信小程序交易详情页（如拼多多/京东）常见结构为「交易详情」→「-12.70」→「拼多多」，
        // 紧邻上方是「交易详情」时优先取金额正下方一行，避免被更上方的 Tab 词干扰。
        int next = amountLineIndex + 1;
        String prev = from >= 0 ? lines.get(from) : null;
        if (prev != null && "交易详情".equals(prev.trim()) && next < lines.size()) {
            String cleaned = titleCandidate(lines.get(next));
            if (!cleaned.isEmpty()) return cleaned;
        }
        int to = Math.max(0, amountLineIndex - 3);
        for (int i = from; i >= to; i--) {
            if (isValueOfNonMerchantLabel(lines, i) || isSameRemark(lines.get(i), remarkValue)) continue;
            String cleaned = titleCandidate(lines.get(i));
            if (!cleaned.isEmpty()) return cleaned;
        }
        // 微信小程序交易详情页（如拼多多）常把商户名放在金额正下方一行：
        // 「交易详情」→「-12.70」→「拼多多」→「原价」，上方被噪声过滤时向下补看。
        // 支付宝支付成功页在实付大字与商户行之间夹着「获得森林能量 20g」等噪声，
        // 只多看一行会漏掉真正的商户，因此向下最多扫 4 行（噪声由 titleCandidate 过滤）。
        for (int i = next; i < lines.size() && i <= amountLineIndex + 4; i++) {
            if (isValueOfNonMerchantLabel(lines, i) || isSameRemark(lines.get(i), remarkValue)) continue;
            String cleaned = titleCandidate(lines.get(i));
            if (!cleaned.isEmpty()) return cleaned;
        }
        return "";
    }

    /** 校验并清洗单个「金额附近标题」候选；不合格返回空串。 */
    private static String titleCandidate(String raw) {
        if (raw == null) return "";
        // OCR 同一行左右两列会拼成「商户名 ¥6.00」，先剥掉行尾金额再校验主体。
        String withoutTrailingAmount = TRAILING_AMOUNT.matcher(raw.trim()).replaceFirst("").trim();
        String cleaned = MerchantNameFilter.sanitize(withoutTrailingAmount);
        if (cleaned.length() < 2 || cleaned.length() > 24) return "";
        if (MerchantNameFilter.isUiLabel(cleaned) || MerchantNameFilter.isChannelName(cleaned)) return "";
        if (RecognitionRulePack.isOcrUiNoise(cleaned)) return "";
        if (DATE_TIME.matcher(cleaned).find()) return "";
        if (AMOUNT_LINE.matcher(cleaned).matches() || AMOUNT_SYMBOL.matcher(cleaned).find()) return "";
        if (cleaned.contains("¥") || cleaned.contains("￥")) return "";
        if (containsExact(cleaned, TITLE_LABEL_EXACT_BLOCKLIST)
                || containsAny(cleaned, TITLE_LABEL_SUBSTR_BLOCKLIST)) return "";
        boolean hasDigit = DIGIT_ANY.matcher(cleaned).find();
        if (hasDigit && (cleaned.contains("元") || cleaned.contains(".")
                || !containsAny(cleaned, MERCHANT_SUFFIX_HINTS))) {
            return "";
        }

        int cjkCount = 0;
        int letterCount = 0;
        boolean lettersOnly = true;
        for (int k = 0; k < cleaned.length(); k++) {
            char c = cleaned.charAt(k);
            if (c >= 0x4E00 && c <= 0x9FFF) {
                cjkCount++;
                lettersOnly = false;
            } else if (Character.isLetter(c)) {
                letterCount++;
            } else if (!(c == ' ' || c == '&' || c == '.' || c == '-' || c == '_'
                    || c == '\'' || c == '·' || c == '(' || c == ')' || c == '（' || c == '）')) {
                lettersOnly = false;
            }
        }
        if (cjkCount == 0 && !(letterCount >= 2 && lettersOnly)) return "";
        return cleaned;
    }

    private static boolean containsExact(String text, String[] words) {
        if (text == null || text.isEmpty()) return false;
        for (String w : words) {
            if (text.equals(w)) return true;
        }
        return false;
    }

    /** 当前行是否紧跟在备注/时间/账户/单号等非商户字段标签之后（属于字段的值而非商户名）。 */
    private static boolean isValueOfNonMerchantLabel(List<String> lines, int index) {
        if (lines == null || index <= 0 || index >= lines.size()) return false;
        String prev = lines.get(index - 1);
        if (prev == null) return false;
        String label = prev.trim();
        while (label.endsWith(":") || label.endsWith("：")) {
            label = label.substring(0, label.length() - 1).trim();
        }
        if (label.isEmpty() || label.length() > 8) return false;
        for (String l : VALUE_ONLY_LABELS) {
            if (l.equals(label)) return true;
        }
        return false;
    }

    /** 当前行是否恰好等于页面备注的值（备注属于摘要信息，不应覆盖商户名）。 */
    private static boolean isSameRemark(String line, String remark) {
        if (line == null || remark == null || remark.isEmpty()) return false;
        return remark.equals(line.trim()) || remark.equals(MerchantNameFilter.sanitize(line));
    }

    private static boolean containsAny(String text, String[] words) {
        if (text == null || words == null) return false;
        for (String w : words) {
            if (w != null && !w.isEmpty() && text.contains(w)) return true;
        }
        return false;
    }

    /**
     * 提取卡号尾号，用于账户匹配。未识别返回空串。
     */
    public static String extractCardTail(String text) {
        if (text == null || text.isEmpty()) return "";
        Matcher m = CARD_TAIL.matcher(text);
        if (m.find()) return m.group(1);
        m = CARD_NO.matcher(text);
        if (m.find()) return m.group(1);
        return "";
    }
}
