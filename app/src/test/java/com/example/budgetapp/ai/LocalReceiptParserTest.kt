package com.example.budgetapp.ai

import com.example.budgetapp.util.CategoryPresetDefinitions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LocalReceiptParserTest {
    private val expenseCategories = listOf("餐饮", "交通", "购物", "娱乐", "医疗", "教育", "居家", "其他", "自定义")
    private val incomeCategories = listOf("工资", "奖金", "投资", "兼职", "礼金", "其他收入", "自定义")

    @Test
    fun ignoresCustomerServiceQqAndOrderNoInProductDescription() {
        val text = """
            账单详情
            链动小铺
            -0.97
            交易成功
            支付时间 2026-12-09 20:56:28
            付款方式 账户余额
            商品说明 客服QQ：800000957；订单号：LD261209123456
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        val d = drafts[0]
        assertEquals(0.97, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("链动小铺", d.note)
    }

    @Test
    fun parsesPaymentScreenshotWithCurrency() {
        val text = """
            支付成功
            -¥35.50
            当前状态 支付成功
            收款方全称
            牛肉面馆
            商品说明
            牛肉面
            实付金额
            ¥35.50
            支付方式 零钱
            支付时间 2026-12-17 09:05:12
            账单详情
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        val d = drafts[0]
        assertEquals(0, d.type)
        assertEquals(35.5, d.amount, 0.001)
        assertEquals("餐饮", d.category)
        assertTrue("note=${d.note}", d.note.contains("牛肉") || d.note.contains("面"))
        val cal = Calendar.getInstance().apply { timeInMillis = d.date }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(17, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun prefersActualAmountOverDiscount() {
        val text = "订单金额 ¥58.00\n优惠 ¥8.00\n实付款 ¥50.00\n收款方 便利店\n交易时间 2026-12-16 18:22:01"
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        assertEquals(50.0, drafts[0].amount, 0.001)
        assertEquals("购物", drafts[0].category)
    }

    @Test
    fun parsesIncomeAndNoCurrencyAmount() {
        val text = "收款成功\n到账金额 200.00元\n付款方 张三\n到账时间 2026-12-17 10:20\n备注 红包"
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        val d = drafts[0]
        assertEquals(1, d.type)
        assertEquals(200.0, d.amount, 0.001)
        assertTrue(d.category in incomeCategories)
    }

    @Test
    fun rejectsTextWithoutAmount() {
        val drafts = LocalReceiptParser.parseWithCategories(
            "支付成功\n收款方 牛肉面馆\n账单详情", expenseCategories, incomeCategories
        )
        assertTrue(drafts.isEmpty())
    }

    @Test
    fun handlesOcrSplitAmountLinesAndMerchantSuffix() {
        val text = "支付成功\n-35.50\n支付成功\n牛内面馆\n实付金额\n435.50\n支付方式 零钱\n支付时间 2026-12-17 09:05:12"
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        assertEquals(35.5, drafts[0].amount, 0.001)
        assertEquals("餐饮", drafts[0].category)
        assertTrue("note=${drafts[0].note}", drafts[0].note.contains("牛内面馆"))
    }

    @Test
    fun parsesPaidLabelWithoutCurrencyLikeQianjiAmountRule() {
        val text = "已支付 35.00\n收款方 牛肉面馆\n支付时间 2026-12-17 09:05:12"
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        assertEquals(35.0, drafts[0].amount, 0.001)
        assertEquals("餐饮", drafts[0].category)
        assertEquals("牛肉面馆", drafts[0].note)
    }

    @Test
    fun parsesSignedCurrencyIncome() {
        val text = "收款成功\n¥+200.00\n付款方 张三\n到账时间 2026-12-17 10:20"
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        assertEquals(1, drafts[0].type)
        assertEquals(200.0, drafts[0].amount, 0.001)
        assertTrue(drafts[0].category in incomeCategories)
    }

    @Test
    fun ignoresButtonsAndPromoLinesWhenChoosingMerchant() {
        val text = """
            支付成功
            牛肉面馆
            实付金额
            ¥35.50
            账单详情
            券后¥9.90
            立即领取 100 积分
            分享
            会员商店
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertEquals(1, drafts.size)
        assertEquals(35.5, drafts[0].amount, 0.001)
        assertEquals("餐饮", drafts[0].category)
        assertEquals("牛肉面馆", drafts[0].note)
    }

    @Test
    fun classifiesWechatExperienceRewardScreenshotFromDeclaredCategory() {
        // 用户截图：微信「交易成功 / 付款方式 红包 / 商品说明 体验金奖励发放 / 账单分类 投资理财 / 计入收支」
        val text = """
            交易成功
            +0.01
            创建时间 2026-12-17 00:35:34
            付款方式 红包
            商品说明 体验金奖励发放
            更多
            账单管理
            我的消费图鉴
            账单分类 投资理财
            标签 请选择
            使用记账本，查看自定义分类、标签统计
            计入收支
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithTree(
            text,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, drafts.size)
        val d = drafts[0]
        assertEquals("体验金奖励发放应识别为收入", 1, d.type)
        assertEquals(0.01, d.amount, 0.0001)
        assertEquals("投资", d.category)
        assertEquals("理财收益", d.subCategory)
        assertEquals("体验金奖励发放", d.note)
        val cal = Calendar.getInstance().apply { timeInMillis = d.date }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(17, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(35, cal.get(Calendar.MINUTE))
    }

    @Test
    fun experienceRewardWithoutDeclaredFieldStillUsesBuiltInIncomeRule() {
        val text = """
            交易成功
            +0.01
            创建时间 2026-12-17 00:35:34
            付款方式 红包
            商品说明 体验金奖励发放
            计入收支
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithTree(
            text,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, drafts.size)
        val d = drafts[0]
        assertEquals(1, d.type)
        assertEquals("投资", d.category)
        assertEquals("理财收益", d.subCategory)
        assertEquals("体验金奖励发放", d.note)
    }

    @Test
    fun unsignedExperienceRewardAmountStillCountsAsIncome() {
        // 支付宝余额宝账单详情页：金额节点没有 +/- 符号，仍应凭「体验金奖励发放」判成收入。
        val text = """
            账单详情
            余额宝
            0.01
            交易成功
            创建时间 2026-12-17 00:35:34
            付款方式 红包
            商品说明 体验金奖励发放
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithTree(
            text,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, drafts.size)
        val d = drafts[0]
        assertEquals("无符号的体验金奖励发放仍应识别为收入", 1, d.type)
        assertEquals(0.01, d.amount, 0.0001)
        assertEquals("投资", d.category)
        assertEquals("理财收益", d.subCategory)
    }

    @Test
    fun declaredWechatFoodCategoryBeatsGenericShoppingDefault() {
        val text = """
            交易成功
            -¥35.50
            收款方 某某餐饮店
            账单分类 餐饮美食
            计入收支
            标签 请选择
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithTree(
            text,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, drafts.size)
        assertEquals(0, drafts[0].type)
        assertEquals("餐饮", drafts[0].category)
        assertTrue("备注不能取页面开关文案: ${drafts[0].note}", drafts[0].note != "计入收支")
    }

    @Test
    fun paymentMethodRedPacketDoesNotTurnFoodExpenseIntoRedPacketGift() {
        val text = """
            支付成功
            -¥28.00
            付款方式 红包
            商品说明 美团外卖 牛肉面
            计入收支
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithTree(
            text,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, drafts.size)
        assertEquals(0, drafts[0].type)
        assertEquals("餐饮", drafts[0].category)
        assertEquals("外卖", drafts[0].subCategory)
    }

    @Test
    fun fixedCompoundRulesApplyToOfflineReceiptParsing() {
        val foodText = """
            支付成功
            -¥28.00
            收款方 某某米粉店
            商品说明 桂林米粉
            支付时间 2026-12-17 12:05:12
        """.trimIndent()
        val foodDrafts = LocalReceiptParser.parseWithTree(
            foodText,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, foodDrafts.size)
        assertEquals("餐饮", foodDrafts[0].category)
        assertEquals("快餐简餐", foodDrafts[0].subCategory)

        val phoneText = """
            支付成功
            -¥50.00
            收款方 中国移动
            商品说明 手机话费
            支付时间 2026-12-17 12:06:12
        """.trimIndent()
        val phoneDrafts = LocalReceiptParser.parseWithTree(
            phoneText,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, phoneDrafts.size)
        assertEquals("通讯", phoneDrafts[0].category)
        assertEquals("手机话费", phoneDrafts[0].subCategory)
    }

    @Test
    fun offlineScreenshotAppliesLayer2HardRulesBeforeClassification() {
        val walletIn = """
            支付成功
            ¥200.00
            收款方 零钱通
            商品说明 零钱通充值
            支付时间 2026-12-17 13:00:00
        """.trimIndent()
        val inDrafts = LocalReceiptParser.parseWithTree(
            walletIn,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals("drafts=$inDrafts", 1, inDrafts.size)
        val inDraft = inDrafts[0]
        assertEquals("零钱通充值必须判为内部转账", 2, inDraft.type)
        assertEquals("内部转账", inDraft.category)
        assertEquals("余额宝零钱通", inDraft.subCategory)
        assertTrue(inDraft.excludeFromStats)
        assertTrue(inDraft.excludeFromBudget)
        val saved = inDraft.toTransaction()
        assertEquals(2, saved.type)
        assertTrue(saved.excludeFromStats)

        val yieldText = """
            账单详情
            余额宝-收益发放
            ¥1.23
            支付时间 2026-12-17 14:00:00
        """.trimIndent()
        val yieldDrafts = LocalReceiptParser.parseWithTree(
            yieldText,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals("drafts=$yieldDrafts", 1, yieldDrafts.size)
        val yieldDraft = yieldDrafts[0]
        assertEquals("活期收益先截胡为收入", 1, yieldDraft.type)
        assertEquals("投资", yieldDraft.category)
        assertEquals("理财收益", yieldDraft.subCategory)
        assertEquals(false, yieldDraft.excludeFromStats)
    }
}
