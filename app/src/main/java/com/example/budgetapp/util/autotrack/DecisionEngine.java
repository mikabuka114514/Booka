package com.example.budgetapp.util.autotrack;

import android.content.Context;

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

    /** 是否满足自动入账的硬条件：金额有效、方向确定、未被屏蔽。 */
    public static boolean meetsHardConditions(Decision d) {
        return d != null && !d.blocked && d.amount > 0d && d.type >= 0;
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
    public static Decision decide(Context ctx, ParsedBill bill, long nowTime) {
        Decision d = new Decision();
        if (bill == null) return d;

        d.amount = bill.amount;
        // 方向未知时保持 -1（未知），不得默认按支出；调用方应转确认或跳过。
        d.type = bill.type >= 0 ? bill.type : -1;
        d.merchant = bill.merchant != null ? bill.merchant : "";
        d.time = bill.time > 0 ? bill.time : nowTime;

        String subject = buildSubject(bill);
        String rawForGate = (bill.rawText != null && !bill.rawText.isEmpty()) ? bill.rawText : subject;

        // 0. 本地规则总库层 1：绝对屏蔽词（营销/物流/验证码/预授权/未成交/政务通知）直接丢弃
        String blockWord = com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchBlockWord(rawForGate);
        if (blockWord != null) {
            d.blocked = true;
            d.matchedRuleKeyword = blockWord;
            d.remark = "屏蔽词:" + blockWord;
            d.confidence = 0d;
            d.decisionSource = "层1屏蔽词";
            return d;
        }

        // 0.4 优先级 1：活期收益先截胡（先于内部转账，防止「余额宝收益」被当成转入转出）
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match yield =
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchYield(rawForGate);
        com.example.budgetapp.recognition.LocalAutoTrackRulePack.Result flow = null;
        if (yield != null) {
            d.type = 1;
            d.category = yield.category;
            d.subCategory = yield.subCategory;
            d.matchedRuleKeyword = yield.keyword;
            d.confidence = 0.95d;
            d.decisionSource = "本地规则·活期收益";
        } else {
            // 0.5 本地规则总库层 2：非消费资金流转（内部转账/投资申赎/还款/退款冲正/特殊往来）
            flow = com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchFlow(rawForGate);
            if (flow != null) {
                d.excludeFromStats = flow.excludeFromStats;
                d.excludeFromBudget = flow.excludeFromBudget;
                d.specialTag = flow.specialTag;
                d.matchedRuleKeyword = flow.keyword;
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
                d.confidence = 0.94d;
                d.decisionSource = "本地规则·资金流转";
            } else if (d.type == 2) {
                // 1. 分类：转账不参与消费分类；使用标准资金流转树
                d.category = "内部转账";
                d.subCategory = "";
                d.confidence = 0.90d;
                d.decisionSource = "转账状态";
            } else {
                CategoryChoice choice = resolveCategory(ctx, bill, d.type, subject);
                // P0-1：单参构造的 type = -1 表示“不修改方向”，不得覆盖解析阶段得到的方向。
                // P1-1：已命中明确状态词（如「支付成功」）时，只允许分类层保持原方向；方向翻转仅对无状态词账单生效。
                boolean stateLocked = bill.matchedState != null && !bill.matchedState.isEmpty();
                if (stateLocked && choice.type >= 0 && choice.type != d.type) {
                    CategoryChoice lockedFallback = fallbackChoice(ctx, d.type);
                    if (lockedFallback != null) {
                        d.category = lockedFallback.category;
                        d.subCategory = lockedFallback.subCategory;
                    } else {
                        d.category = "";
                        d.subCategory = "";
                    }
                    d.confidence = Math.min(choice.confidence, 0.55d);
                    d.decisionSource = choice.source + "(方向锁定兜底)";
                } else {
                    if (choice.type >= 0) {
                        d.type = choice.type;
                    }
                    d.category = choice.category;
                    d.subCategory = choice.subCategory;
                    d.confidence = choice.confidence;
                    d.decisionSource = choice.source;
                    if (choice.suggestSilent) {
                        d.suggestSilent = true;
                    }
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
            resolveFlowAccounts(ctx, bill, subject, d);
        }

        // 5. 候选分类（首选在前）+ 硬条件否决
        appendCandidate(d, d.category, d.subCategory);
        if (d.confidence < CONFIDENCE_AUTO_POST && ctx != null) {
            try {
                String[] fb = chooseFallbackCategory(d.type == 1 ? 1 : 0,
                        DefaultCategoryRules.buildActiveTree(ctx, d.type == 1 ? 1 : 0));
                if (fb != null) appendCandidate(d, fb[0], fb[1]);
            } catch (Throwable ignored) {
            }
        }
        // 硬条件否决：金额缺失 / 方向未知时置信度清零，任何层级命中都不得自动入账。
        if (!meetsHardConditions(d)) {
            d.confidence = 0d;
            if (d.decisionSource == null || d.decisionSource.isEmpty()) {
                d.decisionSource = "硬条件不满足";
            }
        }

        return d;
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
            d.specialTag = yield.groupLabel != null ? yield.groupLabel : "";
            String[] mapped = null;
            try {
                java.util.Map<String, java.util.List<String>> incomeTree =
                        ctx != null ? DefaultCategoryRules.buildActiveTree(ctx, 1) : null;
                mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                        1, yield.category, yield.subCategory, incomeTree);
            } catch (Throwable ignored) {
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
    public static Decision classifyImported(Context ctx, ParsedBill bill, int type) {
        if (bill == null) return null;
        Decision d = new Decision();
        d.amount = bill.amount;
        d.type = type;
        d.merchant = bill.merchant != null ? bill.merchant : "";
        d.time = bill.time > 0 ? bill.time : 0L;
        String subject = buildSubject(bill);
        CategoryChoice choice = resolveCategory(ctx, bill, type, subject);
        if (choice != null) {
            if (choice.type >= 0) d.type = choice.type;
            d.category = choice.category == null ? "" : choice.category;
            d.subCategory = choice.subCategory == null ? "" : choice.subCategory;
            d.confidence = choice.confidence;
            d.decisionSource = choice.source;
        }
        appendCandidate(d, d.category, d.subCategory);
        return d;
    }

    /** 资金流转分类（type=0 的退款/押金/往来）映射到用户启用的预设支出分类树。 */
    private static void applyFlowCategory(Context ctx, Decision d, String category, String subCategory) {
        try {
            java.util.Map<String, java.util.List<String>> tree =
                    ctx != null ? DefaultCategoryRules.buildActiveTree(ctx, 0) : null;
            String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.mapFlow(category, subCategory, tree);
            if (mapped != null) {
                d.category = mapped[0];
                d.subCategory = mapped[1];
                return;
            }
        } catch (Throwable ignored) {
            // 映射失败退回规则原文
        }
        d.category = category;
        d.subCategory = subCategory;
    }

    /** 与分类解析一致的主体文本：商户 + 过滤掉非主体行后的页面信号文本。 */
    private static String buildSubject(ParsedBill bill) {
        String rawText = bill.rawText != null ? bill.rawText : "";
        String merchant = bill.merchant != null ? bill.merchant : "";
        String signal = com.example.budgetapp.recognition.RecognitionRulePack.buildCategorySignalText(rawText);
        return (merchant + " " + signal).trim();
    }

    /** 分类解析结果（一级 + 可选二级 + 置信度 + 来源）。 */
    private static final class CategoryChoice {
        final int type;
        final String category;
        final String subCategory;
        final boolean suggestSilent;
        /** 置信度 [0,1]，按命中层级赋值。 */
        final double confidence;
        /** 分类来源文案，用于确认窗/日志回溯。 */
        final String source;

        CategoryChoice(String category, String subCategory) {
            this(-1, category, subCategory, false, 0.80d, "内置分类规则");
        }

        CategoryChoice(int type, String category, String subCategory, boolean suggestSilent) {
            this(type, category, subCategory, suggestSilent, 0.80d, "内置分类规则");
        }

        CategoryChoice(int type, String category, String subCategory, boolean suggestSilent,
                       double confidence, String source) {
            this.type = type;
            this.category = category == null ? "" : category;
            this.subCategory = subCategory == null ? "" : subCategory;
            this.suggestSilent = suggestSilent;
            this.confidence = confidence;
            this.source = source == null ? "" : source;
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
    private static CategoryChoice resolveCategory(Context ctx, ParsedBill bill, int type, String subject) {
        String rawText = bill.rawText != null ? bill.rawText : "";
        String merchant = bill.merchant != null ? bill.merchant : "";

        // 1. 用户 AutoTag 规则：关键词 + 金额区间 → 分类
        if (ctx != null) {
            try {
                String tagCategory = AutoTagStore.matchCategory(ctx, rawText, bill.amount);
                if (tagCategory != null && !tagCategory.trim().isEmpty()
                        && DefaultCategoryRules.buildActiveTree(ctx, type).containsKey(tagCategory.trim())) {
                    return new CategoryChoice(-1, tagCategory.trim(), "", false, 0.95d, "用户规则(AutoTag)");
                }
            } catch (Throwable ignored) {
                // 读取用户配置失败不阻断记账
            }
        }

        // 2. 用户分类关键词规则（与在线 AI / 离线截图共用同一份配置）
        if (ctx != null) {
            try {
                com.example.budgetapp.util.CategoryRule rule =
                        com.example.budgetapp.util.AiCategoryRuleManager.findMatchingRule(ctx, type, subject);
                if (rule != null) {
                    return new CategoryChoice(-1, rule.getCategory(), rule.getSubCategory(), false,
                            0.93d, "用户分类规则");
                }
            } catch (Throwable ignored) {
                // ignore
            }
        }

        if (ctx != null) {
            java.util.Map<String, java.util.List<String>> tree =
                    DefaultCategoryRules.buildActiveTree(ctx, type);
            java.util.Map<String, java.util.List<String>> incomeTree = type == 1
                    ? tree : DefaultCategoryRules.buildActiveTree(ctx, 1);

            // 2.5 用户确认过的商户/摘要历史记忆：优先于平台与内置规则，仍须落在启用分类树内。
            if ((type == 0 || type == 1) && (merchant != null && !merchant.trim().isEmpty())) {
                try {
                    MerchantCategoryMemory.Entry memory =
                            MerchantCategoryMemory.lookup(ctx, type, merchant.trim());
                    if (memory != null && memory.category != null
                            && tree.containsKey(memory.category)) {
                        String sub = memory.subCategory == null ? "" : memory.subCategory.trim();
                        java.util.List<String> subs = tree.get(memory.category);
                        if (!sub.isEmpty() && (subs == null || !subs.contains(sub))) sub = "";
                        if (!com.example.budgetapp.util.CategoryManager.isSubCategoryEnabled(ctx)) sub = "";
                        return new CategoryChoice(-1, memory.category, sub, false, 0.96d, "用户历史记忆");
                    }
                } catch (Throwable ignored) {
                }
            }

            // 3. 平台已经给出的显式分类字段
            try {
                DefaultCategoryRules.Match explicit =
                        com.example.budgetapp.recognition.ExplicitCategoryRules.match(rawText, type, tree);
                if (explicit != null) {
                    DefaultCategoryRules.Match refined =
                            com.example.budgetapp.recognition.ExplicitCategoryRules.refineWithText(
                                    subject, type, tree, explicit);
                    return new CategoryChoice(-1, refined.category, refined.subCategory, false,
                            0.92d, "平台显式分类");
                }
            } catch (Throwable ignored) {
                // ignore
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
                        boolean silent = com.example.budgetapp.recognition.LocalAutoTrackRulePack
                                .isSilentEligible(priority4.layer, mapped[0], mapped[1], bill.amount);
                        return new CategoryChoice(priority4.type, mapped[0], mapped[1], silent,
                                0.88d, "本地规则·超级平台");
                    }
                }
            } catch (Throwable ignored) {
                // ignore
            }

            // 5. 本地规则总库层 5：高频撞车与跨类目消歧铁律（含个税退税→收入）
            try {
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match layer5 =
                        com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchLayer5(
                                subject, type, tree, incomeTree);
                if (layer5 != null) {
                    String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                            layer5.type, layer5.category, layer5.subCategory,
                            layer5.type == 1 ? incomeTree : tree);
                    if (mapped != null) {
                        boolean silent = com.example.budgetapp.recognition.LocalAutoTrackRulePack
                                .isSilentEligible(layer5.layer, mapped[0], mapped[1], bill.amount);
                        return new CategoryChoice(layer5.type, mapped[0], mapped[1], silent,
                                0.86d, "本地规则·消歧");
                    }
                }
            } catch (Throwable ignored) {
                // ignore
            }

            // 6. 内置识别数据（旧版品牌/同义词）：先看「商户 + 过滤后的页面主体文本」
            try {
                DefaultCategoryRules.Match builtIn = DefaultCategoryRules.match(ctx, subject, type);
                if (builtIn == null && !merchant.isEmpty()) {
                    builtIn = DefaultCategoryRules.match(ctx, merchant, type);
                }
                if (builtIn != null) {
                    return new CategoryChoice(-1, builtIn.category, builtIn.subCategory, false,
                            0.80d, "内置分类规则");
                }
            } catch (Throwable ignored) {
                // ignore
            }

            // 7. 本地规则总库层 6（31 大生活场景）→ 层 8.1（综合平台兜底）
            try {
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match lower =
                        com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchLayer6OrFallback(
                                subject, type, tree, incomeTree);
                if (lower != null) {
                    String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                            lower.type, lower.category, lower.subCategory,
                            lower.type == 1 ? incomeTree : tree);
                    if (mapped != null) {
                        boolean silent = com.example.budgetapp.recognition.LocalAutoTrackRulePack
                                .isSilentEligible(lower.layer, mapped[0], mapped[1], bill.amount);
                        return new CategoryChoice(lower.type, mapped[0], mapped[1], silent,
                                0.68d, "生活场景规则");
                    }
                }
            } catch (Throwable ignored) {
                // ignore
            }

            // 8. 渠道默认分类（仅当用户仍启用该分类）
            if (bill.channel != null && bill.channel.defaultCategory != null
                    && tree.containsKey(bill.channel.defaultCategory)) {
                return new CategoryChoice(-1, bill.channel.defaultCategory, "", false,
                        0.62d, "渠道默认分类");
            }
        } else {
            // 无 Context 的纯逻辑调用（单测）也执行本地规则总库（不校验分类树）
            try {
                com.example.budgetapp.recognition.LocalAutoTrackRulePack.Match m =
                        com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchPriority4(subject, type, null);
                if (m == null) {
                    m = com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchLower(subject, type, null, null);
                }
                if (m != null) {
                    String[] mapped = com.example.budgetapp.recognition.CategoryTreeMapper.map(
                            m.type, m.category, m.subCategory, null);
                    if (mapped != null) {
                        double c = m.layer == 4 ? 0.88d : 0.68d;
                        String src = m.layer == 4 ? "本地规则·超级平台" : "生活场景规则";
                        return new CategoryChoice(m.type, mapped[0], mapped[1], false, c, src);
                    }
                }
            } catch (Throwable ignored) {
                // ignore
            }
            if (bill.channel != null && bill.channel.defaultCategory != null
                    && !bill.channel.defaultCategory.isEmpty()) {
                return new CategoryChoice(-1, bill.channel.defaultCategory, "", false,
                        0.62d, "渠道默认分类");
            }
        }

        // 6. 泛化兜底：必须落在用户当前启用的分类树里（预设树为「杂项 > 其他支出」，没有一级「其他」）
        CategoryChoice fallback = fallbackChoice(ctx, type);
        if (fallback != null) return fallback;
        return new CategoryChoice(-1, type == 1 ? "其他收入" : "其他", "", false, 0.20d, "兜底分类");
    }

    /** 兜底分类：优先项目内置兜底桶，否则取用户启用树中的第一个分类，绝不再返回树外分类。 */
    private static CategoryChoice fallbackChoice(Context ctx, int type) {
        if (ctx == null) return null;
        try {
            java.util.Map<String, java.util.List<String>> tree = DefaultCategoryRules.buildActiveTree(ctx, type);
            String[] chosen = chooseFallbackCategory(type, tree);
            if (chosen != null) {
                return new CategoryChoice(-1, chosen[0], chosen[1], false, 0.35d, "兜底分类");
            }
        } catch (Throwable ignored) {
            // ignore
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
    private static int resolveAsset(Context ctx, ParsedBill bill) {
        if (ctx == null || bill == null) return -1;

        // 1. 用 AutoAssetManager 已有的「包名+关键词」规则匹配（用户精确规则 + 数据库模糊）
        String pkg = bill.channel != null ? packageOf(bill.channel) : null;
        try {
            if (pkg != null) {
                int id = AutoAssetManager.matchAsset(ctx, pkg, bill.rawText);
                if (id > 0) return id;
            }
        } catch (Exception ignored) {
            // 资产匹配失败不阻断记账，退回默认账户
        }

        // 1.5 本地规则总库层 3：信用卡/储蓄卡特征词、银行/第三方钱包/专项卡券账户画像
        try {
            String profileText = ((bill.rawText != null ? bill.rawText : "") + " "
                    + (bill.merchant != null ? bill.merchant : "")).trim();
            com.example.budgetapp.recognition.LocalAutoTrackRulePack.AccountProfile profile =
                    com.example.budgetapp.recognition.LocalAutoTrackRulePack.matchAccountProfile(profileText);
            if (profile.hasMatch() && pkg != null) {
                for (String hint : profile.lookupHints()) {
                    if (hint == null || hint.length() < 2) continue;
                    int id = AutoAssetManager.matchAsset(ctx, pkg, hint);
                    if (id > 0) return id;
                }
            }
        } catch (Exception ignored) {
            // 层 3 匹配失败不阻断记账
        }

        // 2. 默认账户
        try {
            com.example.budgetapp.util.AssistantConfig cfg =
                    new com.example.budgetapp.util.AssistantConfig(ctx);
            int def = cfg.getDefaultAssetId();
            if (def > 0) return def;
        } catch (Exception ignored) {
            // 忽略
        }
        return -1;
    }

    /** 反查渠道对应的包名，供 KeywordManager / AutoAssetManager 使用。 */
    private static String packageOf(ChannelRule rule) {
        if (rule == null) return null;
        List<String> pkgs = new ArrayList<>(ChannelRegistry.allPackages());
        for (String pkg : pkgs) {
            for (ChannelRule r : ChannelRegistry.forPackage(pkg)) {
                if (r == rule || r.id.equals(rule.id)) return pkg;
            }
        }
        return null;
    }

    /**
     * 层 2 流转的双向账户路由：按「卡号尾号/支付方式」与「钱包/信用账户名」分别匹配已有资产。
     * 转入钱包：from = 付款方式账户，to = 钱包；转出/提现则反向。
     */
    private static void resolveFlowAccounts(Context ctx, ParsedBill bill, String subject, Decision d) {
        if (ctx == null || bill == null || d == null) return;
        String pkg = bill.channel != null ? packageOf(bill.channel) : null;
        if (pkg == null) return;
        String gid = d.flowGroupId == null ? "" : d.flowGroupId;
        String accountText = bill.account == null ? "" : bill.account.trim();
        String normalizedSubject = com.example.budgetapp.recognition.LocalAutoTrackRulePack.normalize(subject);

        int payAssetId = -1;
        if (!accountText.isEmpty()) {
            try {
                payAssetId = AutoAssetManager.matchAsset(ctx, pkg, accountText);
            } catch (Throwable ignored) {
            }
        }
        if (payAssetId <= 0 && d.assetId > 0) payAssetId = d.assetId;

        if (gid.startsWith("L2-1")) {
            String wallet = com.example.budgetapp.recognition.LocalAutoTrackRulePack.findWalletHint(normalizedSubject);
            int walletAssetId = -1;
            if (!wallet.isEmpty()) {
                try {
                    walletAssetId = AutoAssetManager.matchAsset(ctx, pkg, wallet);
                } catch (Throwable ignored) {
                }
            }
            boolean outbound = normalizedSubject.contains("转出") || normalizedSubject.contains("提现")
                    || normalizedSubject.contains("赎回") || normalizedSubject.contains("取出");
            if (outbound) {
                if (walletAssetId > 0) d.assetId = walletAssetId;
                if (payAssetId > 0 && payAssetId != d.assetId) d.transferToAssetId = payAssetId;
            } else {
                if (payAssetId > 0) d.assetId = payAssetId;
                if (walletAssetId > 0 && walletAssetId != d.assetId) d.transferToAssetId = walletAssetId;
            }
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
                } catch (Throwable ignored) {
                }
            }
        }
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
