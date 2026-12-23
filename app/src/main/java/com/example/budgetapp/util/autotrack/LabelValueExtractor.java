package com.example.budgetapp.util.autotrack;

import java.util.List;
import java.util.Set;

/**
 * 「标签 → 值」配对提取器。
 *
 * <p>这是四个 APK 自动记账的共同核心机制：账单页上「收款方」「商户全称」「付款方式」
 * 等标签与对应的值通常位于相邻节点，按「命中标签行 → 取其后第一个非标签行」即可配对。</p>
 *
 * <p>标签词表来自 {@link ChannelRule#fieldLabels}，逐字取自附件4各 {@code action} 类的
 * 字段标签原串（详见 base4_report.md R2–R15）。</p>
 *
 * <p>支持三种排版：</p>
 * <ol>
 *   <li>标签与值分属两行（最常见）：{@code ["收款方", "益禾堂"]}</li>
 *   <li>同一行用冒号分隔：{@code ["收款方：益禾堂"]}</li>
 *   <li>同一行用空格分隔：{@code ["收款方 益禾堂"]}</li>
 * </ol>
 */
public final class LabelValueExtractor {

    /** 值的最长长度，超过视为误匹配（多为一大段说明文字）。 */
    private static final int MAX_VALUE_LEN = 40;

    /**
     * 商户类标签词（按优先级排列）。
     *
     * <p>逐字取自附件4 base4_report.md 各渠道的字段标签原串：
     * R2 支付宝「收款方」、R3 微信「付款商家」「商户简称」「商品名称」、
     * R5 京东「收款方」、R17 通用「交易对方」「merchant」「商家」「商户」等。</p>
     *
     * <p>注意：不能直接拿 {@link ChannelRule#fieldLabels} 全表做配对——
     * 那张表里混有渠道词（如「微信支付」「零钱」），它们不是「标签→值」结构，
     * 按阅读顺序取下一个节点会误把「支付成功」当成商户名。</p>
     */
    private static final String[] MERCHANT_LABELS = {
            "收款方", "商户简称", "商户名", "商户名称", "收款方全称", "商户全称",
            "付款商家", "商家", "交易对方", "交易对象", "交易对手",
            // 银行收支详情页通常同时给出「对方户名」和「对方账户」，优先取户名，避免把
            // 遮蔽后的卡号（如 1630****8620）当成商户名。
            "对方户名", "对方名称", "对方账户", "对方账号",
            "收款商户", "商品名称", "商品说明"
            // 注意：不再包含裸标签「商品」——电商/直播间页面里「商品」常是 Tab 标题，
            // 其后一行往往是「测评」「详情」等内容标签，会被误当成商户名。
    };

    /** 只表示交易对手/商户身份的标签；不把商品标题、付款方式或收单机构当商户。 */
    private static final String[] EXPLICIT_MERCHANT_LABELS = {
            "收款方", "商户简称", "商户名", "商户名称", "收款方全称", "商户全称",
            "付款商家", "收款商户", "商家", "交易对方", "交易对象", "交易对手",
            "对方户名", "对方名称"
    };

    /** 门店/店铺属于商户的展示层级，保留独立字段。 */
    private static final String[] STORE_LABELS = {
            "门店名称", "店铺名称", "商家门店", "收款门店", "消费门店"
    };

    /** 收单机构/收单方是资金清算服务方，不是消费者看到的实际商户。 */
    private static final String[] ACQUIRER_LABELS = {
            "收单机构", "收单方", "支付机构", "付款机构", "交易机构", "开户机构"
    };

    /** 支付方式/卡账户是资金工具，不是交易商户。 */
    private static final String[] PAYMENT_INSTRUMENT_LABELS = {
            "付款方式", "支付方式", "交易方式", "付款卡", "收款卡", "付款账户",
            "到账账户", "收款方式", "扣费方式", "到账银行卡", "到账银行", "银行卡",
            "提现银行", "提现到", "收款银行卡", "对方账户", "支付工具"
    };

    /** 商品名称/商品说明只代表交易商品或摘要，不可自动升级为商户。 */
    private static final String[] PRODUCT_TITLE_LABELS = {
            "商品名称", "商品标题", "产品名称", "项目名称"
    };

    /** 订单标识标签：订单号与交易流水号分开存，供跨渠道规范化模型使用。 */
    private static final String[] ORDER_ID_LABELS = {
            "商家订单号", "交易订单号", "订单编号", "订单号"
    };

    /** 支付/银行侧交易标识标签，与电商订单号区分。 */
    private static final String[] TRANSACTION_ID_LABELS = {
            "业务流水号", "交易流水号", "交易单号", "交易号", "流水号", "凭证号"
    };

    /** 相邻字段标签清单：取“标签→值”时遇到这些标签必须停止，不能把下一个标签当成值。 */
    private static final String[] FIELD_LABEL_BARRIERS = {
            "收单机构", "收单方", "支付机构", "付款机构", "交易机构", "开户机构",
            "付款方式", "支付方式", "交易方式", "付款卡", "收款卡", "付款账户",
            "到账账户", "收款方式", "扣费方式", "提现到", "提现银行", "退款至",
            "转出至", "入账账户", "转入账户", "到账银行卡", "到账银行", "银行卡",
            "对方账户", "对方账号",
            "付款信息", "支付工具", "商品名称", "商品说明", "商品标题", "产品名称",
            "项目名称", "门店名称", "店铺名称", "交易时间", "支付时间", "创建时间",
            "付款时间", "收款时间", "到账时间", "退款时间", "实付金额", "实际支付",
            "应付金额", "订单金额", "交易金额", "优惠金额", "优惠", "立减",
            "交易状态", "当前状态", "交易类型", "交易币种",
            "商家订单号", "交易订单号", "订单编号", "订单号",
            "业务流水号", "交易流水号", "交易单号", "交易号", "流水号", "凭证号",
            "备注", "交易摘要", "交易附言"
    };

    /** 备注类标签（按优先级排列）。转账/付款备注通常比平台公司抬头更能说明这笔钱是什么。 */
    private static final String[] REMARK_LABELS = {
            "转账备注", "转账说明", "付款备注", "收款理由", "订单备注",
            "收款方备注", "付款附言", "转账附言", "交易摘要", "交易附言", "附言"
    };

    private LabelValueExtractor() {
    }

    /**
     * 提取备注类字段：按 {@link #REMARK_LABELS} 的优先级逐个尝试「标签→值」配对。
     *
     * @return 命中的备注内容，未命中返回空串
     */
    public static String extractRemark(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";
        for (String label : REMARK_LABELS) {
            String v = MerchantNameFilter.sanitize(extract(lines, java.util.Collections.singleton(label)));
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    /**
     * 提取商户名：按 {@link #MERCHANT_LABELS} 的优先级逐个尝试「标签→值」配对。
     *
     * @return 命中的商户名，未命中返回空串
     */
    public static String extractMerchant(List<String> lines) {
        return extractMerchantIdentity(lines);
    }

    /** 只提取明确的商户/交易对手字段，不读取商品标题或商品说明。 */
    public static String extractMerchantIdentity(List<String> lines) {
        return extractByLabels(lines, EXPLICIT_MERCHANT_LABELS);
    }

    /** 单独提取门店/店铺名称，供 MerchantIdentity.storeName 使用。 */
    public static String extractStoreName(List<String> lines) {
        return extractByLabels(lines, STORE_LABELS);
    }

    /** 单独提取收单机构，保留其原始名称，不套用商户噪声过滤词表。 */
    public static String extractAcquirerName(List<String> lines) {
        return extractRawFieldByLabels(lines, ACQUIRER_LABELS);
    }

    /** 单独提取付款工具/银行卡标签，保留“零钱/余额”等正常账户名称。 */
    public static String extractPaymentInstrument(List<String> lines) {
        return extractRawFieldByLabels(lines, PAYMENT_INSTRUMENT_LABELS);
    }

    private static String extractRawFieldByLabels(List<String> lines, String[] labels) {
        if (lines == null || lines.isEmpty() || labels == null) return "";
        for (String label : labels) {
            if (label == null || label.isEmpty()) continue;
            String value = extract(lines, java.util.Collections.singleton(label));
            if (value == null) continue;
            value = value.trim();
            if (!value.isEmpty() && value.length() <= 80 && !isKnownFieldLabel(value)) {
                return value;
            }
        }
        return "";
    }

    /** 只提取订单号，不把交易流水号混入订单 ID。 */
    public static String extractOrderId(List<String> lines) {
        return extractRawFieldByLabels(lines, ORDER_ID_LABELS);
    }

    /** 只提取银行/支付侧交易号或流水号，不把订单号混入交易 ID。 */
    public static String extractTransactionId(List<String> lines) {
        return extractRawFieldByLabels(lines, TRANSACTION_ID_LABELS);
    }

    /** 单独提取商品标题/商品说明，禁止把它直接作为 merchant。 */
    public static String extractProductTitle(List<String> lines) {
        return extractByLabels(lines, PRODUCT_TITLE_LABELS);
    }

    private static String extractByLabels(List<String> lines, String[] labels) {
        if (lines == null || lines.isEmpty() || labels == null) return "";
        for (String label : labels) {
            if (label == null || label.isEmpty()) continue;
            String value = MerchantNameFilter.sanitize(
                    extract(lines, java.util.Collections.singleton(label)));
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static boolean isKnownFieldLabel(String value) {
        if (value == null || value.isEmpty()) return false;
        if (matchesFieldLabel(value, EXPLICIT_MERCHANT_LABELS)
                || matchesFieldLabel(value, STORE_LABELS)
                || matchesFieldLabel(value, PRODUCT_TITLE_LABELS)
                || matchesFieldLabel(value, ACQUIRER_LABELS)
                || matchesFieldLabel(value, PAYMENT_INSTRUMENT_LABELS)
                || matchesFieldLabel(value, FIELD_LABEL_BARRIERS)
                || matchesFieldLabel(value, REMARK_LABELS)) return true;
        return false;
    }

    private static boolean matchesFieldLabel(String value, String[] labels) {
        if (labels == null) return false;
        for (String label : labels) {
            if (label == null || label.isEmpty()) continue;
            if (value.equals(label) || value.startsWith(label + "：") || value.startsWith(label + ":")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 在一组文本行中，按标签词表查找「标签 → 值」。
     *
     * @param lines  节点文本行（按阅读顺序）
     * @param labels 标签词表
     * @return 命中的值，未命中返回空串
     */
    public static String extract(List<String> lines, Set<String> labels) {
        if (lines == null || lines.isEmpty() || labels == null || labels.isEmpty()) return "";

        // 1. 标签与值分属两行（仅当该行是「纯标签」，不含同行值时才走这条）
        for (int i = 0; i < lines.size(); i++) {
            String line = normalize(lines.get(i));
            if (line.isEmpty()) continue;
            if (!isPureLabel(line, labels)) continue;

            // 取其后第一个非空、且本身不是标签的行
            for (int j = i + 1; j < lines.size() && j <= i + 3; j++) {
                String value = normalize(lines.get(j));
                if (value.isEmpty() || OcrLineCleaner.isNoiseId(value)) continue;
                if (isPureLabel(value, labels) || isKnownFieldLabel(value)) break; // 下一个字段标签出现，说明当前字段没有值
                if (value.length() > MAX_VALUE_LEN) break;
                return value;
            }
        }

        // 2. 同一行内「标签：值」或「标签 值」
        for (String raw : lines) {
            String line = normalize(raw);
            if (line.isEmpty()) continue;
            for (String label : labels) {
                if (label == null || label.isEmpty()) continue;
                // 只认「行首标签」，避免句中偶然包含（如「支付成功」里含「支付」）
                if (!line.startsWith(label)) continue;
                String rest = line.substring(label.length());
                if (rest.isEmpty()) continue; // 纯标签，交给分支 1
                char first = rest.charAt(0);
                if (first != '：' && first != ':' && first != ' ' && first != '\u3000' && first != '\t') {
                    continue; // 标签后没有分隔符（如「收款方备注」），不是「标签：值」形式
                }
                String value = stripLeadingSeparators(rest);
                if (!value.isEmpty() && isKnownFieldLabel(value)) continue;
                if (!value.isEmpty() && value.length() <= MAX_VALUE_LEN) {
                    return value;
                }
            }
        }
        return "";
    }

    /**
     * 提取账户/付款方式。
     *
     * <p>优先用显式的账户类标签，其次用规则表里的账户词。</p>
     */
    public static String extractAccount(List<String> lines, ChannelRule rule) {
        if (rule == null) return "";
        // 账户类标签（取自各渠道 fieldLabels 中的账户相关项）
        String[] accountLabels = {
                "付款方式", "支付方式", "交易方式", "付款卡", "收款卡", "付款账户",
                "到账账户", "收款方式", "扣费方式", "提现到", "提现银行", "退款至", "转出至",
                "入账账户", "转入账户", "到账银行卡", "到账银行", "银行卡", "付款信息", "支付工具"
        };
        Set<String> labelSet = new java.util.LinkedHashSet<>();
        for (String s : accountLabels) labelSet.add(s);
        // 只用该渠道确实声明过的标签，避免跨渠道误取
        labelSet.retainAll(rule.fieldLabels);
        String fromLabel = extract(lines, labelSet);
        if (!fromLabel.isEmpty()) return fromLabel;

        // 兜底：在文本里找渠道账户词
        for (String word : rule.accountWords) {
            for (String line : lines) {
                if (line != null && line.contains(word)) return word;
            }
        }
        return "";
    }

    /** 是否命中标签词表（完全相等，或行内包含标签且后接分隔符）。 */
    private static boolean isLabel(String line, Set<String> labels) {
        for (String label : labels) {
            if (label == null || label.isEmpty()) continue;
            if (line.equals(label)) return true;
            if (line.startsWith(label + "：") || line.startsWith(label + ":")) return true;
        }
        return false;
    }

    /**
     * 是否为「纯标签」行：整行恰好等于某个标签词。
     *
     * <p>与 {@link #isLabel} 的区别：像「收款方：益禾堂」这种带值的行
     * 不是纯标签，不应进入「取下一行作为值」的分支，否则会把下一行的
     * 内容误当成该标签的值。</p>
     */
    private static boolean isPureLabel(String line, Set<String> labels) {
        for (String label : labels) {
            if (label != null && !label.isEmpty() && line.equals(label)) return true;
        }
        return false;
    }

    private static String stripLeadingSeparators(String s) {
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '：' || c == ':' || c == ' ' || c == '\u3000' || c == '\t' || c == '-') {
                i++;
            } else {
                break;
            }
        }
        return s.substring(i).trim();
    }

    private static String normalize(String s) {
        if (s == null) return "";
        return s.replace("\uFEFF", "").trim();
    }
}