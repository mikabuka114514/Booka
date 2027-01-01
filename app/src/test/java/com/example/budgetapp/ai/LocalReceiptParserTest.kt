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
    fun parsesBankCardDetailPageAfterLayoutReconstruction() {
        // 建设银行交易详情页：ML Kit 按列输出（整列标签在前、整列数值在后），且底部带理财广告
        val boxes = listOf(
            OcrLineBox("详情", 360, 150, 480, 210),
            OcrLineBox("收入", 360, 330, 480, 390),
            OcrLineBox("¥ +9.80", 300, 420, 760, 520),
            OcrLineBox("您尾号为4085的储蓄账户最新交易提醒:", 60, 640, 900, 700),
            OcrLineBox("交易币种:", 60, 780, 300, 840),
            OcrLineBox("交易时间:", 60, 900, 300, 960),
            OcrLineBox("交易类型:", 60, 1020, 300, 1080),
            OcrLineBox("交易金额:", 60, 1140, 300, 1200),
            OcrLineBox("交易对象:", 60, 1260, 300, 1320),
            OcrLineBox("交易摘要:", 60, 1380, 300, 1440),
            OcrLineBox("可用余额:", 60, 1770, 300, 1830),
            OcrLineBox("人民币", 1120, 780, 1300, 840),
            OcrLineBox("2026/12/22 14:14:51", 780, 900, 1300, 960),
            OcrLineBox("收入", 1180, 1020, 1300, 1080),
            OcrLineBox("9.80", 1180, 1140, 1300, 1200),
            OcrLineBox("云浮市伊顿实验学校", 760, 1260, 1300, 1320),
            OcrLineBox("附言：退高中2023级5班 邓振轩资料费", 680, 1380, 1300, 1440),
            OcrLineBox("921.01", 1160, 1770, 1300, 1830),
            OcrLineBox("赚到钱再放心花!", 80, 2050, 480, 2130),
            OcrLineBox("活钱管理就用龙钱宝1号", 80, 2160, 460, 2210),
            OcrLineBox("理财非存款，产品有风险，投资须谨慎（中国建设银行代销）", 60, 2280, 900, 2330),
            OcrLineBox("账户查询", 100, 2650, 220, 2710),
            OcrLineBox("明细查询", 380, 2650, 500, 2710),
            OcrLineBox("信用卡申请", 680, 2650, 820, 2710),
            OcrLineBox("稳健投资", 980, 2650, 1120, 2710),
        )
        val text = OcrLayoutReconstructor.reconstructText(boxes)
        val drafts = LocalReceiptParser.parseWithTree(
            text,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, drafts.size)
        val d = drafts[0]
        assertEquals(9.80, d.amount, 0.001)
        assertEquals("云浮市伊顿实验学校", d.merchant)
        assertEquals("云浮市伊顿实验学校", d.note)
        assertTrue("分类不能被底部理财广告带偏: ${d.category}", d.category != "投资")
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

    @Test
    fun mapsStandardTreeCategoriesAndFixesDiscountPrecedenceAndMalformedNumbers() {
        val bike = LocalReceiptParser.parseWithTree(
            "支付成功\n美团单车\n¥1.50\n2026-12-29 08:30:00",
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, bike.size)
        assertEquals("交通", bike[0].category)
        assertEquals("共享单车", bike[0].subCategory)

        val supermarket = LocalReceiptParser.parseWithTree(
            "支付成功\n盒马鲜生\n¥68.00\n2026-12-29 19:00:00",
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, supermarket.size)
        assertEquals("购物", supermarket[0].category)
        assertEquals("日用百货", supermarket[0].subCategory)

        val discountPick = LocalReceiptParser.parseWithTree(
            "实付金额 优惠抵扣¥20.00\n¥38.00\n星巴克",
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals(1, discountPick.size)
        assertEquals(38.0, discountPick[0].amount, 0.001)

        assertTrue(LocalReceiptParser.parseWithTree(
            "支付成功\n¥10,00",
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        ).isEmpty())
        assertTrue(LocalReceiptParser.parseWithTree(
            "支付成功\n¥1.234.56",
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        ).isEmpty())
    }

    @Test
    fun ignoresStandaloneUnsignedIntegersLike12306() {
        val only12306 = LocalReceiptParser.parseWithCategories(
            "支付成功\n12306\n订单详情",
            expenseCategories,
            incomeCategories,
        )
        assertTrue("纯整数 12306 不能误识为金额: $only12306", only12306.isEmpty())

        val withRealAmount = LocalReceiptParser.parseWithCategories(
            "支付成功\n12306\n实付金额\n29.50\n交易时间 2026-12-31 12:30:00",
            expenseCategories,
            incomeCategories,
        )
        assertEquals(1, withRealAmount.size)
        assertEquals(29.50, withRealAmount[0].amount, 0.001)

        val labeled12306 = LocalReceiptParser.parseWithCategories(
            "铁路12306 支付成功",
            expenseCategories,
            incomeCategories,
        )
        assertTrue("带标签行中的纯整数 12306 不能误识为金额: $labeled12306", labeled12306.isEmpty())

        val labeledYearOnly = LocalReceiptParser.parseWithCategories(
            "2027年01月01日 支付成功",
            expenseCategories,
            incomeCategories,
        )
        assertTrue("带标签行中的年份/日期数字不能误识为金额: $labeledYearOnly", labeledYearOnly.isEmpty())

        val labeledYearWithRealAmount = LocalReceiptParser.parseWithCategories(
            "2027年1月1日 支付成功 35",
            expenseCategories,
            incomeCategories,
        )
        assertEquals(1, labeledYearWithRealAmount.size)
        assertEquals(35.0, labeledYearWithRealAmount[0].amount, 0.001)

        val realLarge12306Amount = LocalReceiptParser.parseWithCategories(
            "实付金额 12306.00",
            expenseCategories,
            incomeCategories,
        )
        assertEquals(1, realLarge12306Amount.size)
        assertEquals(12306.0, realLarge12306Amount[0].amount, 0.001)
    }

    @Test
    fun rejectsSpeedTestAndOtherNonBillPagesWithoutBillSignal() {
        val speedTestText = """
            Current network speed:50Mbps ~ 100Mbps,More than 20% of users the world!
            Tips: AI speed test has shortened the speed test
            duration
            by 1s.
            7.88
            Download/
            MB/s
            Data used: 56 MB
            9.40
            Upload/MB/s
            Data used: 72 MB
            Latency/ms
            18.0
            Jitter/ms
            14.0
            Packet loss/%
            0.0
        """.trimIndent()
        val speedDrafts = LocalReceiptParser.parseWithCategories(
            speedTestText,
            expenseCategories,
            incomeCategories,
        )
        assertTrue("测速页不应误识别为账单: $speedDrafts", speedDrafts.isEmpty())

        val nonBillNumeric = """
            系统版本信息
            单元 3
            元素评分
            7.88
            12.34
        """.trimIndent()
        assertTrue(
            "无货币/账单上下文的纯数字页不应误识别（含「单元/元素」字样）",
            LocalReceiptParser.parseWithCategories(nonBillNumeric, expenseCategories, incomeCategories).isEmpty(),
        )
    }

    @Test
    fun skipsBareNumbersAdjacentToNonAmountUnitsEvenWithBillSignal() {
        val text = """
            支付说明
            7.88
            Download/
            MB/s
            9.40
            Upload/MB/s
            Latency/ms
            18.0
            Packet loss/%
            0.0
        """.trimIndent()
        val drafts = LocalReceiptParser.parseWithCategories(text, expenseCategories, incomeCategories)
        assertTrue("邻接非金额计量单位的裸数字不应被选为金额: $drafts", drafts.isEmpty())

        val withRealAmount = """
            支付成功
            中国联通 宽带500Mbps
            59.00
            优惠20%
            38.00
        """.trimIndent()
        val telecomDrafts = LocalReceiptParser.parseWithCategories(withRealAmount, expenseCategories, incomeCategories)
        assertEquals(1, telecomDrafts.size)
        assertEquals(59.00, telecomDrafts[0].amount, 0.001)
    }

    @Test
    fun keepsMinimalOfflineBillSignalsWorking() {
        val expense = LocalReceiptParser.parseWithCategories("支出\n35.50", expenseCategories, incomeCategories)
        assertEquals(1, expense.size)
        assertEquals(0, expense[0].type)
        assertEquals(35.50, expense[0].amount, 0.001)

        val income = LocalReceiptParser.parseWithCategories("收入\n+200.00", expenseCategories, incomeCategories)
        assertEquals(1, income.size)
        assertEquals(1, income[0].type)
        assertEquals(200.00, income[0].amount, 0.001)

        val group = LocalReceiptParser.parseWithCategories("群收款\n已支付 25.00", expenseCategories, incomeCategories)
        assertEquals(1, group.size)
        assertEquals(25.00, group[0].amount, 0.001)

        val currencyOnly = LocalReceiptParser.parseWithCategories("¥35.50", expenseCategories, incomeCategories)
        assertEquals(1, currencyOnly.size)
        assertEquals(35.50, currencyOnly[0].amount, 0.001)

        val rmbOnly = LocalReceiptParser.parseWithCategories("RMB 18.80", expenseCategories, incomeCategories)
        assertEquals(1, rmbOnly.size)
        assertEquals(18.80, rmbOnly[0].amount, 0.001)
    }
}
