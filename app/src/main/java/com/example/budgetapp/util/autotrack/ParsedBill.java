package com.example.budgetapp.util.autotrack;

import java.util.ArrayList;
import java.util.List;

/**
 * 单条账单的解析结果。
 */
public final class ParsedBill {

    /** 金额，未识别为 -1。 */
    public double amount = -1d;
    /** 收支方向：0 支出，1 收入，2 转账，-1 未判定。 */
    public int type = -1;
    /** 商户名。 */
    public String merchant = "";
    /** 备注/转账备注（如「转账备注 闲鱼惊喜红包」），未识别为空串。 */
    public String remark = "";
    /** 时间戳（毫秒），未识别为 -1。 */
    public long time = -1L;
    /** 时间精度：0 无，1 仅日期（0 点填充），2 分钟级（秒=0），3 秒级。 */
    public int timePrecision = 0;
    /** 命中的渠道规则，可为 null。 */
    public ChannelRule channel;
    /** 命中的状态词。 */
    public String matchedState = "";
    /** 状态词所在行号（-1 表示未命中/无行信息）。 */
    public int stateLineIndex = -1;
    /** 命中的字段标签（仅「标签配对」代表真实商户字段配对；「页面标题」只是猜测，不算账单证据）。 */
    public String matchedLabel = "";
    /** 页面文本中命中的渠道强字段标签（如「支付方式」「交易时间」），未命中为空串。 */
    public String matchedFieldLabel = "";
    /** 命中的强字段标签去重数量。 */
    public int strongFieldLabelCount = 0;
    /** 无渠道规则（如银行 App 手动截图 OCR）时命中的银行详情强字段数（对方户名/交易摘要/交易时间等）。 */
    public int bankDetailCoreLabelCount = 0;
    /** 无渠道规则时命中的银行详情字段总数（含余额/交易类型等辅助字段）。 */
    public int bankDetailLabelCount = 0;
    /** 是否命中「收支详情 / 交易详情」等银行详情页标题。 */
    public boolean bankDetailTitle = false;
    /** 命中的首个银行详情字段标签（供日志排查）。 */
    public String matchedBankDetailLabel = "";
    /** 主金额所在行号（-1 表示未识别）。 */
    public int amountLineIndex = -1;
    /** 主金额是否带明确金额特征（货币符号 / 元 / 金额标签 / 显式正负号）。 */
    public boolean amountExplicit = false;
    /** 主金额是否带显式正号/负号。 */
    public boolean amountPositiveSign = false;
    public boolean amountNegativeSign = false;
    /** 是否命中明确的本人账户互转特征（「账户互转」「资金划转」等，或转账+收付款账户标签）。 */
    public boolean transferEvidence = false;
    /** 页面明确标注的订单编号；未识别为空串。 */
    public String orderId = "";
    /** 页面明确标注的支付/银行交易号或流水号；未识别为空串。 */
    public String transactionId = "";
    /** 账户/付款方式（标签配对或渠道账户词），未识别为空串。 */
    public String account = "";
    /** 收单机构/资金清算方，与商户身份分离。 */
    public String acquirerName = "";
    /** 银行短信来源机构/发信银行，不得作为交易商户。 */
    public String sourceInstitutionName = "";
    /** 原始文本，便于排查。 */
    public String rawText = "";
    /** 是否被判定为重复账单。 */
    public boolean duplicate = false;
    /** TimeExp 全量正则命中的时间片段（固定格式正则失败时的兜底结果），未命中为空串。 */
    public String timeExpHit = "";

    /** 解析是否有效（金额有限大于零且方向在 [0, 2]）。 */
    public boolean isValid() {
        return Double.isFinite(amount) && amount > 0 && type >= 0 && type <= 2;
    }

    /** 是否为显式全额抵扣的零元免单（供上游明确放行场景判断，不影响默认 isValid() 口径）。 */
    public boolean isValidZeroPayment() {
        return Double.isFinite(amount) && amount == 0d && amountExplicit && type >= 0 && type <= 2;
    }

    /**
     * 是否具备足够的账单页证据，避免把视频、直播、聊天等页面上的零散数字误判成账单。
     *
     * <p>收紧后的判定：</p>
     * <ul>
     *   <li>命中「状态行」（整行状态词，而非评论句子里的顺带字样），且状态词与金额在同一屏邻近
     *       （≤8 行），并至少满足其一：有强字段标签、有商户标签配对、或带货币符号/正负号的金额
     *       紧邻状态行（≤2 行）；</li>
     *   <li>没有状态词时：至少 2 个强字段标签（时间/金额/账户/支付方式/商户/单号/详情等），
     *       或 1 个真实商户标签配对 + 至少 1 个强字段标签；</li>
     *   <li>或命中明确的本人账户互转特征；</li>
     *   <li>或无渠道规则（如农行/建行等银行 App 手动截图 OCR）时命中银行交易详情页特征
     *       （收支详情标题 / 交易时间 / 对方户名 / 对方账户 / 交易摘要 / 余额等字段）。</li>
     * </ul>
     *
     * <p>注意：仅凭「页面标题」猜测出来的 matchedLabel 不再算账单证据；
     * 仅出现一个泛字段词（如「支付方式」「过期时间」）或仅出现渠道账户词也不再算证据。</p>
     */
    public boolean hasBillEvidence() {
        if (channel != null && channel.hasNoiseKeyword(rawText)) return false;
        // 账单列表/汇总页（一屏多笔交易）本身不是一笔账单，任何证据都不成立。
        if (isBillListPage(rawText)) return false;

        boolean hasState = matchedState != null && !matchedState.isEmpty();
        if (hasState) {
            if (stateLineIndex < 0 || amountLineIndex < 0) return false;
            int distance = Math.abs(stateLineIndex - amountLineIndex);
            if (distance > 8) return false;
            if (strongFieldLabelCount > 0) return true;
            if ("标签配对".equals(matchedLabel)) return true;
            // 微信/支付宝聊天卡片、订单列表、群收款汇总里常见裸状态词且无详情字段标签；
            // 仅凭「状态词 + 带货币符号金额」易把聊天/列表页误判为账单，必须同时具备强字段标签或标签配对。
            if (AMBIGUOUS_WITHOUT_LABELS_STATES.contains(matchedState)) return false;
            return amountExplicit && distance <= 2;
        }

        if (transferEvidence) return true;
        if (channel == null && isBankDetailBill()) return true;
        if ("标签配对".equals(matchedLabel) && strongFieldLabelCount >= 1) return true;
        return strongFieldLabelCount >= 2;
    }

    /** 是否具备银行交易详情页证据（仅用于未注册渠道的 OCR 兜底，如农行/建行手动截图记账）。 */
    private boolean isBankDetailBill() {
        if (!Double.isFinite(amount) || amount <= 0 || type < 0 || type > 2) return false;
        BankDetailRules.Evidence evidence = new BankDetailRules.Evidence();
        evidence.title = bankDetailTitle;
        evidence.coreCount = bankDetailCoreLabelCount;
        evidence.supportCount = Math.max(0, bankDetailLabelCount - bankDetailCoreLabelCount);
        evidence.firstLabel = matchedBankDetailLabel;
        return BankDetailRules.isBankDetailEvidence(evidence);
    }

    /** 交易行日期：微信「12月17日9点49分」、支付宝「12月17日 09:49」「12-17 09:49」。必须是行首，避免把「2026年12月13日」这类详情页时间当成列表行。 */
    private static final java.util.regex.Pattern LIST_ROW_DATE = java.util.regex.Pattern.compile(
            "^\\s*(\\d{1,2}月\\d{1,2}日|\\d{1,2}-\\d{1,2}\\s*\\d{1,2}:\\d{2})",
            java.util.regex.Pattern.MULTILINE);

    /** 容易出现在聊天卡片/订单列表/群收款汇总里的裸状态词：无详情强字段标签或标签配对时不算账单证据。 */
    private static final java.util.Set<String> AMBIGUOUS_WITHOUT_LABELS_STATES =
            new java.util.HashSet<>(java.util.Arrays.asList(
                    "已收款", "已支付", "已退款", "已全额退款", "已部分退款",
                    "已转出", "已转入", "退款-", "下单成功", "拼单成功", "免拼成功"
            ));

    /** 「支出￥270.88 收入￥214.77」这类月度汇总行（兼容 OCR 把「收入」误认成「收人」）。 */
    private static final java.util.regex.Pattern EXPENSE_SLASH_INCOME_SUMMARY =
            java.util.regex.Pattern.compile("支出[¥￥]?[\\d,]+(\\.\\d{1,2})?[\\s\\S]{0,12}?收[入人][¥￥]?[\\d,]+(\\.\\d{1,2})?");
    /** 账单列表顶部单边月度汇总（如「支出¥386.44」或「收入¥232.34」）。 */
    private static final java.util.regex.Pattern SINGLE_MONTHLY_SUMMARY =
            java.util.regex.Pattern.compile("支出[¥￥][\\d,]+(\\.\\d{1,2})?|收[入人][¥￥][\\d,]+(\\.\\d{1,2})?");
    private static final java.util.regex.Pattern ZERO_WIDTH_CHARS =
            java.util.regex.Pattern.compile("[\\u200B-\\u200F\\u2028-\\u202F\\uFEFF]");
    private static final java.util.regex.Pattern WHITESPACE_RUN =
            java.util.regex.Pattern.compile("\\s+");

    /**
     * 是否为账单列表 / 汇总页（一屏多笔交易），而不是某一笔交易的详情页。
     *
     * <p>微信「账单」列表会把「支出￥270.88 收入￥214.77」的月度汇总和「零钱提现-到建设银行…」等
     * 单笔行混在一屏里。旧逻辑只做单笔解析，会把汇总金额当成本笔金额、
     * 把某一行的提现词当成整页的转账语义，于是弹出一笔并不存在的「转账 270.88」。</p>
     */
    public static boolean isBillListPage(String text) {
        if (text == null || text.isEmpty()) return false;
        String compact = WHITESPACE_RUN.matcher(text).replaceAll("");
        if (compact.isEmpty()) return false;

        // 列表页固定入口 + 汇总行：一屏多笔，不做单笔记账
        boolean hasSearchTx = compact.contains("查找交易");
        boolean hasFilterTx = compact.contains("筛选交易");
        boolean listEntry = hasSearchTx || hasFilterTx
                || compact.contains("全部账单") || compact.contains("账单管理");
        if (hasSearchTx && hasFilterTx) {
            return true;
        }
        if ((hasSearchTx || hasFilterTx) && SINGLE_MONTHLY_SUMMARY.matcher(compact).find()) {
            return true;
        }
        if (compact.contains("收支统计") && (listEntry || EXPENSE_SLASH_INCOME_SUMMARY.matcher(compact).find())) {
            return true;
        }
        if (EXPENSE_SLASH_INCOME_SUMMARY.matcher(compact).find()) {
            return true;
        }

        // 一屏出现 3 笔以上「行首是日期」的交易行：列表页（详情页的时间字段都带年份或不在行首）
        int rows = 0;
        java.util.regex.Matcher m = LIST_ROW_DATE.matcher(text);
        while (m.find()) {
            if (++rows >= 3) return true;
        }
        return false;
    }

    @Override
    public String toString() {
        return "ParsedBill{amount=" + amount
                + ", type=" + type
                + ", merchant='" + merchant + '\''
                + ", time=" + time
                + ", channel=" + (channel != null ? channel.id : "null")
                + ", state='" + matchedState + '\''
                + ", duplicate=" + duplicate
                + '}';
    }

    /**
     * 账单文本解析器：把无障碍节点文本（或 OCR 文本）解析为 {@link ParsedBill}。
     *
     * <p>处理顺序依据汇总报告第三节「解析层」：
     * 状态词判定方向 → 金额提取 → 商户提取 → 时间提取。</p>
     */
    public static final class Parser {

        private Parser() {
        }

        /**
         * 解析账单文本。
         *
         * @param channel 已路由到的渠道规则，可为 null（走通用规则）
         * @param text    页面拼接文本（多行用 \n 分隔）
         */
        public static ParsedBill parse(ChannelRule channel, String text) {
            return parse(channel, text, null, null);
        }

        /**
         * 解析账单文本（带节点行列表，用于「标签 → 值」配对提取真实商户名/账户名）。
         *
         * @param channel 已路由到的渠道规则，可为 null
         * @param text    页面拼接文本
         * @param lines   节点文本行（按阅读顺序），可为 null
         */
        public static ParsedBill parse(ChannelRule channel, String text, java.util.List<String> lines) {
            return parse(channel, text, lines, null);
        }

        /**
         * 解析账单文本（区分页面判定行与字段提取行）。
         *
         * @param lines      text + contentDescription 行：用于状态词、强字段标签等页面级判定
         * @param valueLines 仅 text 行：用于金额/商户/账户/备注/时间等字段提取，避免图标 desc 干扰；
         *                   为 null 或为空时退回 {@code lines}
         */
        public static ParsedBill parse(ChannelRule channel, String text,
                                       java.util.List<String> lines,
                                       java.util.List<String> valueLines) {
            ParsedBill bill = new ParsedBill();
            bill.channel = channel;
            bill.rawText = text != null ? text : "";
            if (text == null || text.isEmpty()) return bill;

            // 0. 非账单页噪音词（如抖音极速版金币/签到任务页、抖音直播间评论输入框）：整页判无效
            if (channel != null && channel.hasNoiseKeyword(text)) {
                return bill;
            }

            List<String> normLines = normalizeLines(text, lines);
            if (normLines.isEmpty()) return bill;

            // 1. 状态词判定方向：只在「像状态行」的行里匹配，评论/聊天句子里的顺带字样不算。
            //    P0-4/P1-2：遍历全部行并按状态词分级取最优，不再“第一个命中行即 break”；
            //    命中资金流转状态词（还款成功/转出成功/提现成功等）时记为 type = 2（不计收支）。
            if (channel != null) {
                String bestState = "";
                int bestTier = -1;
                int bestLen = -1;
                int bestLine = -1;
                for (int i = 0; i < normLines.size(); i++) {
                    String state = ChannelRule.matchStateWordInLine(channel, normLines.get(i));
                    if (state == null || state.isEmpty()) continue;
                    int tier = ChannelRule.stateTier(state);
                    if (tier > bestTier || (tier == bestTier && state.length() > bestLen)) {
                        bestState = state;
                        bestTier = tier;
                        bestLen = state.length();
                        bestLine = i;
                    }
                }
                if (!bestState.isEmpty()) {
                    bill.matchedState = bestState;
                    bill.stateLineIndex = bestLine;
                    if (channel.isFlowState(bestState)) {
                        bill.type = 2;
                    } else {
                        bill.type = channel.isIncomeState(bestState) ? 1 : 0;
                    }
                }
                // 强字段标签（时间/金额/账户/支付方式/商户/单号/详情等）作为账单页辅助证据
                java.util.Set<String> strongLabels = ChannelRule.findStrongFieldLabels(channel, normLines);
                bill.strongFieldLabelCount = strongLabels.size();
                if (!strongLabels.isEmpty()) {
                    bill.matchedFieldLabel = strongLabels.iterator().next();
                }
            }

            // 字段提取统一使用「仅 text」行（若调用方提供），页面级状态判定仍用含 desc 的行
            List<String> extractLines = normLines;
            if (valueLines != null && !valueLines.isEmpty()) {
                List<String> v = normalizeLines(text, valueLines);
                if (!v.isEmpty()) extractLines = v;
            }

            // 1.5 银行 App（农行/建行等未注册渠道）交易详情页的通用字段证据：
            //     「收支详情 + 交易时间/对方户名/对方账户/交易摘要/交易附言/余额」。
            BankDetailRules.Evidence bankEvidence = null;
            if (channel == null) {
                bankEvidence = BankDetailRules.detect(extractLines);
                bill.bankDetailTitle = bankEvidence.title;
                bill.bankDetailCoreLabelCount = bankEvidence.coreCount;
                bill.bankDetailLabelCount = bankEvidence.totalCount();
                bill.matchedBankDetailLabel = bankEvidence.firstLabel;
                if (bill.matchedFieldLabel.isEmpty() && !bankEvidence.firstLabel.isEmpty()) {
                    bill.matchedFieldLabel = bankEvidence.firstLabel;
                }
            }

            // 2. 金额提取：只计算一次候选列表并透传给主金额选取与语义解析器，避免重复正则扫描。
            boolean zeroPaymentAnchor = AmountRules.hasZeroPaymentAnchor(extractLines);
            List<AmountRules.AmountCandidate> amountCandidates = AmountRules.findAmountCandidates(extractLines);
            AmountRules.AmountCandidate cand = AmountRules.selectPrimaryAmount(amountCandidates);
            if (zeroPaymentAnchor && (cand == null || cand.priority >= 2)) {
                // 全额立减免单页（「支付成功\n¥0.00」）：不得把下方原价/优惠金额误提成实付
                cand = null;
                bill.amount = 0d;
                bill.amountLineIndex = -1;
                bill.amountExplicit = true;
            } else if (cand != null) {
                bill.amount = cand.value;
                bill.amountLineIndex = cand.lineIndex;
                bill.amountPositiveSign = cand.positiveSign;
                bill.amountNegativeSign = cand.negativeSign;
                bill.amountExplicit = cand.currencyMarked || cand.positiveSign || cand.negativeSign;
            } else {
                bill.amount = -1d;
            }

            // 3. 方向兜底：状态词未命中时，只看金额所在行及相邻行的符号/收支字样
            if (bill.type < 0 && cand != null) {
                int dir = directionFromAmountContext(extractLines, cand);
                if (dir >= 0) bill.type = dir;
            }
            // 3.02 仅 text 行未判出方向时，用含 contentDescription 的页面行再查一次相邻方向标记：
            //      招行「交易详情」把 支出/收入 放在 Image 的 contentDescription 里（如 D:【支出】），
            //      text 行只有无符号金额，只看 extractLines 永远判不出方向。
            if (bill.type < 0 && cand != null && extractLines != normLines && !normLines.isEmpty()) {
                int dir = directionFromPageLines(normLines, cand);
                if (dir >= 0) bill.type = dir;
            }
            // 3.05 银行详情页主金额无正负号时，用「交易类型：支出/收入」字段兜底判定方向
            if (bill.type < 0 && channel == null && bankEvidence != null
                    && BankDetailRules.isBankDetailEvidence(bankEvidence)) {
                int dir = BankDetailRules.directionFromTypeFields(extractLines);
                if (dir < 0 && extractLines != normLines && normLines != null && !normLines.isEmpty()) {
                    dir = BankDetailRules.directionFromTypeFields(normLines);
                }
                if (dir >= 0) bill.type = dir;
            }

            // 3.0 显式正号 / 紧邻金额的强收入短语：
            //     P1-1 资金状态一票否决——已命中明确状态词（如「支付成功」「退款成功」）时不再翻转方向；
            //     仅「交易成功」这类中性通用状态词允许被显式正号纠正（如「+0.01 / 交易成功」），
            //     营销词（「本单返现 3 元」等）不再把支出翻成收入。
            if (cand != null) {
                boolean neutralState = "交易成功".equals(bill.matchedState);
                boolean noState = bill.matchedState == null || bill.matchedState.isEmpty();
                if (bill.type == 0) {
                    if (cand.positiveSign && (noState || neutralState)) {
                        bill.type = 1;
                    } else if (noState && !cand.negativeSign
                            && strongIncomeNearAmount(extractLines, cand.lineIndex)) {
                        bill.type = 1;
                    }
                } else if (bill.type < 0 && strongIncomeNearAmount(extractLines, cand.lineIndex)) {
                    bill.type = 1;
                }
                // 银行结息/利息存入通知明确属于收入，避免被下方其他卡片或默认策略误判为支出
                if (bill.type != 1 && !cand.negativeSign
                        && (text.contains("结息通知") || text.contains("利息存入") || text.contains("结息交易提醒"))) {
                    bill.type = 1;
                }
            }

            // 3.1 自身账户互转识别（仅认明确的互转短语，或「转账」+ 收付款账户字段标签）。
            //     已命中状态词时仅当状态词本身是转账/提现语义才允许改成 type = 2。
            bill.transferEvidence = looksLikeInternalTransfer(extractLines);
            if (bill.transferEvidence) {
                String st = bill.matchedState == null ? "" : bill.matchedState;
                // 金额带显式「+」号且已判定为收入时，用户资金明确增加（如红包/收款入账），
                // 不得被兜底互转规则翻成内部转账（type = 2）。
                boolean explicitPositiveIncome = bill.type == 1 && cand != null && cand.positiveSign;
                if (!explicitPositiveIncome && (st.isEmpty() || st.contains("转") || st.contains("提现"))) {
                    bill.type = 2;
                }
            }

            // 3.2 终态与金额语义收口：待支付页不能因为出现“应付”就生成交易候选；
            // 成功的普通收支必须有唯一、明确的实付/实收金额，冲突时金额保持未知。
            NormalizedTransaction.Status semanticStatus =
                    TransactionStatusResolver.resolve(normLines.toArray(new String[0]));
            if (semanticStatus == NormalizedTransaction.Status.PENDING
                    || semanticStatus == NormalizedTransaction.Status.PROCESSING
                    || semanticStatus == NormalizedTransaction.Status.FAILED
                    || semanticStatus == NormalizedTransaction.Status.CANCELLED
                    || semanticStatus == NormalizedTransaction.Status.REFUND_PENDING) {
                bill.amount = -1d;
                bill.amountLineIndex = -1;
                bill.amountExplicit = false;
                bill.amountPositiveSign = false;
                bill.amountNegativeSign = false;
            } else if ((semanticStatus == NormalizedTransaction.Status.SUCCESS
                    || semanticStatus == NormalizedTransaction.Status.REFUND_SUCCESS)
                    && (bill.type == 0 || bill.type == 1) && !bill.transferEvidence) {
                if (zeroPaymentAnchor && bill.amount == 0d) {
                    // 保持全额抵扣免单的 0 元实付语义，避免语义金额解析器回填原价
                    bill.amountExplicit = true;
                } else {
                    boolean isRefund = semanticStatus == NormalizedTransaction.Status.REFUND_SUCCESS;
                    NormalizedTransaction.Direction semanticDir = bill.type == 1
                            ? NormalizedTransaction.Direction.INCOME
                            : NormalizedTransaction.Direction.EXPENSE;
                    NormalizedTransaction.AmountBreakdown semanticAmounts =
                            TransactionAmountResolver.resolveWithCandidates(
                                    extractLines, semanticStatus, semanticDir,
                                    "CNY", "shared_text_parser", amountCandidates);
                    NormalizedTransaction.Money settled = isRefund
                            ? semanticAmounts.refund
                            : (bill.type == 1 ? semanticAmounts.actualReceived : semanticAmounts.actualPaid);
                    if (semanticAmounts.conflict || settled == null) {
                        bill.amount = -1d;
                        bill.amountLineIndex = -1;
                        bill.amountExplicit = false;
                        bill.amountPositiveSign = false;
                        bill.amountNegativeSign = false;
                    } else {
                        double resolvedAmount = Double.parseDouble(settled.toMajorString());
                        if (Math.abs(bill.amount - resolvedAmount) > 0.0001d) {
                            bill.amountLineIndex = findEvidenceLineIndex(
                                    semanticAmounts,
                                    isRefund ? NormalizedTransaction.AmountRole.REFUND
                                            : (bill.type == 1
                                                    ? NormalizedTransaction.AmountRole.ACTUAL_RECEIVED
                                                    : NormalizedTransaction.AmountRole.ACTUAL_PAID),
                                    settled);
                            bill.amountPositiveSign = false;
                            bill.amountNegativeSign = false;
                        }
                        bill.amount = resolvedAmount;
                        bill.amountExplicit = true;
                    }
                }
            }

            // 4. 商户提取（三层优先级）：
            //    a) 标签 → 值配对（真实商户名，如「商户全称：益禾堂」）
            //    b) 金额上方紧邻标题兜底（如微信账单详情页的「链动小铺」）
            //    c) 渠道展示名 / 通用商户正则兜底
            //    微信「商户全称」常是「四川链动万商科技有限公司」「北京京邦达贸易有限公司」等
            //    营业执照主体，而用户一眼认得的是页面上方展示名（链动小铺 / 京东快递），
            //    所以当标签值是公司法人主体且页面有可用标题时，优先展示标题。
            String merchantFromLabel = LabelValueExtractor.extractMerchantIdentity(extractLines);
            String storeName = LabelValueExtractor.extractStoreName(extractLines);
            String productTitle = LabelValueExtractor.extractProductTitle(extractLines);
            String acquirerName = LabelValueExtractor.extractAcquirerName(extractLines);
            String paymentInstrument = LabelValueExtractor.extractPaymentInstrument(extractLines);
            bill.acquirerName = acquirerName;
            String titleMerchant = MerchantRules.extractFromLines(extractLines);
            if (isSameFieldValue(titleMerchant, acquirerName)
                    || isSameFieldValue(titleMerchant, paymentInstrument)) {
                titleMerchant = "";
            }
            // 通用标题兜底若与显式商品名称相同，说明它是商品标题而不是商户。
            if (!productTitle.isEmpty()
                    && (!titleMerchant.isEmpty())
                    && (productTitle.equals(titleMerchant)
                        || productTitle.contains(titleMerchant)
                        || titleMerchant.contains(productTitle))) {
                titleMerchant = "";
            }
            if (isSameFieldValue(merchantFromLabel, acquirerName)
                    || isSameFieldValue(merchantFromLabel, paymentInstrument)) merchantFromLabel = "";
            if (isSameFieldValue(storeName, acquirerName)
                    || isSameFieldValue(storeName, paymentInstrument)) storeName = "";
            if (!merchantFromLabel.isEmpty()) {
                // 银行「收支详情」页金额上方的大标题常是交易摘要/收支类型（如「钱包快付消费」
                // 「银联入账」），不是真实商户；此时以「对方户名」等标签配对结果为准。
                boolean bankDetailPreferLabel = channel == null && bill.bankDetailTitle;
                if (!bankDetailPreferLabel && !titleMerchant.isEmpty() && isCorporateEntityName(merchantFromLabel)
                        && !titleMerchant.equals(merchantFromLabel)) {
                    bill.merchant = titleMerchant;
                } else {
                    bill.merchant = merchantFromLabel;
                }
                bill.matchedLabel = "标签配对";
            } else if (!storeName.isEmpty()) {
                bill.merchant = storeName;
                bill.matchedLabel = "门店/店铺字段";
            } else if (!titleMerchant.isEmpty()) {
                bill.merchant = titleMerchant;
                bill.matchedLabel = "页面标题";
            } else if (productTitle.isEmpty()) {
                // 商户未知时留空，不用微信/支付宝/拼多多等渠道展示名冒充商户。
                bill.merchant = MerchantNameFilter.sanitize(MerchantRules.extract(text));
                if (MerchantNameFilter.isChannelName(bill.merchant)) bill.merchant = "";
            } else {
                bill.merchant = "";
                bill.matchedLabel = "仅识别到商品标题";
            }

            // 4.01 仅 text 行未提取到商户时（部分节点只暴露 desc），回退到含 desc 的全量行提取标题商户
            //      （MerchantRules 已过滤备注值/时间值/账户值等非商户标签值，不会把备注当商户）。
            if ((bill.merchant == null || bill.merchant.isEmpty()) && extractLines != normLines && !normLines.isEmpty()) {
                String fallbackTitle = MerchantRules.extractFromLines(normLines);
                if (isSameFieldValue(fallbackTitle, acquirerName) || isSameFieldValue(fallbackTitle, paymentInstrument)
                        || MerchantNameFilter.isChannelName(fallbackTitle)) {
                    fallbackTitle = "";
                }
                if (fallbackTitle != null && !fallbackTitle.isEmpty()
                        && (productTitle.isEmpty() || (!productTitle.equals(fallbackTitle)
                            && !productTitle.contains(fallbackTitle) && !fallbackTitle.contains(productTitle)))) {
                    bill.merchant = fallbackTitle;
                    bill.matchedLabel = "全量行标题兜底";
                }
            }

            // 4.0 提现详情页的目标银行卡属于支付工具，不是商户。
            // 只要页面同时具备提现/转账证据和明确提现标题，就让语义标题覆盖
            // 通用标题或「提现银行」字段误提取出的银行卡名称。
            if (bill.transferEvidence) {
                String withdrawalTitle = extractWithdrawalTitle(extractLines);
                if (!withdrawalTitle.isEmpty()) {
                    bill.merchant = withdrawalTitle;
                    bill.matchedLabel = "提现详情标题";
                }
            }

            // 4.05 商户名壳子剥离与清洗（如「支付宝-美团-某某药房」→「某某药房」）。
            //      只影响展示商户名，规则匹配 variants 仍由 LocalAutoTrackRulePack 负责。
            if (bill.merchant != null && !bill.merchant.isEmpty()) {
                try {
                    String stripped = com.example.budgetapp.recognition.LocalAutoTrackRulePack
                            .stripMerchantShells(com.example.budgetapp.recognition.LocalAutoTrackRulePack
                                    .normalize(bill.merchant));
                    String clean = MerchantNameFilter.sanitize(stripped);
                    if (clean != null && !clean.isEmpty()) {
                        bill.merchant = clean;
                    }
                } catch (Throwable ignored) {
                    // 剥离失败保留原始商户名
                }
            }
            // 清洗银行动账通知卡片左侧图标被 OCR 误认出的前导「回」字
            if (bill.merchant != null && bill.merchant.startsWith("回")
                    && (bill.merchant.contains("结息通知")
                        || bill.merchant.contains("账户变动")
                        || bill.merchant.contains("动账提醒")
                        || bill.merchant.contains("活期账户")
                        || bill.merchant.contains("储蓄账户"))) {
                bill.merchant = bill.merchant.substring(1).trim();
            }

            // 4.1 付款工具独立于商户/收单机构；优先按明确付款方式标签提取。
            bill.account = paymentInstrument;
            if (bill.account.isEmpty() && channel != null) {
                bill.account = LabelValueExtractor.extractAccount(extractLines, channel);
            }

            // 4.2 备注提取（转账备注/付款备注等），供摘要与分类共同使用
            bill.remark = LabelValueExtractor.extractRemark(extractLines);
            if ((bill.remark == null || bill.remark.isEmpty()) && !productTitle.isEmpty()) {
                bill.remark = productTitle;
            }

            // 5. 时间提取：只认带时间标签的值或完整日期+时分，并拒绝未来日期；同时记录时间精度
            long[] parsedTime = TimeRules.parseBillTimeWithPrecision(extractLines, System.currentTimeMillis());
            bill.time = parsedTime[0];
            bill.timePrecision = (int) parsedTime[1];
            bill.orderId = LabelValueExtractor.extractOrderId(extractLines);
            bill.transactionId = LabelValueExtractor.extractTransactionId(extractLines);

            return bill;
        }

        private static int findEvidenceLineIndex(NormalizedTransaction.AmountBreakdown breakdown,
                                                 NormalizedTransaction.AmountRole role,
                                                 NormalizedTransaction.Money value) {
            if (breakdown == null || breakdown.evidence == null || value == null) return -1;
            for (NormalizedTransaction.AmountEvidence ev : breakdown.evidence) {
                if (ev != null && ev.role == role && value.equals(ev.value) && ev.lineIndex >= 0) {
                    return ev.lineIndex;
                }
            }
            return -1;
        }

        private static boolean isSameFieldValue(String candidate, String fieldValue) {
            if (candidate == null || fieldValue == null) return false;
            return MerchantNameFilter.matchesAuxiliaryIdentity(candidate, fieldValue);
        }

        /** 把 text / lines 统一拆成去空白的行列表（兼容多行节点文本）。 */
        private static List<String> normalizeLines(String text, java.util.List<String> lines) {
            List<String> out = new ArrayList<>();
            if (lines != null && !lines.isEmpty()) {
                for (String l : lines) appendSplit(out, l);
            } else {
                appendSplit(out, text);
            }
            return out;
        }

        private static final java.util.regex.Pattern DATE_CN_LINE =
                java.util.regex.Pattern.compile(".*\\d{4}年.*");
        private static final java.util.regex.Pattern TIME_HM_LINE =
                java.util.regex.Pattern.compile(".*\\d{1,2}[:：]\\d{2}.*");

        /**
         * 统一清理行文本：NBSP、零宽字符、BOM 归一化，避免它们破坏状态词与关键词匹配。
         */
        static String cleanLineText(String raw) {
            if (raw == null) return "";
            String replaced = raw.replace('\u00A0', ' ');
            return ZERO_WIDTH_CHARS.matcher(replaced).replaceAll("").trim();
        }

        private static void appendSplit(List<String> out, String raw) {
            if (raw == null || raw.isEmpty()) return;
            String normalized = ZERO_WIDTH_CHARS.matcher(raw.replace('\u00A0', ' ')).replaceAll("");
            int start = 0;
            int len = normalized.length();
            while (start < len) {
                int end = normalized.indexOf('\n', start);
                if (end < 0) end = len;
                int sliceEnd = (end > start && normalized.charAt(end - 1) == '\r') ? end - 1 : end;
                if (sliceEnd > start) {
                    String t = normalized.substring(start, sliceEnd).trim();
                    if (!t.isEmpty()) out.add(t);
                }
                start = end + 1;
            }
        }

        /** 金额所在行/相邻一行的符号与收支字样方向判定（词表统一取自 {@link BillVocabulary}）。 */
        private static int directionFromAmountContext(List<String> lines, AmountRules.AmountCandidate c) {
            if (c.positiveSign) return 1;
            if (c.negativeSign) return 0;
            String line = c.line == null ? "" : c.line;
            boolean income = BillVocabulary.containsAny(line, BillVocabulary.INLINE_INCOME_WORDS);
            boolean expense = BillVocabulary.containsAny(line, BillVocabulary.INLINE_EXPENSE_WORDS);
            if (income && !expense) return 1;
            if (expense && !income) return 0;
            return directionFromAdjacentLines(lines, c.lineIndex);
        }

        /** 检查 amounts 行上下相邻行的方向标记（支持「支出」与带包裹/前缀的「D:【支出】」等 desc 文本）。 */
        private static int directionFromAdjacentLines(List<String> lines, int idx) {
            if (lines == null || lines.isEmpty()) return -1;
            for (int j : new int[]{idx - 1, idx + 1}) {
                if (j < 0 || j >= lines.size()) continue;
                int dir = BillVocabulary.directionOfLine(lines.get(j));
                if (dir >= 0) return dir;
            }
            return -1;
        }

        /**
         * 在含 contentDescription 的页面行里，按主金额所在行的全部出现位置回查相邻方向标记。
         * 金额候选行文本来自 valueLines，是 rawLines 的子集，因此可直接按行文本定位。
         */
        private static int directionFromPageLines(List<String> pageLines, AmountRules.AmountCandidate c) {
            String target = c.line == null ? "" : c.line.trim();
            if (target.isEmpty()) return -1;
            for (int i = 0; i < pageLines.size(); i++) {
                String pl = pageLines.get(i);
                if (pl == null || !target.equals(pl.trim())) continue;
                int dir = directionFromAdjacentLines(pageLines, i);
                if (dir >= 0) return dir;
            }
            return -1;
        }

        /** 只在金额行 ±1 行范围内检查强收入短语，避免页面其它位置的「退款成功」等字样误翻转方向。 */
        private static boolean strongIncomeNearAmount(List<String> lines, int amountLineIndex) {
            for (int i = Math.max(0, amountLineIndex - 1);
                 i <= Math.min(lines.size() - 1, amountLineIndex + 1); i++) {
                if (com.example.budgetapp.recognition.RecognitionRulePack
                        .looksLikeStrongIncome(lines.get(i))) {
                    return true;
                }
            }
            return false;
        }

        /**
         * 带上下文的解析：额外加载 TimeExp 全量时间正则作为兜底。
         *
         * <p>与 {@link #parse(ChannelRule, String)} 的差别仅在时间字段：
         * 固定格式正则全部失败时，用 TimeExp 判断文本中是否存在时间表达，
         * 命中则记录到 {@link ParsedBill#timeExpHit} 供上层决定是否采用（不强行换算成时间戳）。</p>
         *
         * <p>规则出处：附件4 base4_report.md B4-0d（assets/TimeExp.m 全量中文时间正则）。</p>
         */
        public static ParsedBill parse(android.content.Context ctx, ChannelRule channel, String text) {
            return parse(ctx, channel, text, null);
        }

        /**
         * 带上下文与行列表的解析：启用 TimeExp 兜底 + 标签→值配对。
         */
        public static ParsedBill parse(android.content.Context ctx, ChannelRule channel, String text,
                                       java.util.List<String> lines) {
            return parse(ctx, channel, text, lines, null);
        }

        /**
         * 带上下文、页面判定行与字段提取行的解析。
         */
        public static ParsedBill parse(android.content.Context ctx, ChannelRule channel, String text,
                                       java.util.List<String> lines,
                                       java.util.List<String> valueLines) {
            ParsedBill bill = parse(channel, text, lines, valueLines);
            if (ctx != null && bill.time <= 0) {
                TimeRules.ensureTimeExpLoaded(ctx);
                bill.timeExpHit = TimeRules.findTimeExpMatch(text);
            }
            return bill;
        }

        /**
         * 从提现详情页提取可读标题（如「零钱提现-到建设银行储蓄卡(4085)」→「零钱提现」）。
         */
        private static String extractWithdrawalTitle(List<String> lines) {
            if (lines == null) return "";
            for (String raw : lines) {
                if (raw == null) continue;
                String cleaned = MerchantNameFilter.sanitize(raw.trim());
                if (cleaned.isEmpty() || cleaned.length() > 30) continue;
                if (!cleaned.contains("提现")) continue;
                if (cleaned.startsWith("发起提现") || DATE_CN_LINE.matcher(cleaned).matches()
                        || TIME_HM_LINE.matcher(cleaned).matches()) {
                    continue;
                }
                if (cleaned.contains("金额") || cleaned.contains("时间") || cleaned.contains("单号")
                        || cleaned.contains("手续费") || cleaned.contains("服务费")
                        || cleaned.contains("申请") || cleaned.contains("银行处理中")
                        || cleaned.contains("到账")) {
                    continue;
                }
                int cut = cleaned.indexOf("-到");
                if (cut <= 0) cut = cleaned.indexOf("到");
                if (cut > 0 && cleaned.substring(0, cut).contains("提现")) {
                    return cleaned.substring(0, cut).trim();
                }
                return cleaned;
            }
            return "";
        }

        /**
         * 判断一个商户值是否是营业执照主体（公司/集团等），用于决定是否让页面展示标题优先。
         */
        public static boolean isCorporateEntityName(String name) {
            if (name == null) return false;
            String s = name.trim();
            if (s.isEmpty()) return false;
            return s.contains("有限公司") || s.contains("股份有限公司") || s.contains("集团")
                    || s.contains("企业") || s.contains("商贸") || s.contains("贸易")
                    || s.contains("科技") || s.contains("信息技术") || s.contains("实业")
                    || s.contains("控股") || s.endsWith("公司");
        }

        /**
         * 判断是否更像「本人账户之间的转出/转入」而不是一笔消费。
         *
         * <p>收紧后只认以下明确特征，避免「转入余额宝」之类的营销文案/普通页面误判成转账：</p>
         * <ol>
         *   <li>行内出现明确的互转短语（账户互转 / 内部转账 / 资金划转 / 本人转账 / 行内转账 / 跨行转账）；</li>
         *   <li>或页面同时出现「转账」字样与「付款账户/收款账户/转出账户/转入账户/到账账户/对方账户」字段标签；</li>
         *   <li>或本人钱包提现到银行卡（「零钱提现-到建设银行储蓄卡(4085)」「零钱提现」「提现到银行卡」等）。</li>
         * </ol>
         */
        private static boolean looksLikeInternalTransfer(List<String> lines) {
            if (lines == null || lines.isEmpty()) return false;
            final String[] phrases = {"账户互转", "内部转账", "资金划转", "本人转账", "行内转账", "跨行转账"};
            final String[] accountLabels = {
                    "付款账户", "收款账户", "转出账户", "转入账户", "到账账户", "对方账户"
            };
            boolean hasTransferWord = false;
            boolean hasAccountLabel = false;
            for (String raw : lines) {
                if (raw == null) continue;
                String compact = WHITESPACE_RUN.matcher(raw).replaceAll("");
                if (compact.isEmpty()) continue;
                for (String phrase : phrases) {
                    if (compact.contains(phrase) && compact.length() <= phrase.length() + 10) {
                        return true;
                    }
                }
                // 微信零钱/零钱通/余额宝提现：页面没有「转账」字样，但资金是在本人账户间划转。
                // 排除「提现手续费」这种费用行，避免把手续费单独记成转账。
                if (isWalletWithdrawalLine(compact)) {
                    return true;
                }
                if (containsTransferActionWord(compact)) hasTransferWord = true;
                for (String label : accountLabels) {
                    if (ChannelRule.lineHasLabel(raw, label)) hasAccountLabel = true;
                }
            }
            return hasTransferWord && hasAccountLabel;
        }

        private static final String[] TRANSFER_LABEL_PREFIXES = {
                "转账备注", "转账说明", "转账附言", "转账单号", "转账编号",
                "转账限额", "转账手续费", "转账方式", "转账渠道", "转账银行"
        };

        /**
         * 判断当前行是否包含「转账」动作语义，而不是「转账备注/转账单号/转账手续费」等字段标签。
         * 避免红包、收款页里的「转账备注」标签被当成互转动词，与「对方账户」等标签叠加误判为内部转账。
         */
        private static boolean containsTransferActionWord(String compact) {
            if (compact == null || !compact.contains("转账")) return false;
            String cleaned = compact;
            for (String tag : TRANSFER_LABEL_PREFIXES) {
                cleaned = cleaned.replace(tag, "");
            }
            return cleaned.contains("转账");
        }

        private static final String[] WITHDRAWAL_INFO_WORDS = {
                    "手续费", "规则", "说明", "公告", "帮助", "通知", "限额", "额度", "免手",
                    "常见问题", "客服", "指引", "介绍", "广告", "活动", "领取", "优惠", "攻略", "教程", "百科"
            };

        /** 单行是否明确描述「钱包提现到银行卡」（本人账户互转）。 */
        private static boolean isWalletWithdrawalLine(String compact) {
            if (compact == null || compact.isEmpty()) return false;
            if (!compact.contains("提现")) return false;
            for (String info : WITHDRAWAL_INFO_WORDS) {
                if (compact.contains(info)) return false;
            }
            // 明确到的银行卡/储蓄卡/信用卡，或页面标题「零钱提现-到建设银行…」
            boolean toBankCard = compact.contains("储蓄卡") || compact.contains("银行卡")
                    || compact.contains("借记卡") || compact.contains("信用卡")
                    || compact.contains("到账") || compact.contains("到账银行");
            boolean wallet = compact.contains("零钱") || compact.contains("余额宝") || compact.contains("零钱通")
                    || compact.contains("钱包") || compact.contains("提现银行");
            if (wallet && (toBankCard || compact.contains("提现到") || compact.contains("提现-"))) {
                return true;
            }
            // 「零钱提现-到建设银行储蓄卡(4085)」这类页面标题本身就是提现详情页的直接证据
            return compact.contains("零钱提现") || compact.startsWith("提现-到")
                    || compact.startsWith("提现到");
        }

        /**
         * 从多行文本中提取非空行，供 OCR 与节点树共用。
         */
        public static List<String> splitLines(String text) {
            List<String> out = new ArrayList<>();
            if (text == null || text.isEmpty()) return out;
            appendSplit(out, text);
            return out;
        }
    }
}
