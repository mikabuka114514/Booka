package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.util.Log;

import com.example.budgetapp.util.CategoryPresetDefinitions;
import com.example.budgetapp.recognition.DefaultCategoryRules;
import com.example.budgetapp.util.AutoAssetManager;
import com.example.budgetapp.util.CategoryManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 决策层：把解析结果映射为可直接落库的记账参数。
 *
 * <p>规则依据（汇总报告第二、三节）：</p>
 * <ul>
 *   <li>分类映射：渠道默认分类优先，其次用户关键词，最后「其他」</li>
 *   <li>账户映射：渠道账户词命中 → 用该账户；否则默认账户（出处：附件3 B3-26 渠道→账户映射）</li>
 *   <li>重复账单检查：金额相同 + 时间相近（1 分钟内）（出处：附件2 B2-13）</li>
 * </ul>
 */
public final class DecisionEngine {

    /** 翻看历史账单熔断窗口：交易时间早于当前 10 分钟以上的页面/详情不自动弹窗。 */
    public static final long STALE_BILL_WINDOW_MS = 10 * 60 * 1000L;

    /** 重复账单时间窗口：1 分钟。出处：附件2 base2_report.md B2-13「金额相同 + 时间相近（1 分钟以内）」。 */
    public static final long DUPLICATE_WINDOW_MS = 60_000L;

    /** 金额比较容差（分）。 */
    private static final double AMOUNT_EPSILON = 0.005d;

    private DecisionEngine() {
    }

    /**
     * 决策结果。
     */
    public static final class Decision {
        public double amount;
        public int type;
        public String category = "";
        public String subCategory = "";
        public String merchant = "";
        public String remark = "";
        public int assetId = -1;
        /** 转账模式下的转入账户 ID（内部转账/信用还款的双向账户路由；-1 表示未确定）。 */
        public int transferToAssetId = -1;
        public long time = -1L;
        public boolean duplicate = false;
        /** 命中重复时用于提示的文案。 */
        public String duplicateMessage = "";

        // ===== 本地规则总库（层 1/2）附加决策信息 =====
        /** 命中层 1 绝对屏蔽词：调用方必须直接丢弃该笔账单，不弹窗、不落库。 */
        public boolean blocked = false;
        /** 层 2 判定：内部转账/投资流转/退款/特殊往来，不计入收支统计。 */
        public boolean excludeFromStats = false;
        /** 层 2 判定：不计入预算。 */
        public boolean excludeFromBudget = false;
        /** 层 2 特殊标记（如「退款冲正」「押金往来（应收款）」）。 */
        public String specialTag = "";
        /** 本地规则命中的关键词（便于回溯与日志）。 */
        public String matchedRuleKeyword = "";
        /** 本地规则命中的规则组 ID（层 1 屏蔽/层 2 流转/层 4-8 分类，便于回溯与日志）。 */
        public String matchedGroupId = "";
        /** 层 2 命中的规则组 ID（供双向账户路由判断）。 */
        public String flowGroupId = "";
        /** 按层 8.3 策略建议静默入账（仅策略标记，不绕过用户确认流程）。 */
        public boolean suggestSilent = false;
        /** 层 2 退款/押金退回：类型仍记 0（不计收支），但资产方向应为入账。 */
        public boolean refundInflow = false;

        // ===== 置信度门控（防误分类 / 防二次劳动）=====
        /** 置信度，取值范围 [0, 1]。由命中规则层级与硬条件共同决定。 */
        public double confidence = 0.5d;
        /** 分类来源（如「用户分类规则」「平台显式分类」「内置分类规则」「兜底分类」）。 */
        public String decisionSource = "";
        /** 候选分类（最多 3 个，格式「一级/二级」，首选在前）。 */
        public final java.util.List<String> candidates = new ArrayList<>();

        /** 是否达到自动入账置信度阈值（参考值：>= 0.85）。 */
        public boolean isHighConfidence() {
            return confidence >= DecisionEngine.CONFIDENCE_AUTO_POST;
        }

        /** 是否属于中等置信度待确认区间（0.60 <= score < 0.85）。 */
        public boolean isMediumConfidence() {
            return confidence >= DecisionEngine.CONFIDENCE_PENDING_REVIEW
                    && confidence < DecisionEngine.CONFIDENCE_AUTO_POST;
        }

        /** 是否属于低置信度（< 0.60），不得自动入账。 */
        public boolean isLowConfidence() {
            return confidence < DecisionEngine.CONFIDENCE_PENDING_REVIEW;
        }
    }

    /** 高可信自动入账阈值（moji-android PRD 参考值，可按真机样本校准）。 */
    public static final double CONFIDENCE_AUTO_POST = 0.85d;
    /** 中等置信度待确认阈值（低于此值不得自动入账）。 */
    public static final double CONFIDENCE_PENDING_REVIEW = 0.60d;
    /** 大额门控阈值（>= 该金额禁止静默自动入账，必须弹确认窗）。 */
    public static final double AUTO_POST_MAX_AMOUNT = 500d;
    /** 用户规则覆盖层 1/层 2 时的置信度封顶（< 0.85，强制进入确认窗）。 */
    private static final double USER_OVERRIDE_MAX_CONFIDENCE = 0.79d;

    /** 是否满足自动入账的硬条件：金额有限且有效、方向在 [0, 2]、未被屏蔽。 */
    public static boolean meetsHardConditions(Decision d) {
        return d != null && !d.blocked
                && Double.isFinite(d.amount) && d.amount > 0d
                && d.type >= 0 && d.type <= 2;
    }

    /** 综合用户设置与决策置信度，判断是否允许静默自动入账。 */
    public static boolean shouldAutoPost(Context ctx, Decision d) {
        if (ctx == null || !meetsHardConditions(d)) return false;
        com.example.budgetapp.util.AssistantConfig cfg =
                new com.example.budgetapp.util.AssistantConfig(ctx);
        if (!cfg.isAutoTrackSilentPostEnabled()) return false;
        if (cfg.isLargeAmountConfirmEnabled() && d.amount >= AUTO_POST_MAX_AMOUNT) return false;
        if (cfg.isLowConfidenceConfirmEnabled() && d.confidence < CONFIDENCE_AUTO_POST) return false;
        return true;
    }

    /** 静默自动入账后是否显示轻提示。 */
    public static boolean shouldShowSilentPostToast(Context ctx) {
        return ctx != null && new com.example.budgetapp.util.AssistantConfig(ctx).isSilentPostToastEnabled();
    }

    /** 是否允许静默自动入账（集中落实 AGENTS.md 硬门控：高置信度、非大额、非转账/退款/不计收支/特殊流转）。 */
    public static boolean canSilentAutoPost(Decision d) {
        return meetsHardConditions(d)
                && d.isHighConfidence()
                && d.amount < AUTO_POST_MAX_AMOUNT
                && d.type != 2
                && !d.refundInflow
                && !d.excludeFromStats
                && !d.excludeFromBudget
                && (d.specialTag == null || d.specialTag.isEmpty());
    }

    private static String formatCandidate(String category, String subCategory) {
        String c = category == null ? "" : category.trim();
        String s = subCategory == null ? "" : subCategory.trim();
        if (c.isEmpty()) return s;
        return s.isEmpty() ? c : (c + "/" + s);
    }

    private static void appendCandidate(Decision d, String category, String subCategory) {
        if (d == null) return;
        String formatted = formatCandidate(category, subCategory);
        if (formatted.isEmpty()) return;
        if (d.candidates.contains(formatted)) return;
        if (d.candidates.size() >= 3) return;
        d.candidates.add(formatted);
    }

    /**
     * 生成记账决策。
     *
     * @param ctx     上下文，用于读取用户关键词与资产
     * @param bill    解析结果
     * @param nowTime 当前时间戳，用于补齐缺失的账单时间
     */
    /**
     * Generates a bookkeeping decision directly from a canonical {@link NormalizedTransaction}.
     */
    private static final class DecisionInput {
        final double amount;
        final int type;
        final String merchant;
        final long time;
        final String rawText;
        final String matchedState;
        final String account;
        final ChannelRule channel;
        final String sourcePackage;
        final String vetoReason;
        final boolean vetoBlocks;
        final boolean isBankSmsSource;

        DecisionInput(double amount, int type, String merchant, long time,
                      String rawText, String matchedState, String account,
                      ChannelRule channel, String sourcePackage) {
            this(amount, type, merchant, time, rawText, matchedState, account,
                    channel, sourcePackage, "", false, false);
        }

        DecisionInput(double amount, int type, String merchant, long time,
                      String rawText, String matchedState, String account,
                      ChannelRule channel, String sourcePackage,
                      boolean isBankSmsSource) {
            this(amount, type, merchant, time, rawText, matchedState, account,
                    channel, sourcePackage, "", false, isBankSmsSource);
        }

        DecisionInput(double amount, int type, String merchant, long time,
                      String rawText, String matchedState, String account,
                      ChannelRule channel, String sourcePackage,
                      String vetoReason, boolean vetoBlocks) {
            this(amount, type, merchant, time, rawText, matchedState, account,
                    channel, sourcePackage, vetoReason, vetoBlocks, false);
        }

        DecisionInput(double amount, int type, String merchant, long time,
                      String rawText, String matchedState, String account,
                      ChannelRule channel, String sourcePackage,
                      String vetoReason, boolean vetoBlocks, boolean isBankSmsSource) {
            this.amount = Double.isFinite(amount) ? amount : 0d;
            this.type = (type >= 0 && type <= 2) ? type : -1;
            this.merchant = merchant == null ? "" : merchant;
            this.time = time;
            this.rawText = rawText == null ? "" : rawText;
            this.matchedState = matchedState == null ? "" : matchedState;
            this.account = account == null ? "" : account;
            this.channel = channel;
            this.sourcePackage = sourcePackage == null ? "" : sourcePackage;
            this.vetoReason = vetoReason == null ? "" : vetoReason;
            this.vetoBlocks = vetoBlocks;
            this.isBankSmsSource = isBankSmsSource;
        }

        static DecisionInput fromLegacy(ParsedBill bill) {
            return fromLegacy(bill, null);
        }

        static DecisionInput fromLegacy(ParsedBill bill, String sourcePackageOverride) {
            if (bill == null) return null;
            String pkg = (sourcePackageOverride != null && !sourcePackageOverride.isEmpty())
                    ? sourcePackageOverride
                    : (bill.channel != null ? packageOf(bill.channel) : "");
            boolean bankSms = (bill.sourceInstitutionName != null && !bill.sourceInstitutionName.isEmpty())
                    || "sms".equalsIgnoreCase(pkg);
            return new DecisionInput(
                    bill.amount,
                    bill.type,
                    bill.merchant,
                    bill.time,
                    bill.rawText,
                    bill.matchedState,
                    bill.account,
                    bill.channel,
                    pkg,
                    bankSms);
        }

        static DecisionInput fromNormalized(NormalizedTransaction tx) {
            if (tx == null) return null;
            double amount = 0d;
            NormalizedTransaction.Money money = tx.suggestedSettlementAmount();
            if (money != null) {
                try {
                    amount = Double.parseDouble(money.toMajorString());
                } catch (RuntimeException ignored) {
                }
            }
            int type = -1;
            if (tx.direction != null) {
                switch (tx.direction) {
                    case EXPENSE: type = 0; break;
                    case INCOME: type = 1; break;
                    case INTERNAL_TRANSFER: type = 2; break;
                    default: break;
                }
            }
            String merchant = "";
            if (tx.merchant != null) {
                NormalizedTransaction.MerchantIdentity m = tx.merchant;
                if (m.shortName != null && !m.shortName.isEmpty()) merchant = m.shortName;
                else if (m.displayName != null && !m.displayName.isEmpty()) merchant = m.displayName;
                else if (m.legalName != null && !m.legalName.isEmpty()) merchant = m.legalName;
                else if (m.storeName != null && !m.storeName.isEmpty()) merchant = m.storeName;
                else if (m.counterpartyName != null && !m.counterpartyName.isEmpty()) merchant = m.counterpartyName;
                else if (m.raw != null) merchant = m.raw;
            }
            long time = tx.transactionTime != null && tx.transactionTime.epochMillis > 0L
                    ? tx.transactionTime.epochMillis : 0L;
            String account = tx.instrument != null && tx.instrument.label != null
                    ? tx.instrument.label : "";
            String pkg = tx.sourcePackage == null ? "" : tx.sourcePackage;
            ChannelRule channel = resolveChannel(pkg, tx.channelId);
            String state = statusLabel(tx.status);
            String vetoReason = "";
            boolean vetoBlocks = false;
            if (tx.blocksConfirmationByStatus()) {
                vetoReason = "非终态(" + (tx.status != null ? tx.status.name() : "UNKNOWN") + ")";
                vetoBlocks = true;
            } else if (tx.amounts != null && tx.amounts.conflict) {
                vetoReason = "金额存在冲突";
            }
            boolean bankSms = tx.sourceKind == NormalizedTransaction.SourceKind.SMS || "sms".equalsIgnoreCase(pkg);
            return new DecisionInput(amount, type, merchant, time, tx.rawText, state, account,
                    channel, pkg, vetoReason, vetoBlocks, bankSms);
        }

        private static ChannelRule resolveChannel(String pkg, String channelId) {
            if (pkg == null || pkg.isEmpty()) return null;
            try {
                List<ChannelRule> rules = ChannelRegistry.forPackage(pkg);
                if (rules == null || rules.isEmpty()) return null;
                if (channelId != null && !channelId.isEmpty()) {
                    for (ChannelRule r : rules) {
                        if (r != null && channelId.equals(r.id)) return r;
                    }
                }
                return rules.get(0);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static String statusLabel(NormalizedTransaction.Status status) {
            if (status == null || status == NormalizedTransaction.Status.UNKNOWN) return "";
            switch (status) {
                case SUCCESS:
                    return "交易成功";
                case REFUND_SUCCESS:
                    return "退款成功";
                default:
                    return "";
            }
        }
    }

    public static Decision decide(Context ctx, NormalizedTransaction tx, long nowTime) {
        if (tx == null) return new Decision();
        return decideInternal(ctx, DecisionInput.fromNormalized(tx), nowTime);
    }

    public static Decision decide(Context ctx, ParsedBill bill, long nowTime) {
        if (bill == null) return new Decision();
        return decideInternal(ctx, DecisionInput.fromLegacy(bill), nowTime);
    }

    /** 支持为无渠道（bill.channel == null，如银行 App/OCR）显式传入来源包名以启用资产匹配。 */
    public static Decision decide(Context ctx, ParsedBill bill, String sourcePackage, long nowTime) {
        if (bill == null) return new Decision();
        return decideInternal(ctx, DecisionInput.fromLegacy(bill, sourcePackage), nowTime);
    }

    private static final ThreadLocal<java.util.Map<Integer, java.util.Map<String, java.util.List<String>>>>
            ACTIVE_TREE_SCOPE = new ThreadLocal<>();

    private static java.util.Map<String, java.util.List<String>> activeTree(Context ctx, int type) {
        if (ctx == null) {
            return type == 1
                    ? CategoryPresetDefinitions.getPresetIncomeTree()
                    : CategoryPresetDefinitions.getPresetExpenseTree();
        }
        java.util.Map<Integer, java.util.Map<String, java.util.List<String>>> scope = ACTIVE_TREE_SCOPE.get();
        if (scope != null) {
            java.util.Map<String, java.util.List<String>> cached = scope.get(type);
            if (cached != null) return cached;
            java.util.Map<String, java.util.List<String>> built = DefaultCategoryRules.buildActiveTree(ctx, type);
            scope.put(type, built);
            return built;
        }
        return DefaultCategoryRules.buildActiveTree(ctx, type);
    }

    private static Decision decideInternal(Context ctx, DecisionInput bill, long nowTime) {
        boolean ownsScope = ACTIVE_TREE_SCOPE.get() == null;
        if (ownsScope) {
            ACTIVE_TREE_SCOPE.set(new java.util.HashMap<>());
        }
        try {
            return decideInternalScoped(ctx, bill, nowTime);
        } finally {
            if (ownsScope) ACTIVE_TREE_SCOPE.remove();
        }
    }

    private static Decision decideInternalScoped(Context ctx, DecisionInput bill, long nowTime) {
        Decision d = new Decision();
        if (bill == null) return d;

        d.amount = bill.amount;
        // 方向未知或超出 [0, 2] 时保持 -1（未知），不得默认按支出；调用方应转确认或跳过。
        d.type = (bill.type >= 0 && bill.type <= 2) ? bill.type : -1;
        d.merchant = bill.merchant != null ? bill.merchant : "";
        d.time = bill.time > 0 ? bill.time : nowTime;
        final int originalType = d.type;
        final boolean stateLocked = bill.matchedState != null && !bill.matchedState.isEmpty();

        if (bill.vetoBlocks) {
            d.blocked = true;
            d.confidence = 0d;
            d.decisionSource = bill.vetoReason;
            return d;
        }

        String subject = buildSubject(bill);
        String overrideSubject = userRuleSubject(bill);
        String rawForGate = (bill.rawText != null && !bill.rawText.isEmpty()) ? bill.rawText : subject;
        // 层 1 保留完整原始文本（避免漏掉验证码/失败通知），层 2 与分类使用剥离非主体行后的主体文本。
        String flowGate = subject.isEmpty() ? rawForGate : subject;

        CategoryChoice chosen = null;
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match yieldHit = null;
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Result flow = null;
        boolean handledByRule = false;

        // 0. 本地规则总库层 1：绝对屏蔽词直接丢弃；仅非硬阻断（营销/物流等软词）允许按商户名有限纠偏
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match block =
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchBlock(rawForGate);
        if (block != null) {
            if (!com.example.budgetapp.recognition.LocalAutoTrackRulePack.isHardBlockWord(block.keyword)) {
                chosen = matchUserRuleChoice(ctx, bill, d.type, overrideSubject, true);
            }
            if (chosen == null) {
                d.blocked = true;
                d.matchedRuleKeyword = block.keyword;
                d.matchedGroupId = block.groupId;
                d.remark = "屏蔽词:" + block.keyword;
                d.confidence = 0d;
                d.decisionSource = "层1屏蔽词";
                return d;
            }
        }

        // 0.4 优先级 1：活期收益先截胡（先于内部转账，防止「余额宝收益」被当成转入转出）
        if (chosen == null) {
            yieldHit = com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchYield(flowGate);
            if (yieldHit != null) {
                chosen = matchUserRuleChoice(ctx, bill, d.type, overrideSubject, true);
                if (chosen == null) {
                    d.type = 1;
                    d.category = yieldHit.category;
                    d.subCategory = yieldHit.subCategory;
                    d.matchedRuleKeyword = yieldHit.keyword;
                    d.matchedGroupId = yieldHit.groupId;
                    d.confidence = (stateLocked && originalType >= 0 && originalType != d.type) ? 0.55d : 0.95d;
                    d.decisionSource = "本地规则·活期收益";
                    handledByRule = true;
                }
            }
        }

        if (chosen == null && !handledByRule) {
            // 0.5 本地规则总库层 2：非消费资金流转（内部转账/投资申赎/还款/退款冲正/特殊往来）
            flow = com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchFlow(flowGate);
            if (flow == null && bill.isBankSmsSource
                    && bill.rawText != null && bill.rawText.contains("退款")
                    && !bill.rawText.contains("未退款") && !bill.rawText.contains("不予退款")) {
                // 银行动账短信常用简写“在xx退款xx元”，在此收口为退款冲正（type=0 + refundInflow + excludeFromStats）
                flow = com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchFlow("退款成功");
            }
            // 「+金额」的明确入账页（红包/收款入零钱等）不是本人钱包充值，不应用钱包转入规则把收入翻成转账。
            if (flow != null && flow.kind == com.example.budgetapp.recognition.LocalAutoTrackRulePack.Kind.TRANSFER
                    && "L2-WALLET-IN".equals(flow.groupId) && bill.type == 1
                    && hasExplicitPlusAmount(bill.rawText)) {
                flow = null;
            }
            if (flow != null) {
                d.excludeFromStats = flow.excludeFromStats;
                d.excludeFromBudget = flow.excludeFromBudget;
                d.specialTag = flow.specialTag;
                d.matchedRuleKeyword = flow.keyword;
                d.matchedGroupId = flow.groupId;
                switch (flow.kind) {
                    case TRANSFER:
                    case REPAYMENT:
                        d.type = 2;
                        d.category = flow.category;
                        d.subCategory = flow.subCategory;
                        break;
                    case REFUND:
                        d.refundInflow = true;
                        d.type = 0;
                        applyFlowCategory(ctx, d, flow.category, flow.subCategory);
                        break;
                    case SPECIAL:
                    default:
                        d.type = 0;
                        applyFlowCategory(ctx, d, flow.category, flow.subCategory);
                        break;
                }
                d.flowGroupId = flow.groupId;
                d.confidence = (stateLocked && originalType >= 0 && originalType != d.type) ? 0.55d : 0.94d;
                d.decisionSource = "本地规则·资金流转";
                handledByRule = true;
                // 资金流转标记不得被用户分类规则静默清空；仅允许非转账流转按商户覆盖分类且置信度封顶 < 0.85
                if (d.type == 0 || d.type == 1) {
                    chosen = matchUserRuleChoice(ctx, bill, d.type, overrideSubject, true);
                }
            } else if (d.type == 2) {
                // 1. 分类：转账不参与消费分类；使用标准资金流转树
                d.category = "内部转账";
                d.subCategory = "";
                d.confidence = 0.90d;
                d.decisionSource = "转账状态";
                handledByRule = true;
            } else {
                chosen = resolveCategory(ctx, bill, d.type, subject);
            }
        }

        if (chosen != null) {
            // P0-1：单参构造的 type = -1 表示“不修改方向”，不得覆盖解析阶段得到的方向。
            // P1-1：已命中明确状态词（如「支付成功」）时，只允许分类层保持原方向；方向翻转仅对无状态词账单生效。
            if (stateLocked && chosen.type >= 0 && chosen.type != d.type) {
                CategoryChoice lockedFallback = fallbackChoice(ctx, d.type);
                if (lockedFallback != null) {
                    d.category = lockedFallback.category;
                    d.subCategory = lockedFallback.subCategory;
                } else {
                    d.category = "";
                    d.subCategory = "";
                }
                d.confidence = Math.min(chosen.confidence, 0.55d);
                d.decisionSource = chosen.source + "(方向锁定兜底)";
            } else {
                if (chosen.type >= 0) {
                    d.type = chosen.type;
                }
                d.category = chosen.category;
                d.subCategory = chosen.subCategory;
                d.confidence = chosen.confidence;
                d.decisionSource = chosen.source;
                if (chosen.suggestSilent) {
                    d.suggestSilent = true;
                }
                if (chosen.keyword != null && !chosen.keyword.isEmpty()) {
                    d.matchedRuleKeyword = chosen.keyword;
                }
                if (chosen.groupId != null && !chosen.groupId.isEmpty()) {
                    d.matchedGroupId = chosen.groupId;
                }
            }
        }

        // 3. 备注：记录渠道与命中状态，便于回溯
        StringBuilder remark = new StringBuilder();
        if (bill.channel != null) {
            remark.append(bill.channel.displayName);
        }
        if (bill.matchedState != null && !bill.matchedState.isEmpty()) {
            if (remark.length() > 0) remark.append(" · ");
            remark.append(bill.matchedState);
        }
        if (!d.specialTag.isEmpty()) {
            if (remark.length() > 0) remark.append(" · ");
            remark.append(d.specialTag);
        }
        d.remark = remark.toString();

        // 4. 账户：渠道账户词 → 默认账户
        d.assetId = resolveAsset(ctx, bill);

        // 4.5 双向账户路由：内部转账/信用还款同时确定转出账户（assetId）与转入账户（transferToAssetId）
        if (flow != null && d.type == 2) {
            resolveFlowAccounts(ctx, bill, flowGate, d);
        }

        // 5. 候选分类（首选在前）+ 硬条件否决
        appendCandidate(d, d.category, d.subCategory);
        if (d.confidence < CONFIDENCE_AUTO_POST && ctx != null) {
            try {
                String[] fb = chooseFallbackCategory(d.type == 1 ? 1 : 0,
                        activeTree(ctx, d.type == 1 ? 1 : 0));
                if (fb != null) appendCandidate(d, fb[0], fb[1]);
            } catch (Throwable t) {
                debugLog("append fallback candidate failed", t);
            }
        }
        // 硬条件否决：金额缺失 / 方向未知 / 金额冲突时置信度清零，任何层级命中都不得自动入账。
        if (!bill.vetoReason.isEmpty() || !meetsHardConditions(d)) {
            d.confidence = 0d;
            if (!bill.vetoReason.isEmpty()) {
                d.decisionSource = bill.vetoReason;
            } else if (d.decisionSource == null || d.decisionSource.isEmpty()) {
                d.decisionSource = "硬条件不满足";
            }
        }

        return d;
    }

    /** 仅用于层 1/层 2 纠偏的受信任商户文本，避免未受信任整页文本命中宽泛关键词穿透门控。 */
    private static String userRuleSubject(DecisionInput bill) {
        if (bill == null) return "";
        String merchant = bill.merchant != null ? bill.merchant.trim() : "";
        if (merchant.isEmpty()) return "";
        String canonical = com.example.budgetapp.recognition.LocalAutoTrackRulePack.canonicalMerchant(merchant);
        return canonical.isEmpty() ? merchant : canonical;
    }

    /** 用户显式规则（AutoTag + 用户分类关键词）：仅对支出/收入（type 0/1）生效；覆盖层 1/2 时置信度封顶 < 0.85。 */
    private static CategoryChoice matchUserRuleChoice(Context ctx, DecisionInput bill, int type,
                                                        String subject, boolean isOverride) {
        if (ctx == null || bill == null || (type != 0 && type != 1)
                || subject == null || subject.trim().isEmpty()) return null;
        java.util.Map<String, java.util.List<String>> tree = null;
        try {
            tree = activeTree(ctx, type);
        } catch (Throwable t) {
            debugLog("buildActiveTree for user rule failed", t);
        }
        try {
            boolean autoTagOn = new com.example.budgetapp.util.AssistantConfig(ctx).isAutoTagEnabled();
            String tagCategory = autoTagOn ? AutoTagStore.matchCategory(ctx, subject, bill.amount) : null;
            if (tagCategory != null && !tagCategory.trim().isEmpty()
                    && tree != null && tree.containsKey(tagCategory.trim())) {
                double conf = isOverride ? USER_OVERRIDE_MAX_CONFIDENCE : 0.95d;
                return new CategoryChoice(-1, tagCategory.trim(), "", false, conf,
                        "用户规则(AutoTag)", "AutoTag", "USER-AUTOTAG");
            }
        } catch (Throwable t) {
            debugLog("AutoTag match failed", t);
        }
        try {
            com.example.budgetapp.util.CategoryRule rule =
                    com.example.budgetapp.util.AiCategoryRuleManager.findMatchingRule(ctx, type, subject);
            if (rule != null) {
                double conf = isOverride ? USER_OVERRIDE_MAX_CONFIDENCE : 0.93d;
                return new CategoryChoice(-1, rule.getCategory(), rule.getSubCategory(), false,
                        conf, "用户分类规则", rule.getKeyword(), "USER-KEYWORD");
            }
        } catch (Throwable t) {
            debugLog("AiCategoryRule match failed", t);
        }
        return null;
    }

    /**
     * 第零层硬规则（活期收益 + 非消费资金流转）：供离线截图、小爱、账单导入等非 {@link #decide} 通道在分类前统一调用。
     *
     * <p>返回 {@code null} 表示未命中；命中时可直接使用返回对象上的 type / category / subCategory /
     * excludeFromStats / excludeFromBudget / refundInflow / specialTag。</p>
     *
     * @param ctx          可为 null（纯逻辑单测）
     * @param fallbackType 调用方已识别的方向（0 支出 / 1 收入）
     * @param subject      商户 + 页面/账单主体文本
     */
    public static Decision matchHardFlow(Context ctx, int fallbackType, String subject) {
        if (subject == null || subject.trim().isEmpty()) return null;
        String s = subject.trim();
        Decision d = new Decision();
        d.type = fallbackType;

        // 1. 活期收益先截胡（先于内部转账，防止「余额宝收益」被当成转入转出）
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match yield =
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchYield(s);
        if (yield != null) {
            d.type = 1;
            d.matchedRuleKeyword = yield.keyword;
            d.matchedGroupId = yield.groupId;
            d.specialTag = yield.groupLabel != null ? yield.groupLabel : "";
            String[] mapped = null;
            try {
                java.util.Map<String, java.util.List<String>> incomeTree = activeTree(ctx, 1);
                mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                        1, yield.category, yield.subCategory, incomeTree);
            } catch (Throwable t) {
                debugLog("matchHardFlow yield map failed", t);
            }
            if (mapped != null) {
                d.category = mapped[0];
                d.subCategory = mapped[1];
            } else {
                d.category = yield.category;
                d.subCategory = yield.subCategory;
            }
            d.confidence = 0.95d;
            d.decisionSource = "本地规则·活期收益";
            appendCandidate(d, d.category, d.subCategory);
            return d;
        }

        // 2. 非消费资金流转（内部转账/投资申赎/还款/退款冲正/特殊往来）
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Result flow =
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchFlow(s);
        if (flow == null) return null;
        d.excludeFromStats = flow.excludeFromStats;
        d.excludeFromBudget = flow.excludeFromBudget;
        d.specialTag = flow.specialTag;
        d.matchedRuleKeyword = flow.keyword;
        d.matchedGroupId = flow.groupId;
        d.flowGroupId = flow.groupId;
        switch (flow.kind) {
            case TRANSFER:
            case REPAYMENT:
                d.type = 2;
                d.category = flow.category;
                d.subCategory = flow.subCategory;
                break;
            case REFUND:
                d.refundInflow = true;
                d.type = 0;
                applyFlowCategory(ctx, d, flow.category, flow.subCategory);
                break;
            case SPECIAL:
            default:
                d.type = 0;
                applyFlowCategory(ctx, d, flow.category, flow.subCategory);
                break;
        }
        d.confidence = 0.94d;
        d.decisionSource = "本地规则·资金流转";
        appendCandidate(d, d.category, d.subCategory);
        return d;
    }

    /**
     * 账单文件导入专用分类：按用户规则 → 平台显式分类 → 本地规则层 → 内置规则 → 兜底顺序解析分类，
     * 不执行屏蔽词丢弃与流转拦截（流转由调用方先经 {@link #matchHardFlow} 处理）。
     */
    public static Decision classifyImported(Context ctx, NormalizedTransaction tx, int type) {
        return classifyImportedInternal(ctx, DecisionInput.fromNormalized(tx), type);
    }

    public static Decision classifyImported(Context ctx, ParsedBill bill, int type) {
        return classifyImportedInternal(ctx, DecisionInput.fromLegacy(bill), type);
    }

    private static Decision classifyImportedInternal(Context ctx, DecisionInput bill, int type) {
        if (bill == null) return null;
        Decision d = new Decision();
        d.amount = bill.amount;
        d.type = (type >= 0 && type <= 2) ? type : -1;
        d.merchant = bill.merchant != null ? bill.merchant : "";
        d.time = bill.time > 0 ? bill.time : 0L;
        String subject = buildSubject(bill);
        CategoryChoice choice = resolveCategory(ctx, bill, d.type, subject);
        if (choice != null) {
            if (choice.type >= 0 && choice.type <= 2) d.type = choice.type;
            d.category = choice.category == null ? "" : choice.category;
            d.subCategory = choice.subCategory == null ? "" : choice.subCategory;
            d.confidence = choice.confidence;
            d.decisionSource = choice.source;
            d.matchedRuleKeyword = choice.keyword;
            d.matchedGroupId = choice.groupId;
        }
        if (!meetsHardConditions(d)) {
            d.confidence = 0d;
        }
        appendCandidate(d, d.category, d.subCategory);
        return d;
    }

    /** 资金流转分类（type=0 的退款/押金/往来）映射到用户启用的预设支出分类树。 */
    private static void applyFlowCategory(Context ctx, Decision d, String category, String subCategory) {
        try {
            java.util.Map<String, java.util.List<String>> tree = activeTree(ctx, 0);
            String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.mapFlow(category, subCategory, tree);
            if (mapped != null) {
                d.category = mapped[0];
                d.subCategory = mapped[1];
                return;
            }
        } catch (Throwable t) {
            debugLog("applyFlowCategory map failed", t);
        }
        d.category = category;
        d.subCategory = subCategory;
    }

    private static final java.util.regex.Pattern EXPLICIT_PLUS_AMOUNT_PATTERN =
            java.util.regex.Pattern.compile("\\+\\s*(?:[¥￥]\\s*)?\\d+\\.\\d{1,2}");

    /** 原始文本是否包含显式正号金额（如 +0.02 / + ¥12.30），避免误把手机号 +86 等当金额正号。 */
    private static boolean hasExplicitPlusAmount(String rawText) {
        return rawText != null && EXPLICIT_PLUS_AMOUNT_PATTERN.matcher(rawText).find();
    }

    /** 与分类解析一致的主体文本：剥离收单壳子的商户 + 过滤掉非主体行后的页面信号文本。 */
    private static String buildSubject(DecisionInput bill) {
        String rawText = bill.rawText != null ? bill.rawText : "";
        String merchant = bill.merchant != null ? bill.merchant : "";
        String canonicalMerchant = com.example.budgetapp.recognition.LocalAutoTrackRulePack.canonicalMerchant(merchant);
        String merchantText = canonicalMerchant.isEmpty() ? merchant : canonicalMerchant;
        String signal = com.example.budgetapp.recognition.RecognitionRulePack.buildCategorySignalText(rawText);
        return (merchantText + " " + signal).trim();
    }

    private static boolean isPendingCategory(String category) {
        return com.example.budgetapp.recognition.LocalAutoTrackRulePack.PENDING_CATEGORY.equals(category);
    }

    /** 兜底待确认目标强制封顶在低置信度区间（< 0.60），任何层级都不得自动入账。 */
    private static double cappedConfidence(double base, String standardCategory) {
        return isPendingCategory(standardCategory) ? Math.min(base, 0.55d) : base;
    }

    private static void debugLog(String message, Throwable t) {
        try {
            Log.d("DecisionEngine", message, t);
        } catch (Throwable ignored) {
            // 本地单测（无 Android 运行时）下忽略日志失败，不能影响记账主流程
        }
    }

    /** 分类解析结果（一级 + 可选二级 + 置信度 + 来源 + 命中规则元信息）。 */
    private static final class CategoryChoice {
        final int type;
        final String category;
        final String subCategory;
        final boolean suggestSilent;
        /** 置信度 [0,1]，按命中层级赋值。 */
        final double confidence;
        /** 分类来源文案，用于确认窗/日志回溯。 */
        final String source;
        /** 命中的规则关键词（回溯用）。 */
        final String keyword;
        /** 命中的规则组 ID（回溯用）。 */
        final String groupId;

        CategoryChoice(String category, String subCategory) {
            this(-1, category, subCategory, false, 0.80d, "内置分类规则", "", "");
        }

        CategoryChoice(int type, String category, String subCategory, boolean suggestSilent) {
            this(type, category, subCategory, suggestSilent, 0.80d, "内置分类规则", "", "");
        }

        CategoryChoice(int type, String category, String subCategory, boolean suggestSilent,
                       double confidence, String source) {
            this(type, category, subCategory, suggestSilent, confidence, source, "", "");
        }

        CategoryChoice(int type, String category, String subCategory, boolean suggestSilent,
                       double confidence, String source, String keyword, String groupId) {
            this.type = type;
            this.category = category == null ? "" : category;
            this.subCategory = subCategory == null ? "" : subCategory;
            this.suggestSilent = suggestSilent;
            this.confidence = confidence;
            this.source = source == null ? "" : source;
            this.keyword = keyword == null ? "" : keyword;
            this.groupId = groupId == null ? "" : groupId;
        }
    }

    /**
     * 分类解析。优先级：
     * <ol>
     *   <li>用户 AutoTag 规则（关键词 + 金额区间 → 分类）</li>
     *   <li>用户分类关键词规则（AiCategoryRuleManager，校验启用树）</li>
     *   <li>平台显式分类字段（如微信「账单分类 投资理财」）</li>
     *   <li>本地规则总库层 4（超级平台精准拆解）</li>
     *   <li>本地规则总库层 5（高频撞车消歧铁律）</li>
     *   <li>内置识别数据（DefaultCategoryRules：品牌 + 预设同义词，按关键词长度优先）</li>
     *   <li>本地规则总库层 6/层 8.1（31 大生活场景 + 综合平台兜底）</li>
     *   <li>渠道默认分类（仅当该分类在用户启用树中）</li>
     *   <li>「其他 / 其他收入」</li>
     * </ol>
     * 用户规则优先；内置规则只写入用户当前启用的分类树。层 5 的个税退税等收入例外可把方向纠正为收入。
     */
    private static CategoryChoice resolveCategory(Context ctx, DecisionInput bill, int type, String subject) {
        String rawText = bill.rawText != null ? bill.rawText : "";
        String merchant = bill.merchant != null ? bill.merchant : "";
        String canonicalMerchant = com.example.budgetapp.recognition.LocalAutoTrackRulePack
                .canonicalMerchant(merchant);
        String memoryLookup = !canonicalMerchant.isEmpty() ? canonicalMerchant : merchant.trim();

        // 统一分类树：有 Context 用用户当前启用树；纯逻辑/单测使用预设树，两条路径执行完全相同的层级顺序。
        java.util.Map<String, java.util.List<String>> tree;
        if (ctx != null) {
            try {
                tree = activeTree(ctx, type);
            } catch (Throwable t) {
                debugLog("buildActiveTree failed", t);
                tree = new java.util.LinkedHashMap<>();
            }
        } else {
            tree = type == 1
                    ? CategoryPresetDefinitions.getPresetIncomeTree()
                    : CategoryPresetDefinitions.getPresetExpenseTree();
        }
        java.util.Map<String, java.util.List<String>> incomeTree = type == 1 ? tree : null;

        // 1. 用户 AutoTag 规则：关键词 + 金额区间 → 分类（使用剥离壳子的主体文本）
        if (ctx != null && new com.example.budgetapp.util.AssistantConfig(ctx).isAutoTagEnabled()) {
            try {
                String tagCategory = AutoTagStore.matchCategory(ctx, subject, bill.amount);
                if (tagCategory != null && !tagCategory.trim().isEmpty()
                        && tree.containsKey(tagCategory.trim())) {
                    return new CategoryChoice(-1, tagCategory.trim(), "", false, 0.95d,
                            "用户规则(AutoTag)", "AutoTag", "USER-AUTOTAG");
                }
            } catch (Throwable t) {
                debugLog("AutoTag match failed", t);
            }
        }

        // 2. 用户分类关键词规则（与在线 AI / 离线截图共用同一份配置）
        if (ctx != null) {
            try {
                com.example.budgetapp.util.CategoryRule rule =
                        com.example.budgetapp.util.AiCategoryRuleManager.findMatchingRule(ctx, type, subject);
                if (rule != null) {
                    return new CategoryChoice(-1, rule.getCategory(), rule.getSubCategory(), false,
                            0.93d, "用户分类规则", rule.getKeyword(), "USER-KEYWORD");
                }
            } catch (Throwable t) {
                debugLog("AiCategoryRule match failed", t);
            }
        }

        // 2.5 用户确认过的商户/摘要历史记忆：优先于平台与内置规则，仍须落在启用分类树内。
        if (ctx != null && (type == 0 || type == 1) && !merchant.trim().isEmpty()
                && new com.example.budgetapp.util.AssistantConfig(ctx).isAutoMemoryCategoryEnabled()) {
            try {
                MerchantCategoryMemory.Entry memory =
                        MerchantCategoryMemory.lookup(ctx, type, memoryLookup);
                if (memory == null && !memoryLookup.equalsIgnoreCase(merchant.trim())) {
                    memory = MerchantCategoryMemory.lookup(ctx, type, merchant.trim());
                }
                if (memory != null && memory.category != null) {
                    if (tree.containsKey(memory.category)) {
                        String sub = memory.subCategory == null ? "" : memory.subCategory.trim();
                        java.util.List<String> subs = tree.get(memory.category);
                        if (!sub.isEmpty() && (subs == null || !subs.contains(sub))) {
                            // 记忆的二级分类已失效（删除/停用/改名）：回退到该父分类最近一次确认过的二级分类。
                            String recentSub = MerchantCategoryMemory.recentSubCategory(
                                    ctx, type, memory.category);
                            sub = (!recentSub.isEmpty() && subs != null && subs.contains(recentSub))
                                    ? recentSub : "";
                        }
                        if (!com.example.budgetapp.util.CategoryManager.isSubCategoryEnabled(ctx)) sub = "";
                        return new CategoryChoice(-1, memory.category, sub, false, 0.93d,
                                "用户历史记忆", memoryLookup, "MERCHANT-MEMORY");
                    } else {
                        // 分类已被用户删除，清理失效记忆避免占用配额
                        MerchantCategoryMemory.remove(ctx, type, memoryLookup);
                    }
                }
            } catch (Throwable t) {
                debugLog("MerchantCategoryMemory lookup failed", t);
            }
        }

        // 3. 平台已经给出的显式分类字段
        if (ctx != null) {
            try {
                DefaultCategoryRules.Match explicit =
                        com.example.budgetapp.recognition.ExplicitCategoryRules.match(rawText, type, tree);
                if (explicit != null) {
                    DefaultCategoryRules.Match refined =
                            com.example.budgetapp.recognition.ExplicitCategoryRules.refineWithText(
                                    subject, type, tree, explicit);
                    return new CategoryChoice(-1, refined.category, refined.subCategory, false,
                            0.92d, "平台显式分类", refined.keyword, "EXPLICIT");
                }
            } catch (Throwable t) {
                debugLog("ExplicitCategoryRules match failed", t);
            }
        }

        // 4. 本地规则总库层 4：超级平台精准拆解（必须早于普通商户规则）
        try {
            com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match priority4 =
                    com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchPriority4(subject, type, tree);
            if (priority4 != null) {
                String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                        priority4.type, priority4.category, priority4.subCategory,
                        priority4.type == 1 ? incomeTree : tree);
                if (mapped != null) {
                    boolean pending = isPendingCategory(priority4.category);
                    boolean silent = !pending && com.example.budgetapp.recognition.LocalAutoTrackRulePack
                            .isSilentEligible(priority4.layer, priority4.category, priority4.subCategory, bill.amount);
                    return new CategoryChoice(priority4.type, mapped[0], mapped[1], silent,
                            cappedConfidence(0.88d, priority4.category), "本地规则·超级平台",
                            priority4.keyword, priority4.groupId);
                }
            }
        } catch (Throwable t) {
            debugLog("layer4 match failed", t);
        }

        // 5. 本地规则总库层 5：高频撞车与跨类目消歧铁律（含个税退税→收入）
        try {
            com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match layer5 =
                    com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchLayer5(
                            subject, type, tree, incomeTree);
            if (layer5 != null) {
                if (layer5.type == 1 && incomeTree == null) {
                    incomeTree = buildIncomeTree(ctx);
                }
                String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                        layer5.type, layer5.category, layer5.subCategory,
                        layer5.type == 1 ? incomeTree : tree);
                if (mapped != null) {
                    boolean pending = isPendingCategory(layer5.category);
                    boolean silent = !pending && com.example.budgetapp.recognition.LocalAutoTrackRulePack
                            .isSilentEligible(layer5.layer, layer5.category, layer5.subCategory, bill.amount);
                    return new CategoryChoice(layer5.type, mapped[0], mapped[1], silent,
                            cappedConfidence(0.86d, layer5.category), "本地规则·消歧",
                            layer5.keyword, layer5.groupId);
                }
            }
        } catch (Throwable t) {
            debugLog("layer5 match failed", t);
        }

        // 6. 本地规则总库层 6（31 大生活场景）/ 层 7（收入）：唯一权威分类树，优先于旧版内置规则
        try {
            com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match main =
                    com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchMainCategory(
                            subject, type, tree, incomeTree);
            if (main != null) {
                if (main.type == 1 && incomeTree == null) {
                    incomeTree = buildIncomeTree(ctx);
                }
                String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                        main.type, main.category, main.subCategory,
                        main.type == 1 ? incomeTree : tree);
                if (mapped != null) {
                    boolean pending = isPendingCategory(main.category);
                    boolean silent = !pending && com.example.budgetapp.recognition.LocalAutoTrackRulePack
                            .isSilentEligible(main.layer, main.category, main.subCategory, bill.amount);
                    return new CategoryChoice(main.type, mapped[0], mapped[1], silent,
                            cappedConfidence(0.68d, main.category), "生活场景规则",
                            main.keyword, main.groupId);
                }
            }
        } catch (Throwable t) {
            debugLog("layer6/7 match failed", t);
        }

        // 7. 内置识别数据（旧版品牌/同义词）：仅作为本地规则总库未命中时的补充，不再截胡层 6
        try {
            DefaultCategoryRules.Match builtIn = DefaultCategoryRules.match(subject, type, tree);
            if (builtIn == null && !merchant.isEmpty()) {
                builtIn = DefaultCategoryRules.match(merchant, type, tree);
            }
            if (builtIn == null && !canonicalMerchant.isEmpty()
                    && !canonicalMerchant.equalsIgnoreCase(merchant.trim())) {
                builtIn = DefaultCategoryRules.match(canonicalMerchant, type, tree);
            }
            if (builtIn != null) {
                return new CategoryChoice(-1, builtIn.category, builtIn.subCategory, false,
                        0.80d, "内置分类规则", builtIn.keyword, "BUILTIN");
            }
        } catch (Throwable t) {
            debugLog("DefaultCategoryRules match failed", t);
        }

        // 8. 本地规则总库层 8.1：综合平台兜底（仅当 1-7 均未命中）
        try {
            com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match platform =
                    com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchPlatformFallback(
                            subject, type, tree, incomeTree);
            if (platform != null) {
                String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                        platform.type, platform.category, platform.subCategory, tree);
                if (mapped != null) {
                    boolean pending = isPendingCategory(platform.category);
                    boolean silent = !pending && com.example.budgetapp.recognition.LocalAutoTrackRulePack
                            .isSilentEligible(platform.layer, platform.category, platform.subCategory, bill.amount);
                    return new CategoryChoice(platform.type, mapped[0], mapped[1], silent,
                            cappedConfidence(0.68d, platform.category), "综合平台兜底",
                            platform.keyword, platform.groupId);
                }
            }
        } catch (Throwable t) {
            debugLog("layer8 fallback match failed", t);
        }

        // 9. 渠道默认分类（仅当用户仍启用该分类）
        if (bill.channel != null && bill.channel.defaultCategory != null
                && tree.containsKey(bill.channel.defaultCategory)) {
            return new CategoryChoice(-1, bill.channel.defaultCategory, "", false,
                    0.62d, "渠道默认分类", "", "CHANNEL-DEFAULT");
        }

        // 10. 泛化兜底：必须落在当前启用的分类树里（预设树为「杂项 > 其他支出」，没有一级「其他」）
        CategoryChoice fallback = fallbackChoice(ctx, type);
        if (fallback != null) return fallback;
        return new CategoryChoice(-1, type == 1 ? "其他收入" : "其他", "", false, 0.20d,
                "兜底分类", "", "FALLBACK");
    }

    private static java.util.Map<String, java.util.List<String>> buildIncomeTree(Context ctx) {
        if (ctx != null) {
            try {
                return activeTree(ctx, 1);
            } catch (Throwable t) {
                debugLog("build income tree failed", t);
            }
        }
        return CategoryPresetDefinitions.getPresetIncomeTree();
    }

    /** 兜底分类：优先项目内置兜底桶，否则取启用树（无 Context 时取预设树）中的第一个分类，绝不再返回树外分类。 */
    private static CategoryChoice fallbackChoice(Context ctx, int type) {
        try {
            java.util.Map<String, java.util.List<String>> tree = activeTree(ctx, type);
            String[] chosen = chooseFallbackCategory(type, tree);
            if (chosen != null) {
                return new CategoryChoice(-1, chosen[0], chosen[1], false, 0.35d, "兜底分类", "", "FALLBACK");
            }
        } catch (Throwable t) {
            debugLog("fallbackChoice failed", t);
        }
        return null;
    }

    /**
     * 纯逻辑兜底分类选择：支出优先「杂项/其他支出」，收入优先「其他收入/其他/补贴」，
     * 都不存在时取用户启用树的第一个分类。tree 为空时返回 null。
     */
    public static String[] chooseFallbackCategory(int type, java.util.Map<String, java.util.List<String>> tree) {
        if (tree == null || tree.isEmpty()) return null;
        if (type == 1) {
            for (String name : new String[]{"其他收入", "其他"}) {
                if (tree.containsKey(name)) return new String[]{name, ""};
            }
            if (tree.containsKey("补贴")) return new String[]{"补贴", ""};
        } else {
            if (tree.containsKey("杂项")) {
                java.util.List<String> subs = tree.get("杂项");
                if (subs != null && subs.contains("其他支出")) return new String[]{"杂项", "其他支出"};
                return new String[]{"杂项", ""};
            }
            if (tree.containsKey("其他")) return new String[]{"其他", ""};
        }
        String first = null;
        for (String key : tree.keySet()) {
            if (key != null && !key.trim().isEmpty()) {
                first = key;
                break;
            }
        }
        return first != null ? new String[]{first, ""} : null;
    }

    /**
     * 账户解析：先按渠道账户词匹配已有资产名，再退回默认账户。
     *
     * <p>出处：附件3 base3_report.md B3-26「支出类且账户为 零钱 → 微信；收入类且账户为 余额 → 支付宝」，
     * 以及附件4 AutoParameter 的 defaultAsset 语义。</p>
     */
    private static int resolveAsset(Context ctx, DecisionInput bill) {
        if (ctx == null || bill == null) return -1;

        // 1. 用户精确规则优先（明确 account 字段优先，保留页面 rawText 以兼容用户配置的页面关键词规则）；
        //    模糊匹配只对明确提取的支付方式字段 bill.account 走 AssetAccountRules 规范匹配，不再拿整页 rawText 乱扫。
        //    总开关关闭时保持原有行为（不猜模糊账户，落到默认资产），不借性能优化改变默认开关策略。
        String pkg = !bill.sourcePackage.isEmpty()
                ? bill.sourcePackage
                : (bill.channel != null ? packageOf(bill.channel) : null);
        boolean autoAssetEnabled = false;
        try {
            autoAssetEnabled = AutoAssetManager.isEnabled(ctx);
        } catch (Throwable ignored) {
        }
        String accountField = bill.account == null ? "" : bill.account.trim();
        // 截图 OCR 等入口拿不到来源包名（pkg == null）：用户规则仍按包名跳过，
        // 但明确支付方式（如「付款方式：账户余额」）的规范匹配不依赖包名，传空串继续走 AssetAccountRules。
        String rulePkg = pkg == null ? "" : pkg;
        if (autoAssetEnabled) {
            if (!rulePkg.isEmpty()) {
                try {
                    if (!accountField.isEmpty()) {
                        int byAccountRule = AutoAssetManager.matchUserRulesOnly(ctx, rulePkg, accountField);
                        if (byAccountRule > 0) return byAccountRule;
                    }
                    int byPageRule = AutoAssetManager.matchUserRulesOnly(ctx, rulePkg, bill.rawText);
                    if (byPageRule > 0) return byPageRule;
                } catch (Exception e) {
                    debugLog("match user asset rules failed", e);
                }
            }
            // 1.2 支付方式原文强记忆：用户上次在确认窗为同一支付方式改选过的账户优先于规则匹配。
            try {
                if (!accountField.isEmpty()) {
                    PayMethodAccountMemory.Entry payMemory =
                            PayMethodAccountMemory.lookup(ctx, accountField, rulePkg);
                    if (payMemory != null && payMemory.assetId > 0) return payMemory.assetId;
                }
            } catch (Throwable e) {
                debugLog("match account by PayMethodAccountMemory failed", e);
            }
            try {
                if (!accountField.isEmpty()) {
                    int byAccount = AutoAssetManager.matchByAssetRulesSnapshot(ctx, rulePkg, accountField);
                    if (byAccount > 0) return byAccount;
                }
            } catch (Exception e) {
                debugLog("match account by AssetAccountRules failed", e);
            }
        }

        // 1.5 本地规则总库层 3：信用卡/储蓄卡特征词、银行/第三方钱包/专项卡券账户画像
        try {
            String profileText = ((bill.rawText != null ? bill.rawText : "") + " "
                    + (bill.merchant != null ? bill.merchant : "")).trim();
            com.example.budgetapp.recognition.LocalAutoTrackRulePack.AccountProfile profile =
                    com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchAccountProfile(profileText);
            if (profile.hasMatch()) {
                for (String hint : profile.lookupHints()) {
                    if (hint == null || hint.length() < 2) continue;
                    int id = AutoAssetManager.matchAsset(ctx, rulePkg, hint);
                    if (id > 0) return id;
                }
            }
        } catch (Exception e) {
            debugLog("layer3 account profile match failed", e);
        }

        // 2. 默认账户
        try {
            com.example.budgetapp.util.AssistantConfig cfg =
                    new com.example.budgetapp.util.AssistantConfig(ctx);
            int def = cfg.getDefaultAssetId();
            if (def > 0) return def;
        } catch (Exception e) {
            debugLog("read default asset failed", e);
        }
        return -1;
    }

    /** 反查渠道对应的包名（O(1)），供 KeywordManager / AutoAssetManager 使用。 */
    private static String packageOf(ChannelRule rule) {
        return rule == null ? null : ChannelRegistry.packageForRuleId(rule.id);
    }

    /**
     * 层 2 流转的双向账户路由：按「卡号尾号/支付方式」与「钱包/信用账户名」分别匹配已有资产。
     * 转入钱包：from = 付款方式账户，to = 钱包；转出/提现则反向。
     */
    private static void resolveFlowAccounts(Context ctx, DecisionInput bill, String subject, Decision d) {
        if (ctx == null || bill == null || d == null) return;
        String pkg = !bill.sourcePackage.isEmpty()
                ? bill.sourcePackage
                : (bill.channel != null ? packageOf(bill.channel) : null);
        if (pkg == null) return;
        String gid = d.flowGroupId == null ? "" : d.flowGroupId;
        String accountText = bill.account == null ? "" : bill.account.trim();
        String normalizedSubject = com.example.budgetapp.recognition.LocalAutoTrackRulePack.normalize(subject);

        int payAssetId = -1;
        if (!accountText.isEmpty()) {
            try {
                payAssetId = AutoAssetManager.matchAsset(ctx, pkg, accountText);
            } catch (Throwable t) {
                debugLog("match pay account failed", t);
            }
        }
        if (payAssetId <= 0 && d.assetId > 0) payAssetId = d.assetId;

        if (gid.startsWith("L2-1")) {
            String wallet = com.example.budgetapp.recognition.LocalAutoTrackRulePack.findWalletHint(normalizedSubject);
            int walletAssetId = -1;
            if (!wallet.isEmpty()) {
                try {
                    walletAssetId = AutoAssetManager.matchAsset(ctx, pkg, wallet);
                } catch (Throwable t) {
                    debugLog("match wallet account failed", t);
                }
            }
            // 方向按「钱包是否为转出方」判断：「余额宝转出到银行卡」=转出；「银行卡转出到余额宝」=转入钱包。
            boolean outbound = com.example.budgetapp.recognition.LocalAutoTrackRulePack
                    .isWalletTransferOutbound(normalizedSubject);
            int[] route = routeWalletAccounts(outbound, payAssetId, walletAssetId);
            if (route[0] > 0) d.assetId = route[0];
            if (route[1] > 0) d.transferToAssetId = route[1];
            return;
        }
        if (gid.startsWith("L2-2")) {
            // 投资理财申赎：申购=银行卡→投资账户；赎回/支取/出金=投资账户→银行卡。
            String[] hints;
            if (gid.startsWith("L2-2-1")) {
                hints = new String[]{"定期存款", "大额存单", "定期"};
            } else if (gid.startsWith("L2-2-2")) {
                hints = new String[]{"黄金积存", "积存金", "黄金"};
            } else {
                hints = new String[]{"基金", "理财", "证券"};
            }
            int investAssetId = -1;
            for (String hint : hints) {
                try {
                    int id = AutoAssetManager.matchAsset(ctx, pkg, hint);
                    if (id > 0) {
                        investAssetId = id;
                        break;
                    }
                } catch (Throwable t) {
                    debugLog("match invest account failed", t);
                }
            }
            boolean redeem = normalizedSubject.contains("赎回") || normalizedSubject.contains("转出")
                    || normalizedSubject.contains("卖出") || normalizedSubject.contains("到期")
                    || normalizedSubject.contains("出金") || normalizedSubject.contains("支取")
                    || normalizedSubject.contains("取出");
            int[] route = routeWalletAccounts(redeem, payAssetId, investAssetId);
            if (route[0] > 0) d.assetId = route[0];
            if (route[1] > 0) d.transferToAssetId = route[1];
            return;
        }
        if (gid.startsWith("L2-3")) {
            String credit = com.example.budgetapp.recognition.LocalAutoTrackRulePack.findCreditAccountHint(normalizedSubject);
            if (payAssetId > 0) d.assetId = payAssetId;
            if (!credit.isEmpty()) {
                try {
                    int creditAssetId = AutoAssetManager.matchAsset(ctx, pkg, credit);
                    if (creditAssetId > 0 && creditAssetId != d.assetId) {
                        d.transferToAssetId = creditAssetId;
                    }
                } catch (Throwable t) {
                    debugLog("match credit account failed", t);
                }
            }
        }
    }

    /**
     * 钱包/投资双向路由纯逻辑：outbound=true 表示从钱包（或投资账户）转出，source=钱包、target=银行卡；
     * 否则为转入钱包，source=银行卡、target=钱包。
     *
     * @return {assetId（转出账户）, transferToAssetId（转入账户）}，未知为 -1
     */
    static int[] routeWalletAccounts(boolean outbound, int payAssetId, int walletAssetId) {
        int assetId = -1;
        int transferToAssetId = -1;
        if (outbound) {
            if (walletAssetId > 0) assetId = walletAssetId;
            if (payAssetId > 0 && payAssetId != assetId) transferToAssetId = payAssetId;
        } else {
            if (payAssetId > 0) assetId = payAssetId;
            if (walletAssetId > 0 && walletAssetId != assetId) transferToAssetId = walletAssetId;
        }
        return new int[]{assetId, transferToAssetId};
    }

    /**
     * 翻看历史账单熔断：交易时间明确且早于当前 10 分钟以上时，不自动弹窗。
     * 仅用于带交易时间的详情页识别；用户手动补录不受影响。
     */
    public static boolean isStaleBill(long billTime, long now) {
        return billTime > 0 && now > 0 && now - billTime > STALE_BILL_WINDOW_MS;
    }

    /**
     * 带时间精度的历史账单熔断：只有精确到分钟及以上的时间才参与“过旧”判断，
     * 避免仅日期（00:00 填充）的当天账单在下午被误杀。
     */
    public static boolean isStaleBill(long billTime, long now, boolean timePrecise) {
        if (!timePrecise) return false;
        return isStaleBill(billTime, now);
    }

    /**
     * 重复账单判定。
     *
     * <p>出处：附件2 base2_report.md B2-13，判定条件为「金额相同 + 时间相近（1 分钟以内）」。</p>
     *
     * @param newAmount 新账单金额
     * @param newTime   新账单时间
     * @param lastAmount 上一条已记账金额
     * @param lastTime   上一条已记账时间
     */
    public static boolean isDuplicate(double newAmount, long newTime, double lastAmount, long lastTime) {
        return isDuplicate(newAmount, newTime, -1, -1, lastAmount, lastTime, -1, -1);
    }

    /**
     * 带方向/账户维度的重复账单判定：同金额但方向不同（一收一支）或账户不同（同价不同卡）
     * 不视为重复，避免 1 分钟窗口误吞真实连刷。
     */
    public static boolean isDuplicate(double newAmount, long newTime, int newType, int newAssetId,
                                      double lastAmount, long lastTime, int lastType, int lastAssetId) {
        if (!Double.isFinite(newAmount) || !Double.isFinite(lastAmount)) return false;
        if (newAmount <= 0 || lastAmount <= 0) return false;
        if (Math.abs(newAmount - lastAmount) > AMOUNT_EPSILON) return false;
        if (newTime <= 0 || lastTime <= 0) return false;
        if (newType >= 0 && lastType >= 0 && newType != lastType) return false;
        if (newAssetId > 0 && lastAssetId > 0 && newAssetId != lastAssetId) return false;
        return Math.abs(newTime - lastTime) <= DUPLICATE_WINDOW_MS;
    }

    /**
     * 生成重复账单提示文案。
     * 出处：附件2 base2_report.md B2-13「该账单已添加」，可【继续识别】强制添加。
     */
    public static String duplicateMessage(double amount) {
        return "该账单已添加（" + String.format(java.util.Locale.CHINA, "%.2f", amount) + " 元，1 分钟内）";
    }
}
