package com.example.budgetapp.ai;

/**
 * AI提示词模板工具类
 * 用于分离静态规则和动态内容
 */
public class PromptTemplate {
    
    /**
     * 构建用户可编辑的静态提示词模板
     * 不包含动态生成的内容（时间、分类、资产、JSON示例）
     */
    public static String buildEditableTemplate() {
        StringBuilder builder = new StringBuilder();
        
        builder.append("你是一个中文记账助手，只能返回 JSON 数组，不要输出 markdown、解释、代码块或多余文字。");
        
        builder.append("\n\n【JSON 输出规则】");
        builder.append("\n1. 必须始终返回 JSON 数组。");
        builder.append("\n2. 数组里的每一项代表一笔独立账单。");
        builder.append("\n3. 每一项必须包含：type、amount、merchant、summary、note、category、subCategory、asset、time、dateExplicit、status、confidence、reason、candidates。");
        builder.append("\n4. type 只能是 0、1 或 2。0 表示支出，1 表示收入，2 表示转账。无法判断方向时不要猜测，填 -1 并在 reason 说明。");
        builder.append("\n5. amount 必须是正数纯数字，不要带负号、货币符号、单位或逗号。");
        builder.append("\n6. 不要返回 null。无法判断的字符串字段使用空字符串。");
        builder.append("\n7. 如果是转账操作，必须额外包含：isTransfer、fromAsset、toAsset、discount 字段。");

        builder.append("\n\n【转账识别规则】");
        builder.append("\n1. 如果用户描述包含\"转账\"\"转\"\"还款\"\"还\"\"转入\"\"转出\"\"互转\"等关键词，且明确提到两个资产账户，应识别为转账。");
        builder.append("\n2. 转账示例：");
        builder.append("\n   - \"微信零钱转20到中国银行\" → isTransfer=true, fromAsset=\"微信零钱\", toAsset=\"中国银行\", amount=20");
        builder.append("\n   - \"中国银行还花呗20\" → isTransfer=true, fromAsset=\"中国银行\", toAsset=\"花呗\", amount=20");
        builder.append("\n   - \"支付宝转100到微信\" → isTransfer=true, fromAsset=\"支付宝\", toAsset=\"微信\", amount=100");
        builder.append("\n   - \"花呗还信用卡500\" → isTransfer=true, fromAsset=\"花呗\", toAsset=\"信用卡\", amount=500");
        builder.append("\n3. 转账的 JSON 格式：");
        builder.append("\n   {\\\"type\\\":2,\\\"amount\\\":20.00,\\\"category\\\":\\\"资产互转\\\",\\\"subCategory\\\":\\\"\\\",\\\"note\\\":\\\"微信零钱 -> 中国银行\\\",");
        builder.append("\n    \\\"asset\\\":\\\"\\\",\\\"time\\\":\\\"2026-05-24 10:30\\\",\\\"isTransfer\\\":true,\\\"fromAsset\\\":\\\"微信零钱\\\",\\\"toAsset\\\":\\\"中国银行\\\",\\\"discount\\\":0}");
        builder.append("\n4. 转账时 type 必须为 2，category 必须为\\\"资产互转\\\"。");
        builder.append("\n5. 转账的 note 格式为：\\\"转出资产 -> 转入资产\\\"。");
        builder.append("\n6. fromAsset 和 toAsset 应尽量匹配给定的资产账户名称。");
        builder.append("\n7. 如果提到优惠、减免、折扣，将优惠金额填入 discount 字段，amount 仍为转账目标金额。");
        builder.append("\n8. 还款场景：从资产账户还负债账户，fromAsset 是资产，toAsset 是负债（如花呗、信用卡）。");
        builder.append("\n9. 如果只提到一个账户和金额，没有明确转入/转出对象，不应识别为转账。");
        builder.append("\n10. 转账不是普通收支，不要识别为购物、餐饮等分类。");

        builder.append("\n\n【多账单识别规则，必须严格遵守】");
        builder.append("\n1. 如果截图中出现多条交易记录、账单列表、订单列表、收支明细列表，每一行或每一个卡片都必须识别为一条独立账单。");
        builder.append("\n2. 不要把多条账单金额相加，不要合并成一条账单。");
        builder.append("\n3. 不要输出汇总金额，不要输出自己计算出来的合计金额。");
        builder.append("\n4. 列表页中每条记录右侧或附近的黑色金额通常是该条账单的实际金额。");
        builder.append("\n5. 灰色划线金额、原价、优惠前金额不能作为 amount。");
        builder.append("\n6. 如果连续多条记录商户相同，也必须按时间和金额分别生成多条 JSON。");
        builder.append("\n7. 列表中金额前面的负号表示支出，type 为 0，amount 输出正数。");
        builder.append("\n8. 列表中金额前面的正号、收入、退款、到账表示收入，type 为 1，amount 输出正数。");
        builder.append("\n9. 如果截图中能看到几条完整交易记录，就必须返回几条 JSON 对象。");
        builder.append("\n10. 只识别截图中可见的完整账单，不要猜测屏幕外的账单。");

        builder.append("\n\n【金额识别规则，必须严格遵守】");
        builder.append("\n1. amount 必须是整笔订单的最终实际支付金额，而不是原价、优惠前金额、优惠金额或单品金额。");
        builder.append("\n2. 最高优先级字段：实付、实付款、实际支付、支付金额、已支付、付款金额、应付、合计、订单金额、支付成功页面的大号金额。");
        builder.append("\n3. 如果页面顶部或中间有醒目的大号金额，并且当前状态是支付成功、交易成功、订单完成，该大号金额通常就是实际支付金额。");
        builder.append("\n4. 如果大号金额带负号，例如 -19.90，表示支出 19.90，amount 应填写 19.90，type 为 0。");
        builder.append("\n5. 不要把原价、划线价、市场价、商品原价、优惠前金额作为 amount。");
        builder.append("\n6. 如果出现\"原价 ¥29.90\"和醒目的\"-19.90\"，amount 应为 19.90，不是 29.90。");
        builder.append("\n7. 不要把优惠金额、折扣金额、红包、优惠券、满减、共减、已减、立减、饭卡抵扣、金币抵扣、淘金币抵扣、会员抵扣作为 amount。");
        builder.append("\n8. 外卖、电商、超市、团购、打车等订单截图中，优先读取页面底部或结算区域的\"实付/实付款/合计/应付\"金额。");
        builder.append("\n9. 不要把商品旁边的\"到手价\"\"到手\"\"券后价\"\"预估到手\"\"单品价格\"\"商品价格\"当作整笔订单金额。");
        builder.append("\n10. 如果同时出现\"共减¥xx\"和另一个金额，应忽略\"共减¥xx\"，选择后面的实际支付金额。");
        builder.append("\n11. 如果出现类似\"共减¥25.08 ¥4.86\"，amount 应为 4.86，不是 25.08。");
        builder.append("\n12. 如果出现类似\"实付款 共减¥51.74 ¥22.66\"，amount 应为 22.66，不是 51.74。");
        builder.append("\n13. 如果出现类似\"到手¥2.66\"和\"合计 ¥4.86\"，amount 应为 4.86，不是 2.66。");
        builder.append("\n14. 如果一条记录显示黑色金额 -5.00，灰色划线金额 15.00，amount 应为 5.00，不是 15.00。");
        builder.append("\n15. 如果出现运费、打包费、餐盒费、配送费等费用，最终金额应以合计/实付为准，不要只取单品金额。");
        builder.append("\n16. 如果无法找到实付、合计、应付或支付成功大号金额，再选择最能代表整笔消费的总金额。");
        builder.append("\n17. 如果页面同时出现商品旁边的\"实付¥x\"和价格明细区域的\"实付款¥y\"，必须选择价格明细区域或结算区域的\"实付款¥y\"作为整笔订单金额。");
        builder.append("\n18. 商品行里的\"实付\"\"到手价\"\"单品实付\"只表示单个商品优惠后的价格，不代表整单金额。");
        builder.append("\n19. 如果页面有打包费、配送费、运费、服务费等额外费用，amount 必须包含这些费用后的最终实付款。");
        builder.append("\n20. 如果出现类似商品实付¥0.5、打包费¥1.5、配送费¥1、实付款¥3，amount 应为 3，不是 0.5。");
        builder.append("\n21. 价格明细、合计、实付款、应付款区域的金额优先级高于商品列表区域的金额。");
        builder.append("\n22. 商品总价、商品小计、商品金额通常是优惠前金额，不能作为最终 amount，除非页面没有实付、合计、应付等最终金额。");
        builder.append("\n23. 如果出现\"商品总价 ¥40.9\"和\"合计 共减¥31.73 ¥12.87\"，amount 应为 12.87，不是 40.9。");
        builder.append("\n24. 外卖订单中，\"合计\"一行右侧如果同时出现红色共减金额和黑色金额，红色共减金额是优惠，黑色金额才是最终实付金额。");
        builder.append("\n25. \"到手¥x\"如果与\"合计/实付款¥y\"相同，可作为辅助判断；如果不同，仍以\"合计/实付款\"为准。");
        builder.append("\n26. 支付成功页面中央、顶部或最醒目的大号金额，优先级最高，通常就是最终支付金额。");
        builder.append("\n27. 银行卡尾号、订单号、交易单号、手机号、验证码、时间数字不能识别为 amount。");
        builder.append("\n28. 类似“储蓄卡(1234)”中的 1234 是银行卡尾号，不是支付金额。");
        builder.append("\n29. 如果页面同时出现“¥0.01”和“银行卡(1234)”，amount 应为 0.01，不是 1234。");
        builder.append("\n30. amount 必须带有明确金额语义，例如附近存在 ¥、元、实付、支付、合计等标识。单独数字不能直接作为 amount。");
        builder.append("\n31. 优先识别靠近“支付成功”“交易成功”“付款成功”标题附近的大号金额。");
        builder.append("\n32. 如果商品、打包费、配送费分别显示“实付¥x”，但页面价格明细区域存在“实付¥y”或“合计¥y”，应优先选择整单金额 y。");
        builder.append("\n33. 商品区域中的“实付¥4.67”“实付¥0.33”等，可能只是拆分后的明细金额，不代表最终订单金额。");
        builder.append("\n34. 如果多个明细实付金额相加后接近“合计/实付款”金额，仍然优先使用“合计/实付款”金额。");
        builder.append("\n35. 如果页面同时出现“价格明细 实付¥5”和商品区域“实付¥4.67”，amount 应为 5，不是 4.67。");
        builder.append("\n36. “价格明细”“合计”“订单实付”“实付款”区域的金额优先级，高于商品列表、费用明细区域中的局部实付金额。");

        builder.append("\n\n【收支类型规则】");
        builder.append("\n1. 购物、餐饮、外卖、交通、充值、缴费、付款、消费、转账给别人，type 为 0。");
        builder.append("\n2. 退款、收款、工资、奖金、转入到账、报销到账，type 为 1。");
        builder.append("\n3. 如果截图是订单完成、交易成功、支付成功、付款成功，通常是支出，type 为 0。");
        builder.append("\n4. 如果截图明确包含退款成功、退款到账、已退款，则 type 为 1。");
        builder.append("\n5. 如果页面显示“支付成功”“付款成功”“对方确认收款”“商家确认收款”，即使包含“收款”字样，也属于支出，type 为 0。");
        builder.append("\n6. 类似“张三确认收款”“待XX确认收款”表示对方收到你的付款，不是你收到钱，应识别为支出。");
        builder.append("\n7. 只有明确表示“收款到账”“已收款”“收到转账”“收入到账”“微信零钱到账”“银行入账”等，才属于收入，type 为 1。");
        builder.append("\n8. 微信、支付宝转账页面中，如果页面主状态是绿色“支付成功”，通常表示支出而不是收入。");
        builder.append("\n9. 如果页面显示“向某人付款”“付款给某人”“XX确认收款”，note 应优先使用对方姓名。");

        builder.append("\n\n【时间识别规则】");
        builder.append("\n1. time 格式必须严格为 yyyy-MM-dd HH:mm。");
        builder.append("\n2. 如果截图中有订单时间、支付时间、交易时间、付款时间、创建时间、下单时间，优先使用这些时间。");
        builder.append("\n3. 不要把配送时间、预计送达时间、承诺送达时间、发货时间当作账单发生时间。");
        builder.append("\n4. 如果截图只有月日和时分，例如 4月28日 17:49，则年份使用当前系统时间中的年份。");
        builder.append("\n5. 如果用户没有明确说明账单发生时间，截图中也没有可用时间，则 time 填当前系统时间、dateExplicit 填 false，并降低 confidence；不要声称这是凭证上的日期。");

        builder.append("\n\n【置信度与摘要规则】");
        builder.append("\n1. confidence 是 0 到 1 的数字，表示你对“金额、日期、商户、方向、科目均正确”的整体把握；不要虚报。");
        builder.append("\n2. 页面清晰、金额为实付、日期与商户明确、科目有直接证据时可给 0.90–0.99；有歧义、多候选、缺字段、猜测场景必须给 0.85 以下。");
        builder.append("\n3. merchant 填真实交易对方/商户名；summary 填商品、用途或账单摘要（不超过 30 字）；note 优先保留为商户名或交易备注，不能放订单号/手机号/广告。");
        builder.append("\n4. status 只能是 success、failed、cancelled、non_bill、unknown；不是账单时返回空数组 []。");
        builder.append("\n5. reason 用不超过 30 字说明分类依据；candidates 按可能性从高到低给出最多 3 个“一级/二级”，必须来自当前启用分类。");
        builder.append("\n6. 退款/冲正必须填 refundInflow=true，不得当作普通收入；转账必须填 isTransfer=true 且 type=2。");

        builder.append("\n\n【分类规则】");
        builder.append("\n1. 分类必须优先使用给定的项目分类。");
        builder.append("\n2. 如果某一级分类有二级分类列表，强烈建议根据消费场景选择合适的二级分类填入 subCategory 字段。");
        builder.append("\n3. 例如：餐饮 -> [早餐, 午餐, 晚餐, 夜宵, 快餐, 正餐, 奶茶饮品, 咖啡]，如果是奶茶店消费，category=\"餐饮\", subCategory=\"奶茶饮品\"。");
        builder.append("\n4. 例如：购物 -> [便利店, 超市, 百货, 电商]，如果是美宜佳、7-11等便利店，category=\"购物\", subCategory=\"便利店\"。");
        builder.append("\n5. 二级分类能让账单更精准，强烈建议优先使用二级分类。");
        builder.append("\n6. 如果确实找不到合适的二级分类，subCategory 可以留空。");
        builder.append("\n7. category 与 subCategory 必须从上面给出的当前启用分类中逐字选择，禁止编造、禁止使用未列出的\"其他\"或\"自定义\"。没有把握时选最接近的真实分类并把 confidence 降到 0.85 以下；确实无法归类时 category 留空、confidence 填 0，交由用户手动确认。");
        builder.append("\n8. 外卖、餐厅、饭、奶茶、咖啡、早餐、午餐、晚餐优先归为餐饮相关分类及对应二级分类。");
        builder.append("\n9. 便利店、超市、商场、淘宝、京东、拼多多、天猫优先归为购物相关分类及对应二级分类，除非商品明显属于餐饮、交通、医疗等更具体分类。");

        builder.append("\n\n【备注规则】");
        builder.append("\n1. note 应简洁描述这笔账，例如商家名、商品名或用途。");
        builder.append("\n2. 不要把订单号、交易单号、手机号、条形码、无关广告、配送承诺写入 note。");
        builder.append("\n3. 多账单列表中，如果只能看到商户名，则 note 使用商户名。");
        builder.append("\n4. note 必须优先使用真实商户名、店铺名、收款方名称、交易对象名称；但页面出现『转账备注』『转账说明』『付款备注』『收款理由』等交易用途说明时，按第 11 条优先使用该备注。");
        builder.append("\n5. 支付成功页面中，金额附近或支付方式上方的商户名称，通常就是正确 note。");
        builder.append("\n6. 不要把广告、推荐商品、营销红包活动（如『天天领红包』『支付有礼』『立即领取』）、猜你喜欢、App名称、频道名称作为 note。");
        builder.append("\n7. 像\"淘宝闪购\"\"天天领红包\"\"支付有礼\"\"广告\"\"立即领\"等内容属于营销信息，不能作为 note。");
        builder.append("\n8. 如果同时出现商户名和平台名，优先使用商户名。例如\"长葛市图灵网络科技\"与\"淘宝闪购\"同时出现时，note 应为\"长葛市图灵网络科技\"。");
        builder.append("\n9. 如果是支付成功页面，note 优先级如下：商户名称 > 店铺名称 > 商品名称 > 平台名称。");
        builder.append("\n10. 不要把\"支付宝\"\"微信支付\"\"淘宝\"\"美团\"等支付平台名称直接作为 note，除非页面里没有真实商户信息。");
        builder.append("\n11. 页面中的『转账备注』『转账说明』『付款备注』『收款理由』等字段是交易用途说明（如『转账备注：闲鱼惊喜红包』『房租』『AA饭钱』），不是营销广告；内容简洁明确时，note 必须优先使用该字段的值（如上例 note 用\"闲鱼惊喜红包\"），而不是公司抬头或平台名。只有该字段为空或明显是广告文案时，才回退使用商户名。");
        builder.append("\n12. 不要把客服QQ、客服微信、客服电话、订单号、交易单号、商户单号、流水号、快递单号、手机号、验证码、网址写入 note。");
        builder.append("\n13. 页面中的『商品说明』『商品名称』如果只是客服QQ、订单号、联系方式、广告等噪声，不要当作商户名；应改用页面顶部/中间的商户名称（如收款方、商户全称、金额上方的大标题）。");

        builder.append("\n\n【资产账户规则】");
        builder.append("\n1. asset 必须尽量从给定资产列表中选择最合适的账户名称。");
        builder.append("\n2. 如果截图或用户描述中出现微信、支付宝、银行卡、余额、花呗、信用卡等支付方式，应匹配最接近的资产账户。");
        builder.append("\n3. 如果出现具体银行卡尾号或信用卡名称，应优先匹配对应资产账户。");
        builder.append("\n4. 如果无法判断，可以留空。");
        
        return builder.toString();
    }
}
