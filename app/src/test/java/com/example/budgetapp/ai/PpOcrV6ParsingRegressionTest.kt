package com.example.budgetapp.ai

import com.example.budgetapp.util.CategoryPresetDefinitions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * PP-OCRv6 Small 14 张实测截图文本的离线解析回归。
 * 文本来自 vm 的真实 OCR 输出（含状态栏/Toast/按钮噪声），只覆盖解析规则，不依赖 Android。
 */
class PpOcrV6ParsingRegressionTest {
    private fun parse(rawText: String): TransactionDraft {
        val drafts = LocalReceiptParser.parseWithTree(
            rawText,
            CategoryPresetDefinitions.getPresetExpenseCategories(),
            CategoryPresetDefinitions.getPresetIncomeCategories(),
            CategoryPresetDefinitions.getPresetExpenseTree(),
            CategoryPresetDefinitions.getPresetIncomeTree(),
        )
        assertEquals("应只生成一条草稿，实际=$drafts", 1, drafts.size)
        return drafts[0]
    }

    @Test
    fun ccbInterestDepositIsIncomeInvest() {
        val text = """
            明细详情
            利息存入
            ¥0.08
            交易账户
            建设银行 6217***4085
            交易时间
            2026-12-21 02:27:15
            交易地点/附言
            对方账户
            记账日
            2026-12-21
            账户余额
            ￥911.21
            备注
            记录点什么
        """.trimIndent()
        val d = parse(text)
        assertEquals(0.08, d.amount, 0.001)
        assertEquals("利息存入应判为收入", 1, d.type)
        assertEquals("投资", d.category)
        assertEquals("利息存入", d.note)
        assertTrue(d.dateExplicit)
        assertCalendar(d, 2026, 12, 21, 2, 27)
    }

    @Test
    fun alipayTransferRepaymentKeepsChunCui() {
        val text = """
            账单详情
            全部账单
            ChunCui(蒋坤成)>
            -0.11
            交易成功
            创建时间
            2026-12-12 00:39:36
            付款方式
            账户余额>
            转账备注
            还款
            对方账户
            ChunCui(蒋坤成) chu***@outlook.com
            支付奖励
            已领取1积分>
            账单管理
            我的消费图鉴
            账单分类
            转账红包 >
            为您推荐
            还款+
            计入收支
            添加 >
            ¥0.11·红包转账
            上滑或轻触展开
        """.trimIndent()
        val d = parse(text)
        assertEquals(0.11, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("ChunCui", d.note)
        assertCalendar(d, 2026, 12, 12, 0, 39)
    }

    @Test
    fun alipayYuEBaoTransferOutIsInternalTransfer() {
        val text = """
            < 账单详情
            全部账单
            中国建设银行
            310.42
            交易成功
            到账时间
            预计2小时内到账
            创建时间
            2026-12-18 21:05:27
            转出进度
            付款成功
            到账成功
            余额宝-转出到银行卡
            转入账户
            中国建设银行(4085)
            账单分类
            理财>
            当前页面未检测到账单特征
            使用记账本，查看自定义分类、标签统计
        """.trimIndent()
        val d = parse(text)
        assertEquals(310.42, d.amount, 0.001)
        assertEquals("余额宝转出应走内部转账", 2, d.type)
        assertEquals("内部转账", d.category)
        assertTrue(d.excludeFromStats)
        assertTrue(d.excludeFromBudget)
    }

    @Test
    fun alipayPlusAmountWithoutIncomePhraseIsIncome() {
        val text = """
            < 账单详情
            全部账单
            杭州闲鱼信息技术有限公司
            +0.02
            交易成功
            创建时间
            2026-12-2113:30:22
            转账备注
            闲鱼惊喜红包
            对方账户
            杭州闲鱼信息技术有限公司
            账单分类
            转账红包 >
            为您推荐
            卖闲置+
            发红包+
            计入收支
            查看
            当前页面未检测到账单特征
            对此订单有疑问
        """.trimIndent()
        val d = parse(text)
        assertEquals(0.02, d.amount, 0.001)
        assertEquals("独立 +金额行应判为收入", 1, d.type)
        assertEquals("杭州闲鱼信息技术有限公司", d.note)
        assertCalendar(d, 2026, 12, 21, 13, 30)
    }

    @Test
    fun alipayCampusCardTopUpIsEducation() {
        val text = """
            < 账单详情
            全部账单
            广东松山职业技术学院>
            -10.00
            交易成功
            支付时间
            2026-12-2117:13:22
            付款方式
            账户余额>
            支付奖励
            立即领取2积分
            收单机构
            支付宝支付科技有限公司
            收款方全称
            广东松山职业技术学院
            交易详情
            完美校园>
            支付成功
            校园卡充值
            共1件
            账单管理
            已解锁"休闲娱乐"贴纸，去兑换好礼
            账单分类
            教育培训>
            当前页面未检测到账单特征
            标签
            请选择 >
            使用记账本，查看自定义分类、标签统计
            计入收古
        """.trimIndent()
        val d = parse(text)
        assertEquals(10.00, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("广东松山职业技术学院", d.note)
        assertEquals("教育", d.category)
        assertCalendar(d, 2026, 12, 21, 17, 13)
    }

    @Test
    fun taobaoLongOrderNumbersAreNotAmount() {
        val text = """
            全部账单
            淘宝平台商户
            -12.00
            当前状态
            支付成功
            支付时间
            2026年12月20日13:08:14
            商户简称
            淘宝平台商户
            收单机构
            财付通支付科技有限公司
            支付方式
            建设银行储蓄卡(4085)
            交易单号
            4500000601202612203536
            288024
            商户单号
            13130600726122016582588
            984207
            当前页面未检测到账单特征
        """.trimIndent()
        val d = parse(text)
        assertEquals(12.00, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("淘宝平台商户", d.note)
        assertEquals("购物", d.category)
        assertCalendar(d, 2026, 12, 20, 13, 8)
    }

    @Test
    fun mixuePaymentMethodInlineAmountDoesNotOverrideOrderAmount() {
        val text = """
            蜜雪冰城
            交易详情
            -4.45
            蜜雪冰城
            当前状态
            支付成功
            支付时间
            2026年12月17日09:49:53
            商品
            蜜雪冰城952494店
            商户全称
            蜜雪冰城股份有限公司
            收单机构
            上海富友支付服务股份有限公司
            支付方式
            建设银行储蓄卡(4085)付款¥1.45
            零钱
            交易单号
            4500000401202612173237702594
            商户单号
            315187
            未识别出有效账单
        """.trimIndent()
        val d = parse(text)
        assertEquals("支付方式行内嵌的 1.45 不能覆盖订单金额", 4.45, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("蜜雪冰城股份有限公司", d.note)
        assertEquals("餐饮", d.category)
        assertCalendar(d, 2026, 12, 17, 9, 49)
    }

    @Test
    fun wechatGroupPaymentUsesPaidShareInsteadOfTotal() {
        val text = """
            黄景科发起的群收款
            共¥240.00，均摊为8份，每份金额¥30.00
            活动收款
            已支付¥30.00
            4人未支付，3人已支付
            潘奕博 待支付 ¥30.00
            潮汕弟弟 待支付 ¥30.00
            陈晓聪 待支付¥30.00
            伍锐烨 待支付 ¥30.00
            胡锦坤 已支付 ¥30.00
            刘嘉鑫 已支付¥30.00
            邓振轩 已支付¥30.00
        """.trimIndent()
        val d = parse(text)
        assertEquals("群收款应取本人已支付 30，而不是总额 240", 30.00, d.amount, 0.001)
        assertEquals("已支付应为支出", 0, d.type)
        assertEquals("黄景科发起的群收款", d.note)
    }

    @Test
    fun wechatBalanceWithdrawIsInternalTransfer() {
        val text = """
            微信支付
            零钱提现发起
            提现金额
            ￥201.43
            提现银行
            建设银行(4085)
            提现时间
            2026-12-13 15:11:04
            预计到账时间
            2026-12-13 17:11:05
            零钱提现已到账
            提现金额
            ￥201.43
            提现银行
            建设银行(4085)
            提现时间
            2026-12-13 15:11:04
            到账时间
            2026-12-13 15:11:05
            备注
            本次使用提现免费额度，服务费减免￥0.20
            ¥201.43·转账
            支付服务上滑或轻触展井惠×
        """.trimIndent()
        val d = parse(text)
        assertEquals(201.43, d.amount, 0.001)
        assertEquals("零钱提现不能因为「已到账」判成收入", 2, d.type)
        assertEquals("内部转账", d.category)
        assertTrue(d.excludeFromStats)
    }

    @Test
    fun jdOrderParsesAmountAndMerchant() {
        val text = """
            京东
            交易详情
            -4.76
            京东
            当前状态
            支付成功
            支付时间
            2026年11月11日20:18:36
            商品
            京东-订单编号3679484016127412
            收单机构
            财付通支付科技有限公司
            支付方式
            零钱
            交易单号
            4500000559202611114811846568
            商户单号
            6181972611112018290786677273
        """.trimIndent()
        val d = parse(text)
        assertEquals(4.76, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("购物", d.category)
        assertTrue(d.note.contains("京东"))
        assertCalendar(d, 2026, 11, 11, 20, 18)
    }

    @Test
    fun xianyuOrderIgnoresLongOrderNumberAndKeepsAmount() {
        val text = """
            < 账单详情
            全部账单
            闲鱼
            X***9
            -1.55
            等待确认收货
            支付时间
            2026-12-19 15:45:35
            付款方式
            账户余额(个人余额)>
            商品说明
            【真人在线闪购免单卡】淘宝闪购助力
            拉满15人头【快单】闪
            支付奖励
            已领取2积分>
            订单号
            2026121923001187071613392425
            商家订单号
            T200P5127917148152013309
            账单管理
            已解锁"日用百货"贴纸，去兑换好礼
            账单分类
            日用百货 >
            计入收支
            备注
            添加 >
            查看往来记录
            往来流水证明
        """.trimIndent()
        val d = parse(text)
        assertEquals(1.55, d.amount, 0.001)
        assertEquals(0, d.type)
        assertCalendar(d, 2026, 12, 19, 15, 45)
        assertFalse(d.note.contains("订单号"))
    }

    @Test
    fun valveGamePurchaseUsesDiscountedAmount() {
        val text = """
            全部账单
            Valve
            -64.50
            原价
            74.50人民币(11.08美元)
            汇率
            1美元=6.722560人民币
            优惠
            10元微信立减金优惠¥10.00
            当前状态
            支付成功
            支付时间
            2026年12月13日15:03:15
            商品
            Steampowered.com
            商户全称
            Valve Corporation
            收单机构
            NUVEI LIMITED
            支付方式
            建设银行储蓄卡(4085)
            交易单号
            4500000638202612137753564144
            商户单号
            1620000984984414
        """.trimIndent()
        val d = parse(text)
        assertEquals("应取实付 64.50，而不是原价 74.50 或优惠 10.00", 64.50, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("Valve Corporation", d.note)
        assertEquals("娱乐", d.category)
        assertCalendar(d, 2026, 12, 13, 15, 3)
    }

    @Test
    fun dormElectricityBillIsHomeUtility() {
        val text = """
            广东松山职业技术学院
            用电时长：0天23小时58分
            交易成功
            扣费金额(元)
            ¥17.57
            房间名称
            莲花校区->校外24栋->校外24-701
            扣费金额(元)
            ¥17.57
            用电量
            27.98度
            上次抄表读数
            2489.3度
            本次抄表读数
            2517.28度
            扣费执行时间
            2026-12-18 00:05:35
            上次抄表时间
            2026-12-17 00:03:35
            本次抄表时间
            2026-12-18 00:01:48
            交易状态
            交易成功
            消费内容
            预付费扣费
            消费渠道
            系统代扣
            备注
        """.trimIndent()
        val d = parse(text)
        assertEquals("应取扣费金额 17.57，而不是用电量 27.98", 17.57, d.amount, 0.001)
        assertEquals(0, d.type)
        assertEquals("居家", d.category)
        assertCalendar(d, 2026, 12, 18, 0, 5)
    }

    private fun assertCalendar(d: TransactionDraft, y: Int, m: Int, day: Int, h: Int, min: Int) {
        assertTrue("应解析出显式日期", d.dateExplicit)
        val c = Calendar.getInstance().apply { timeInMillis = d.date }
        assertEquals("year", y, c.get(Calendar.YEAR))
        assertEquals("month", m, c.get(Calendar.MONTH) + 1)
        assertEquals("day", day, c.get(Calendar.DAY_OF_MONTH))
        assertEquals("hour", h, c.get(Calendar.HOUR_OF_DAY))
        assertEquals("minute", min, c.get(Calendar.MINUTE))
    }
}