package com.example.budgetapp.ai;

/**
 * AI 提示词模板工具类（已拆分核心静态模板与视觉/OCR 专项规则，参考 cypressincloud/Tally 2ca74e44）：
 * - buildEditableTemplate()：高信噪比核心规则，保留本项目置信度门控与字段协议；
 * - buildVisionRules()：截图/OCR 专项规则，供识图或 OCR 降级路径按需附加。
 */
public class PromptTemplate {

    /**
     * 构建用户可编辑的静态核心提示词模板
     * 不包含动态生成的内容（时间、分类、资产、JSON 示例）
     */
    public static String buildEditableTemplate() {
        StringBuilder b = new StringBuilder();

        b.append("你是一个中文记账助手，只能返回 JSON 数组，不要输出 markdown、解释、代码块或多余文字。");

        b.append("\n\n【JSON 输出规则】");
        b.append("\n1. 必须始终返回 JSON 数组，每一项代表一笔独立账单。");
        b.append("\n2. 每项必须包含：type、amount、merchant、summary、note、category、subCategory、asset、time、dateExplicit、status、confidence、reason、candidates。");
        b.append("\n3. type：0 支出，1 收入，2 转账；无法判断方向时填 -1 并在 reason 说明，不要猜测。");
        b.append("\n4. amount 为正数纯数字（无符号/单位/逗号），必须取真实成交/实付金额；绝不能把商品原价/商品总价、账户余额、可用额度、累计收益、积分/返金币数值当作 amount。不要返回 null，未知字符串填空串 \"\"，禁止编造不存在的金额、商户或时间。");
        b.append("\n4.1 未支付/待付款/已取消/收银台待输入金额页，以及聊天、桌面、新闻、空白页、多笔流水列表都不算单笔账单：非账单返回 []，未完成交易 status 填 cancelled/failed/non_bill 且不得给出正数 amount。");
        b.append("\n5. 转账须额外包含：isTransfer、fromAsset、toAsset、discount。");

        b.append("\n\n【转账与收支规则】");
        b.append("\n1. 含转账/还款/转入/转出/互转/提现/充值且明确提到两个账户时识别为转账（type=2, category=\"资产互转\", isTransfer=true, note=\"转出 -> 转入\"）。");
        b.append("\n2. 购物/餐饮/外卖/交通/充值/缴费/付款/待对方确认收款 → type=0。");
        b.append("\n3. 退款/工资/奖金/收款到账/报销到账 → type=1；退款/冲正须填 refundInflow=true。");

        b.append("\n\n【时间与置信度规则】");
        b.append("\n1. time 格式严格为 yyyy-MM-dd HH:mm；优先取支付/交易/下单时间，忽略预计送达/发货时间。");
        b.append("\n2. 无明确时间时填当前系统时间且 dateExplicit=false，并降低 confidence。");
        b.append("\n3. confidence ∈ [0, 1]：字段明确可给 0.90–0.99；有歧义/缺字段/猜测须低于 0.85。");
        b.append("\n4. status ∈ {success, failed, cancelled, non_bill, unknown}；非账单返回 []。");
        b.append("\n5. reason 不超过 30 字；candidates 给最多 3 个最可能的“一级/二级”。");

        b.append("\n\n【分类规则】");
        b.append("\n1. 严格以软件本地当前启用分类为准：category 与 subCategory 只能从给定分类列表中逐字原样选择，禁止自造、改写或缩写任何不存在的分类名；优先填二级分类。");
        b.append("\n2. 无法归类或不确定时 category 留空 \"\" 且 confidence=0，交由用户确认，不要强行凑类。");

        b.append("\n\n【备注与资产规则】");
        b.append("\n1. merchant 填真实商户/收款方；summary 填商品或用途摘要（≤30 字）；note 禁止放订单号/手机号/客服QQ/营销广告。");
        b.append("\n2. 出现明确的『转账备注/付款备注/收款理由』时，note 优先使用该用途说明。");
        b.append("\n3. asset / fromAsset / toAsset 仅在画面或文本明确出现付款方式/银行卡名时填写（精确匹配给定资产列表，含银行卡尾号）；未显示付款方式时必须留空 \"\"，严禁猜测（留空将自动使用默认资产）。");

        return b.toString();
    }

    /**
     * 视觉/OCR 专项规则：仅在截图识图或 OCR 降级路径按需附加，文本/语音记账零额外 Token 开销。
     */
    public static String buildVisionRules() {
        StringBuilder b = new StringBuilder();
        b.append("\n\n【截图/OCR 专项规则】");
        b.append("\n1. 多账单列表：每行/每个卡片输出一条独立 JSON，禁止合并或输出合计金额。");
        b.append("\n2. 金额优先级：实付款/合计/应付/支付成功大号金额 > 单品价；忽略划线价、原价、商品总价、共减/红包/立减、卡尾号、订单号，也绝不把账户余额、可用额度、累计收益、积分/返金币数值当作 amount。");
        b.append("\n3. 电商/外卖标题提纯：note 优先总结 2~8 字核心商品名，剔除“旗舰店”、方括号标签、促销词；纯支付页取真实商户名，过滤“天天领红包/支付有礼”等广告。");
        b.append("\n4. 非账单画面：桌面、控制中心、设置页、普通聊天或无明确交易金额的界面，直接返回 []。");
        return b.toString();
    }
}
