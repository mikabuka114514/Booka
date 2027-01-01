package com.example.budgetapp.ai

import android.content.Context
import com.example.budgetapp.util.CategoryManager
import com.example.budgetapp.util.AiCategoryRuleManager
import com.example.budgetapp.recognition.DefaultCategoryRules
import com.example.budgetapp.recognition.ExplicitCategoryRules
import com.example.budgetapp.recognition.LocalAutoTrackRulePack
import com.example.budgetapp.recognition.CategoryTreeMapper
import com.example.budgetapp.recognition.RecognitionRulePack
import com.example.budgetapp.util.autotrack.BillVocabulary
import com.example.budgetapp.util.autotrack.DecisionEngine
import com.example.budgetapp.util.autotrack.LabelValueExtractor
import com.example.budgetapp.util.autotrack.MerchantNameFilter
import com.example.budgetapp.util.autotrack.UnifiedPipelinePrefilter
import java.util.Calendar
import kotlin.math.abs

/**
 * 无网络账单解析器：只根据本地 OCR 文本提取金额、收支方向、商户、分类与时间。
 * 解析结果会进入与在线 AI 相同的可编辑账单卡片，由用户确认后才会入账。
 */
object LocalReceiptParser {
    private val amountRegex = Regex(
        """(?:[+\-−]?\s*[¥￥]\s*[+\-−]?\s*|(?:RMB|CNY)\s*[+\-−]?\s*)((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)(?![0-9.]|,[0-9])|([+\-−]?(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?)\s*(?:元|块)(?![0-9.])""",
        RegexOption.IGNORE_CASE,
    )
    private val plainNumberRegex = Regex("""(?<![0-9A-Za-z.])([0-9]{1,6}(?:\.[0-9]{1,2})?)(?![0-9A-Za-z.])""")
    private val multiSpaceRegex = Regex("[ \\t]+")
    private val multiNewlineRegex = Regex("\\n{2,}")
    private val longDigitsRegex = Regex("""\d{10,}""")
    private val fourDigitsRegex = Regex("""\d{4,}""")
    private val groupPatternRegex = Regex("""^(.{1,20}?发起的群收款)$""")
    private val leadingNoiseRegex = Regex("""^[：:\-·\s]+""")
    private val trailingNoiseRegex = Regex("""[\s>＞›»]+$""")
    private val trailingParenRegex = Regex("""\s*[（(].*?[）)]\s*$""")
    private val trailingDoubleSpaceRegex = Regex("""\s{2,}.*$""")
    private val strictGroupedAmountRegex = Regex("""^(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?$""")
    private val currencySignalRegex = Regex(
        """[¥￥]|(?<![A-Za-z])(?:RMB|CNY)(?![A-Za-z])|\d[ \t]*(?:元|块)""",
        RegexOption.IGNORE_CASE,
    )
    private val nonAmountUnitRegex = Regex(
        """(?<![A-Za-z0-9])(?:[KMGT]?B/s|[KMG]?bps|ms|[KMG]?Hz|dBm|fps|px|°C|℃)(?![A-Za-z])|(?<![A-Za-z0-9])(?<!\d\s)[KMGT]B(?![A-Za-z])|/%|(?:^|[\s(（])%(?:$|[\s)）])""",
        RegexOption.IGNORE_CASE,
    )
    /** 独立成行的带正号金额（如支付宝收入明细里的「+0.02」），用于无强收入短语时判方向。 */
    private val explicitPositiveAmountLineRegex = Regex(
        """^(?:[+＋]\s*(?:[¥￥]\s*)?\d[0-9,]*(?:\.\d{1,2})?\s*元?|[¥￥]\s*[+＋]\s*\d[0-9,]*(?:\.\d{1,2})?\s*元?)$"""
    )
    /** 微信/支付宝群收款详情主状态行：只认行首的「已支付/待支付」，不认名单里的姓名列。 */
    private val groupPaymentStatusAmountRegex = Regex(
        """^(?:已支付|待支付)\s*[:：]?\s*[¥￥]?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    )
    private val dateTimeRegex = listOf(
        Regex("""(\d{4})[年\-/.](\d{1,2})[月\-/.](\d{1,2})日?\s*(\d{1,2})[:：](\d{2})(?:[:：](\d{2}))?"""),
        Regex("""(\d{1,2})月(\d{1,2})日\s*(\d{1,2})[:：](\d{2})"""),
        Regex("""(?<!\d)(\d{1,2})-(\d{1,2})\s+(\d{1,2}):(\d{2})"""),
        Regex("""(\d{4})[年\-/.](\d{1,2})[月\-/.](\d{1,2})日?"""),
    )

    private val expenseKeywords = listOf(
        "实付", "实付款", "合计", "总计", "应付", "支付金额", "付款金额", "交易金额",
        "订单金额", "收款金额", "到账金额", "退款金额", "消费金额", "金额", "付款成功", "支付成功",
    )
    private val offlineBillContextKeywords = listOf(
        "账单", "交易", "支付", "付款", "收款", "转账", "退款", "消费", "充值", "提现",
        "红包", "金额", "实付", "实收", "合计", "总计", "应付", "到账", "计入收支",
    )
    private val amountNoiseKeywords = listOf(
        "优惠", "立减", "折扣", "原价", "红包", "满减", "手续费", "余额", "可用额度", "积分",
        "返现", "已省", "节省", "抵用", "代金券", "优惠券", "找零", "储值", "扣减",
    )
    // 强收支方向词（strongIncomeKeywords / strongExpenseKeywords）已集中到
    // RecognitionRulePack.looksLikeStrongIncome / containsStrongDirectionKeyword，供无障碍等解析入口共用。
    private val ignoredMerchantLines = setOf(
        "支付成功", "付款成功", "交易成功", "已完成", "全部账单", "账单详情", "账单", "明细", "完成",
        "返回商家", "查看账单详情", "对订单有疑问", "更多", "首页", "我的", "消息", "发现", "服务",
        "微信支付", "支付宝", "付款", "收款", "收付款", "扫一扫", "卡包", "零钱", "零钱通", "余额",
        "余额宝", "花呗", "银行卡", "信用卡", "支付方式", "交易时间", "支付时间", "当前状态",
        "支付奖励", "支付有礼", "领取", "去查看", "我知道了",
        "计入收支", "不计入收支", "我的消费图鉴", "使用记账本", "查看自定义分类", "标签统计",
        "标签", "请选择", "更多", "账单管理", "账单分类", "商品说明", "商品名称",
        "交易币种", "交易类型", "交易金额", "交易对象", "交易对手", "交易摘要", "交易账户",
        "交易网点", "交易地点", "对方账户", "对方户名", "记账日", "可用余额", "账户余额", "明细详情",
        "账户查询", "明细查询", "信用卡申请", "稳健投资",
    )
    private val merchantLabels = listOf(
        "收款方全称", "收款方名称", "收款商户", "收款方", "收款人", "交易对方", "交易对象", "交易对手",
        "对方户名", "商户全称", "商户名称", "商家名称", "付款方", "对方账户", "商品说明", "商品名称",
        "交易说明", "付款给",
    )

    // Prevent a shorter merchant prefix such as "付款方" from consuming a different
    // semantic field such as "付款方式 红包" and returning the suffix "式 红包".
    private val nonCounterpartyFieldLabels = listOf(
        "付款方式", "支付方式", "收款方式", "退款方式", "交易方式",
        "付款卡", "收款卡", "付款账户", "到账账户", "支付工具",
    )

    private fun isNonCounterpartyFieldLine(line: String): Boolean {
        val value = line.trim()
        return nonCounterpartyFieldLabels.any { label ->
            value == label || value.startsWith("$label ") || value.startsWith("$label：")
                || value.startsWith("$label:")
        }
    }

    private val categoryKeywords: Map<String, List<String>> = linkedMapOf(
        "餐饮" to listOf(
            "餐", "饭", "面", "粉", "火锅", "烧烤", "奶茶", "咖啡", "星巴克", "瑞幸", "蜜雪", "麦当劳",
            "肯德基", "汉堡", "披萨", "麻辣烫", "小吃", "烘焙", "蛋糕", "外卖", "饿了么", "美团外卖",
            "茶百道", "喜茶", "霸王茶姬", "库迪", "早餐", "午餐", "晚餐", "夜宵", "食堂", "酒楼", "餐厅",
        ),
        "交通" to listOf(
            "地铁", "公交", "出租", "打车", "滴滴", "高德", "曹操", "铁路", "火车", "高铁", "机票", "航空",
            "加油", "停车", "高速", "ETC", "共享单车", "哈啰", "青桔", "交通卡", "充电桩", "车票",
        ),
        "购物" to listOf(
            "淘宝", "天猫", "京东", "拼多多", "抖音商城", "商场", "超市", "便利店", "服饰", "鞋", "数码",
            "家电", "严选", "得物", "唯品会", "屈臣氏", "盒马", "山姆", "沃尔玛", "永辉", "苏宁", "小米",
            "华为", "苹果", "Apple", "购物", "百货", "旗舰店", "专卖店",
        ),
        "娱乐" to listOf(
            "电影", "影院", "游戏", "KTV", "音乐", "会员", "视频", "优酷", "爱奇艺", "腾讯视频", "哔哩哔哩",
            "Steam", "Valve", "门票", "旅游", "酒店", "旅行", "运动", "健身", "演出", "剧本杀", "桌游", "娱乐",
        ),
        "医疗" to listOf("医院", "药店", "药房", "诊所", "体检", "挂号", "医疗", "口腔", "眼科", "医保"),
        "教育" to listOf("学费", "课程", "培训", "书店", "图书", "考试", "打印", "文具", "教育", "网课", "驾校", "校园卡"),
        "居家" to listOf(
            "房租", "水费", "电费", "用电", "预付费", "抄表", "扣费", "代扣", "系统代扣", "燃气", "物业", "话费", "流量", "宽带", "家政", "家具", "家居", "宜家",
            "维修", "装修", "快递", "生活缴费", "中国移动", "中国联通", "中国电信",
        ),
        "工资" to listOf("工资", "薪资", "发薪", "薪酬", "劳动报酬"),
        "奖金" to listOf("奖金", "绩效", "年终奖", "奖励"),
        "投资" to listOf("利息", "分红", "理财", "基金", "股票", "收益", "余额宝收益", "零钱通收益"),
        "兼职" to listOf("兼职", "稿费", "外快", "佣金", "劳务"),
        "礼金" to listOf("红包", "礼金", "份子钱", "压岁钱"),
    )

    @JvmStatic
    fun parse(context: Context, rawText: String): List<TransactionDraft> {
        val expenseCategories = CategoryManager.getExpenseCategories(context)
        val incomeCategories = CategoryManager.getIncomeCategories(context)
        val subEnabled = CategoryManager.isSubCategoryEnabled(context)
        val expenseSubs: Map<String, List<String>> = if (subEnabled) {
            expenseCategories.associateWith { parent ->
                CategoryManager.getSubCategories(context, parent) ?: emptyList()
            }
        } else emptyMap()
        val incomeSubs: Map<String, List<String>> = if (subEnabled) {
            incomeCategories.associateWith { parent ->
                CategoryManager.getSubCategories(context, parent) ?: emptyList()
            }
        } else emptyMap()
        val drafts = parseInternal(rawText, expenseCategories, incomeCategories, expenseSubs, incomeSubs)
        // 用户规则优先级最高：离线截图草稿也必须与在线 AI 草稿使用同一份关键字规则。
        for (draft in drafts) {
            AiCategoryRuleManager.applyRules(context, draft)
        }
        return drafts
    }

    /** 将本地离线解析结果直接投影为统一的 NormalizedTransaction 列表。 */
    @JvmStatic
    fun parseNormalized(
        context: Context,
        rawText: String,
        sourceKind: String = "SCREENSHOT",
        capturedAtMillis: Long = System.currentTimeMillis()
    ): List<com.example.budgetapp.util.autotrack.NormalizedTransaction> {
        return parse(context, rawText).mapNotNull { draft ->
            com.example.budgetapp.util.autotrack.NormalizedTransactionAdapter
                .fromTransactionDraft(draft, sourceKind, capturedAtMillis)
        }
    }

    /** 不依赖 Android Context 的解析入口，便于 JVM 单测与复用。 */
    @JvmStatic
    fun parseWithCategories(
        rawText: String,
        expenseCategories: List<String>,
        incomeCategories: List<String>,
    ): List<TransactionDraft> = parseInternal(rawText, expenseCategories, incomeCategories, emptyMap(), emptyMap())

    /** 带二级分类树的解析入口：平台显式分类与内置规则可以细化到二级分类。 */
    @JvmStatic
    fun parseWithTree(
        rawText: String,
        expenseCategories: List<String>,
        incomeCategories: List<String>,
        expenseSubs: Map<String, List<String>>,
        incomeSubs: Map<String, List<String>>,
    ): List<TransactionDraft> = parseInternal(rawText, expenseCategories, incomeCategories, expenseSubs, incomeSubs)

    private fun parseInternal(
        rawText: String,
        expenseCategories: List<String>,
        incomeCategories: List<String>,
        expenseSubs: Map<String, List<String>>,
        incomeSubs: Map<String, List<String>>,
    ): List<TransactionDraft> {
        val text = normalize(rawText)
        if (text.isBlank()) return emptyList()
        val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (!hasBillSignal(text, lines)) return emptyList()

        val income = isIncome(text)
        // 群收款详情页优先取主状态「已支付/待支付」金额，避免把群收款总额「共¥240」当成本人支付金额。
        val amountPick = findGroupPaymentAmount(text)
            ?: findAmount(text, preferIncome = income) ?: return emptyList()
        if (amountPick.first <= 0.0) return emptyList()

        val type = if (income) 1 else 0
        val merchant = findMerchant(text, amountPick.third)
        val signalText = RecognitionRulePack.buildCategorySignalText(text)
        val classificationText = listOf(merchant, signalText)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        // 本地规则总库层 1：同时校验原始文本（保留「实付」与硬屏蔽词）与清洗分类文本，避免截断绕过。
        if (LocalAutoTrackRulePack.matchBlockWord(text) != null
                || LocalAutoTrackRulePack.matchBlockWord(classificationText) != null) return emptyList()
        val foundDate = findDate(text)
        val date = foundDate ?: System.currentTimeMillis()

        // 第零层硬规则（活期收益 / 内部转账 / 信用卡还款 / 退款冲正 / 特殊往来）：
        // 与短信通道一致，先于分类规则截胡，且不计入收支与预算。
        val hardFlow = DecisionEngine.matchHardFlow(null, type, classificationText)
        if (hardFlow != null) {
            val flowDraft = TransactionDraft()
            flowDraft.type = hardFlow.type
            flowDraft.amount = Math.round(amountPick.first * 100.0) / 100.0
            flowDraft.category = hardFlow.category ?: ""
            flowDraft.subCategory = hardFlow.subCategory ?: ""
            flowDraft.note = merchant.ifBlank {
                flowDraft.category.ifBlank { if (type == 1) "截图收款" else "截图消费" }
            }
            flowDraft.merchant = merchant
            flowDraft.summary = flowDraft.note
            flowDraft.dateExplicit = foundDate != null
            flowDraft.confidence = hardFlow.confidence
            flowDraft.classificationReason = hardFlow.decisionSource ?: "本地资金流转规则"
            flowDraft.date = date
            flowDraft.assetId = 0
            flowDraft.currencySymbol = "¥"
            flowDraft.isTransfer = false
            flowDraft.excludeFromStats = hardFlow.excludeFromStats
            flowDraft.excludeFromBudget = hardFlow.excludeFromBudget
            flowDraft.specialTag = hardFlow.specialTag ?: ""
            return listOf(flowDraft)
        }

        val choice = classify(
            classificationText,
            text,
            type,
            if (type == 1) incomeCategories else expenseCategories,
            if (type == 1) incomeSubs else expenseSubs,
        )

        val draft = TransactionDraft()
        draft.type = type
        draft.amount = Math.round(amountPick.first * 100.0) / 100.0
        draft.category = choice.first
        draft.subCategory = choice.second
        draft.note = merchant.ifBlank { if (type == 1) "截图收款" else "截图消费" }
        draft.merchant = merchant
        draft.summary = draft.note
        draft.dateExplicit = foundDate != null
        val fallback = DecisionEngine.chooseFallbackCategory(
            type,
            LinkedHashMap<String, List<String>>().apply {
                for (category in if (type == 1) incomeCategories else expenseCategories) {
                    if (category.isNotBlank() && category != "自定义") {
                        put(category, if (type == 1) (incomeSubs[category] ?: emptyList()) else (expenseSubs[category] ?: emptyList()))
                    }
                }
            },
        )
        draft.categoryFallback = fallback != null && fallback.isNotEmpty() && draft.category == fallback[0]
        draft.confidence = if (draft.categoryFallback) 0.35 else 0.80
        draft.classificationReason = if (draft.categoryFallback) "仅命中本地兜底分类" else "本地离线规则"
        draft.date = date
        draft.assetId = 0
        draft.currencySymbol = "¥"
        draft.isTransfer = false
        return listOf(draft)
    }

    private fun normalize(raw: String): String {
        return raw.replace('\r', '\n')
            .replace('￥', '¥')
            .replace("计入收古", "计入收支")
            .replace('，', ',')
            .replace('：', ':')
            .replace('（', '(')
            .replace('）', ')')
            .replace('\u00A0', ' ')
            .replace(multiSpaceRegex, " ")
            .replace(multiNewlineRegex, "\n")
            .trim()
    }

    private fun hasBillSignal(text: String, lines: List<String>): Boolean {
        if (currencySignalRegex.containsMatchIn(text)) return true
        if (UnifiedPipelinePrefilter.shouldSubmitParse(null, text, lines, lines)) return true
        if (BillVocabulary.containsAny(text, BillVocabulary.DIRECTION_WORDS)) return true
        return offlineBillContextKeywords.any { text.contains(it) }
    }

    private fun hasAdjacentNonAmountUnit(lines: List<String>, index: Int): Boolean {
        val prevLine = lines.subList(0, index).lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (nonAmountUnitRegex.containsMatchIn(prevLine)) return true
        var nextIndex = index + 1
        while (nextIndex < lines.size && lines[nextIndex].isBlank()) nextIndex++
        if (nextIndex >= lines.size) return false
        val nextLine = lines[nextIndex].trim()
        if (nonAmountUnitRegex.containsMatchIn(nextLine)) return true
        // 处理 OCR 将「Download/MB/s」拆成「Download/」+「MB/s」两行的场景。
        if (nextLine.endsWith("/")) {
            var next2Index = nextIndex + 1
            while (next2Index < lines.size && lines[next2Index].isBlank()) next2Index++
            if (next2Index < lines.size && nonAmountUnitRegex.containsMatchIn(lines[next2Index].trim())) {
                return true
            }
        }
        return false
    }

    private fun isIncome(text: String): Boolean {
        // 强收支方向词集中在 RecognitionRulePack：先剔除整行 UI 噪声（截图里的「我的消费图鉴」含「消费」、
        // 「计入收支」含「收支」），再做判定，避免把收入误判为支出。
        if (RecognitionRulePack.looksLikeStrongIncome(text)) return true
        // 支付宝等详情页顶部直接显示带正号的金额行（如「+0.02」），无其它收入短语时也能判为收入。
        return text.split('\n').any { explicitPositiveAmountLineRegex.matches(it.trim()) }
    }

    private fun findGroupPaymentAmount(text: String): Triple<Double, String, Int>? {
        if (!text.contains("群收款")) return null
        text.split('\n').forEachIndexed { index, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachIndexed
            val match = groupPaymentStatusAmountRegex.find(line) ?: return@forEachIndexed
            val amount = parseAmount(match.groupValues[1]) ?: return@forEachIndexed
            return Triple(amount, line, index)
        }
        return null
    }

    /**
     * @return Triple(金额, 命中的行, 行索引)
     */
    private fun findAmount(text: String, preferIncome: Boolean): Triple<Double, String, Int>? {
        val lines = text.split('\n')
        var bestScore = Int.MIN_VALUE
        var best: Triple<Double, String, Int>? = null
        var bestLineScore = Int.MIN_VALUE
        var bestLine: Pair<Double, Int>? = null

        lines.forEachIndexed { index, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachIndexed
            val hasCurrency = line.contains('¥')
            if (!hasCurrency && !line.any { it.isDigit() }) return@forEachIndexed

            val looksLikeDate = dateTimeRegex.any { it.containsMatchIn(line) }
            // 钱迹同类单据允许“已支付/支出/收入 35.00”不带货币符号；只作为金额行标签，不改变收支方向判定。
            val hasAmountLabel = expenseKeywords.any { line.contains(it) } ||
                RecognitionRulePack.containsStrongDirectionKeyword(line)
            if (looksLikeDate && !hasAmountLabel) return@forEachIndexed
            // 过滤订单号、手机号、卡号等长数字。
            val compact = line.filterNot { it.isWhitespace() }
            if (!hasCurrency && !hasAmountLabel && longDigitsRegex.containsMatchIn(compact)) return@forEachIndexed

            val candidates = mutableListOf<Pair<Double, Int>>()
            amountRegex.findAll(line).forEach { match ->
                val number = match.groupValues[1].ifBlank { match.groupValues[2] }
                parseAmount(number)?.let { candidates += it to match.range.first }
            }
            if (candidates.isEmpty() && hasAmountLabel) {
                plainNumberRegex.findAll(line).forEach { match ->
                    // 跳过时间 12:30、日期 2026-01 / 2027年 以及无货币/小数点的纯 12306。
                    val rawNum = match.groupValues[1]
                    val before = line.substring(0, match.range.first).takeLast(1)
                    val after = line.substring(match.range.last + 1).take(1)
                    val afterTrimmed = line.substring(match.range.last + 1).trimStart().take(1)
                    if (before == ":" || after == ":" || before == "-" || after == "-" || before == "/" || after == "/") return@forEach
                    if (afterTrimmed == "年" || afterTrimmed == "月" || afterTrimmed == "日" || afterTrimmed == "号") return@forEach
                    if (rawNum == "12306") return@forEach
                    parseAmount(rawNum)?.let { candidates += it to match.range.first }
                }
            }
            val prevLine = lines.subList(0, index).lastOrNull { it.isNotBlank() }?.trim()?.trimEnd(':', '：').orEmpty()
            if (candidates.isEmpty()) {
                // OCR 经常把 ¥ 识别成 "-" 或直接漏掉；同时金额常被单独拆成一行。
                // 仅当整行除了金额与货币符号外没有别的文字，且至少带货币符号/元/正负号/小数点之一时，
                // 才把它当作金额候选，避免把「12306」等纯无符号整数误识为金额。
                val hasCurrencyMarker = line.contains('¥') || line.contains('￥')
                    || line.contains("RMB", ignoreCase = true) || line.contains("CNY", ignoreCase = true)
                    || line.contains('元')
                val prevIsAmountLabel = expenseKeywords.any { prevLine.contains(it) } ||
                    RecognitionRulePack.containsStrongDirectionKeyword(prevLine)
                val compactAmount = line.replace("¥", "").replace("￥", "")
                    .replace("RMB", "", ignoreCase = true).replace("CNY", "", ignoreCase = true)
                    .replace("元", "").replace(" ", "").replace("，", ",")
                val hasSign = compactAmount.startsWith('+')
                    || compactAmount.startsWith('-')
                    || compactAmount.startsWith('−')
                val hasDecimal = compactAmount.contains('.')
                val skipForNonAmountUnit = !hasCurrencyMarker && !hasAmountLabel && !prevIsAmountLabel &&
                    hasAdjacentNonAmountUnit(lines, index)
                if (!skipForNonAmountUnit &&
                    (hasCurrencyMarker || hasSign || hasDecimal) &&
                    compactAmount.length in 1..16 &&
                    Regex("""^[+\-−]?(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\.[0-9]{1,2})?$""").matches(compactAmount)
                ) {
                    parseAmount(compactAmount)?.let { candidates += it to 0 }
                }
            }
            if (candidates.isEmpty()) return@forEachIndexed

            var lineScore = 0
            // OCR 会把「支付方式」标签和右侧卡信息拆成上下两行，卡信息行末尾可能黏着「付款¥1.45」，
            // 该内嵌金额不是订单金额，重罚让独立的主金额（如「-4.45」）胜出；无其它候选时仍兜底可用。
            val compactLine = line.trimStart()
            val paymentMethodLabels = listOf("支付方式", "付款方式", "收款方式", "交易方式", "支付工具", "付款卡", "收款账户")
            val isPaymentMethodAmount = paymentMethodLabels.any { compactLine.startsWith(it) } ||
                prevLine in paymentMethodLabels
            if (isPaymentMethodAmount && !compactLine.contains("实付") && !compactLine.contains("支付金额")) {
                lineScore -= 400
            }
            if (expenseKeywords.any { line.contains(it) }) lineScore += 130
            if (hasCurrency) lineScore += 45
            if (line.contains("成功")) lineScore += 12
            if (line.contains("实付") || line.contains("合计") || line.contains("支付金额") || line.contains("提现金额")) lineScore += 45
            // OCR 会把「原价」「优惠」标签和右侧金额拆成上下两行；只看当前行会漏掉上一行的干扰语义。
            val prevIsNoiseLabel = amountNoiseKeywords.any { prevLine == it }
            if (amountNoiseKeywords.any { line.contains(it) } || prevIsNoiseLabel) lineScore -= 150
            if (preferIncome && line.contains("收入") || preferIncome && line.contains("到账")) lineScore += 10

            // 优先贴合金额标签、远离“优惠/原价”等信号的那个数字。
            candidates.forEach { (amount, position) ->
                val prefix = line.substring(0, position.coerceAtMost(line.length)).takeLast(14)
                val localScore = lineScore +
                    (if (expenseKeywords.any { prefix.contains(it) }) 25 else 0) -
                    (if (amountNoiseKeywords.any { prefix.contains(it) }) 160 else 0) +
                    (if (line.substring(position).contains("元")) 8 else 0)
                val total = localScore + amountPrecisionBonus(amount)
                if (total > bestScore) {
                    bestScore = total
                    best = Triple(amount, line, index)
                }
                if (lineScore > bestLineScore) {
                    bestLineScore = lineScore
                    bestLine = amount to index
                }
            }
        }
        return best ?: bestLine?.let { (amount, index) -> Triple(amount, lines.getOrElse(index) { "" }, index) }
    }

    private fun amountPrecisionBonus(amount: Double): Int {
        val hasCents = abs(amount - Math.round(amount)) > 0.0001
        return (if (hasCents) 18 else 0) + (if (amount in 0.01..999999.99) 5 else 0)
    }

    private fun parseAmount(raw: String): Double? {
        val normalized = raw.replace("，", ",").trim().trimStart('+', '-', '−')
        if (!strictGroupedAmountRegex.matches(normalized)) return null
        val cleaned = normalized.replace(",", "")
        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 && it < 100_000_000.0 }
    }

    private fun findMerchant(text: String, amountLineIndex: Int): String {
        val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

        // 微信/支付宝群收款详情：优先使用「XX发起的群收款」作为商户/备注，避免把名单里的人名或
        // 「活动收款」当商户，也不把总额行当商户。
        if (text.contains("群收款")) {
            val groupPattern = groupPatternRegex
            for (line in lines) {
                val match = groupPattern.find(line) ?: continue
                val value = match.groupValues[1].trim()
                if (value.length in 3..24) return value
            }
        }

        // 四家自动记账 APK 共通的「标签 → 值」配对：支持标签和值分属两行、冒号分隔、空格分隔。
        val fromLabelPair = cleanupMerchant(LabelValueExtractor.extractMerchant(lines))
        if (fromLabelPair.isNotBlank() && !looksLikeStatus(fromLabelPair)) return fromLabelPair

        // OCR 有时会把标签与值黏在同一行且没有分隔符（如「商品说明体验金奖励发放」）。
        val attached = extractMerchantAfterAttachedLabel(lines)
        if (attached.isNotBlank()) return attached

        merchantLabels.forEach { label ->
            val pattern = Regex("""${Regex.escape(label)}(?:\s*[:：]\s*|\s+)(.+)""")
            for (line in lines) {
                val trimmedLabel = line.trim().trimEnd(':', '：')
                if (merchantLabels.any { trimmedLabel.equals(it, ignoreCase = true) }) continue
                val match = pattern.find(line) ?: continue
                val value = cleanupMerchant(match.groupValues[1])
                if (((value.isNotBlank() && !value.any { it.isDigit() }) || value.length in 2..24) && !looksLikeStatus(value)) {
                    if (value.isNotBlank() && value.length <= 36) return value
                }
            }
        }

        // OCR 有时会把「收款方全称」和商户名拆成上下两行。
        lines.forEachIndexed { index, line ->
            val labelOnly = merchantLabels.any { label ->
                line.trim().trimEnd(':', '：').equals(label, ignoreCase = true)
            }
            if (labelOnly && index + 1 < lines.size) {
                val next = cleanupMerchant(lines[index + 1])
                val nextIsFieldLabel = merchantLabels.any { next.trimEnd(':', '：').equals(it, ignoreCase = true) } ||
                    listOf("金额", "说明", "方式", "时间", "状态", "详情", "账单", "当前状态").any { next.contains(it) }
                val hasReadableName = next.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } ||
                    next.count { it.isLetter() } >= 2
                if (!nextIsFieldLabel && hasReadableName && next.length in 2..36 &&
                    !looksLikeStatus(next) && !next.contains('¥') && !next.contains('￥')
                ) {
                    return next
                }
            }
        }

        // “付款给 XXX”“向 XXX 付款”
        Regex("""(?:付款给|转账给|付款至)\s*([^\s，,。]{2,24})""").find(text)?.let {
            return cleanupMerchant(it.groupValues[1])
        }
        Regex("""向\s*([^\s，,。]{2,24})\s*(?:付款|转账)""").find(text)?.let {
            return cleanupMerchant(it.groupValues[1])
        }

        // 没有显式标签时，从标题区域选一条最像商户名的短文本。
        var bestScore = Int.MIN_VALUE
        var best = ""
        lines.forEachIndexed { index, line ->
            // 「交易币种:」「交易时间:」这类以冒号结尾的整行是字段标签，不能当商户名
            if (line.endsWith(":") || line.endsWith("：")) return@forEachIndexed
            val cleaned = cleanupMerchant(line)
            if (cleaned.length !in 2..24) return@forEachIndexed
            val bare = cleaned.trimEnd(':', '：')
            if (ignoredMerchantLines.any { bare.equals(it, ignoreCase = true) }) return@forEachIndexed
            if (merchantLabels.any { bare.equals(it, ignoreCase = true) }) return@forEachIndexed
            if (looksLikeStatus(cleaned)) return@forEachIndexed
            if (dateTimeRegex.any { it.containsMatchIn(cleaned) }) return@forEachIndexed
            if (cleaned.any { it.isDigit() } && amountRegex.containsMatchIn(cleaned)) return@forEachIndexed
            if (cleaned.any { it.isDigit() } && fourDigitsRegex.containsMatchIn(cleaned)) return@forEachIndexed
            if (cleaned.contains("¥") || cleaned.contains("￥") || cleaned.contains("账单") || cleaned.contains("支付")) return@forEachIndexed
            val cjkCount = cleaned.count { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
            if (cjkCount == 0 && !cleaned.all { it.isLetter() || it in " &.-_'·" }) return@forEachIndexed
            var score = 0
            if (index < amountLineIndex) score += 40 else score -= 20
            score -= abs(cleaned.length - 6)
            score -= index.coerceAtMost(8)
            if (cleaned.any { it.isLetter() }) score += 4
            if (listOf("店", "馆", "超市", "公司", "餐厅", "饭店", "商行", "药房", "医院", "酒店", "咖啡", "奶茶", "中心", "工作室", "商城").any { cleaned.contains(it) }) {
                score += 32
            }
            if (listOf("金额", "说明", "方式", "时间", "状态", "详情", "账单", "付款", "收款", "支付").any { cleaned.contains(it) }) {
                score -= 35
            }
            if (score > bestScore) {
                bestScore = score
                best = cleaned
            }
        }
        return best
    }

    /** 处理 OCR 把「标签+值」黏成一行且中间没有空格/冒号的情况。长标签优先。 */
    private fun extractMerchantAfterAttachedLabel(lines: List<String>): String {
        val labels = merchantLabels.sortedByDescending { it.length }
        for (line in lines) {
            if (isNonCounterpartyFieldLine(line)) continue
            for (label in labels) {
                if (!line.startsWith(label)) continue
                val rest = line.substring(label.length).trimStart(':', '：', ' ', '\u3000', '\t')
                if (rest.isEmpty() || rest == line) continue
                val value = cleanupMerchant(rest)
                if (value.length !in 2..36 || looksLikeStatus(value)) continue
                if (value.any { it.isDigit() } && amountRegex.containsMatchIn(value)) continue
                return value
            }
        }
        return ""
    }

    private fun cleanupMerchant(raw: String): String {
        val cleaned = raw.lineSequence().firstOrNull().orEmpty()
            .replace(leadingNoiseRegex, "")
            .replace(trailingNoiseRegex, "")
            .replace(trailingParenRegex, "")
            .replace(trailingDoubleSpaceRegex, "")
            .trim()
            .take(36)
        // 商品说明里的客服QQ、订单号、电话、链接等不是商户名，交给页面标题兜底。
        if (MerchantNameFilter.isNoise(cleaned)) return ""
        return cleaned
    }

    private fun looksLikeStatus(text: String): Boolean {
        // 竞品 OCR 过滤中观察到的页面按钮/营销券文案：只整行过滤，避免误删“会员商店”这类真实商户。
        if (RecognitionRulePack.isOcrUiNoise(text) || RecognitionRulePack.isPromotionalLine(text)) return true
        val statusWords = listOf(
            "成功", "失败", "处理中", "已完成", "待支付", "已关闭", "已取消", "详情", "说明",
            "时间", "方式", "状态", "订单", "编号", "账单", "优惠", "立减", "积分", "余额",
        )
        return statusWords.any { text.contains(it) }
    }

    private fun classify(
        text: String,
        rawText: String,
        type: Int,
        categories: List<String>,
        subTree: Map<String, List<String>>,
    ): Pair<String, String> {
        val valid = categories.filter { it.isNotBlank() && it != "自定义" }
        val tree = LinkedHashMap<String, List<String>>()
        for (category in valid) {
            tree[category] = subTree[category] ?: emptyList()
        }

        val shellOnly = LocalAutoTrackRulePack.isShellOnly(LocalAutoTrackRulePack.normalize(text))

        // 1. 平台已经给出的显式分类字段（如微信「账单分类 投资理财」）最可靠；
        //    平台只给一级时，允许用文本在同一一级下补全二级。
        ExplicitCategoryRules.match(rawText, type, tree)?.let {
            val refined = ExplicitCategoryRules.refineWithText(text, type, tree, it)
            return refined.category to refined.subCategory
        }

        // 1.5 本地规则总库层 4：超级平台精准拆解（美团/京东/阿里/腾讯/字节/苹果华为小米/运营商积分商城）。
        if (!shellOnly && type != 1) {
            LocalAutoTrackRulePack.matchPriority4(text, type, tree)?.let {
                val mapped = CategoryTreeMapper.map(it.type, it.category, it.subCategory, tree)
                if (mapped != null && mapped[0] in valid) return mapped[0] to mapped[1]
            }
        }

        // 1.6 本地规则总库层 5：高频撞车与跨类目消歧铁律（必须早于旧版通用品牌规则）。
        if (!shellOnly) {
            val layer5 = LocalAutoTrackRulePack.matchLayer5(
                text,
                type,
                if (type == 1) null else tree,
                if (type == 1) tree else null,
            )
            if (layer5 != null && layer5.type == type) {
                val mapped = CategoryTreeMapper.map(layer5.type, layer5.category, layer5.subCategory, tree)
                if (mapped != null && mapped[0] in valid) return mapped[0] to mapped[1]
            }
        }

        // 2. 内置品牌 / 预设同义词规则（DefaultCategoryRules 已按关键词长度降序，并校验用户启用树）。
        DefaultCategoryRules.match(text, type, tree)?.let {
            return it.category to it.subCategory
        }

        // 3. 离线解析器原有分类名命中。
        valid.sortedByDescending { it.length }.forEach { category ->
            if (category.length >= 2 && text.contains(category, ignoreCase = true)) return category to ""
        }

        // 4. 原有领域关键词（覆盖部分预设同义词未收录的生活词）。
        for ((category, keywords) in categoryKeywords) {
            if (keywords.any { text.contains(it, ignoreCase = true) }) {
                val matched = aliasCategory(category, type)
                if (matched in valid) return matched to ""
                if (category in valid) return category to ""
            }
        }

        // 5. 本地规则总库层 6（31 大生活场景）→ 层 8.1（综合平台兜底）：旧规则均未命中时使用标准分类树。
        if (!shellOnly) {
            val lower = LocalAutoTrackRulePack.matchLayer6OrFallback(
                text,
                type,
                if (type == 1) null else tree,
                if (type == 1) tree else null,
            )
            if (lower != null && lower.type == type) {
                val mapped = CategoryTreeMapper.map(lower.type, lower.category, lower.subCategory, tree)
                if (mapped != null && mapped[0] in valid) return mapped[0] to mapped[1]
            }
        }
        // 兜底必须落在用户当前启用的树内（支出优先「杂项 > 其他支出」，收入优先「其他收入/其他/补贴」）
        val fallback = DecisionEngine.chooseFallbackCategory(type, tree)
        if (fallback != null && fallback[0] in valid) return fallback[0] to fallback[1]
        val first = valid.firstOrNull() ?: if (type == 1) "其他收入" else "杂项"
        return first to ""
    }

    private fun aliasCategory(keywordCategory: String, type: Int): String {
        // 关键词表里收入类标签只用于收入，支出分类不受影响。
        return if (type == 1) keywordCategory else keywordCategory
    }

    private fun findDate(text: String): Long? {
        val now = Calendar.getInstance()
        // 1) yyyy-MM-dd HH:mm(:ss)
        dateTimeRegex[0].find(text)?.let { m ->
            return buildTime(
                m.groupValues[1].toIntOrNull(), m.groupValues[2].toIntOrNull(), m.groupValues[3].toIntOrNull(),
                m.groupValues[4].toIntOrNull() ?: 0, m.groupValues[5].toIntOrNull() ?: 0, m.groupValues[6].toIntOrNull() ?: 0,
            )
        }
        // 2) M月d日 HH:mm（使用当前年份）
        dateTimeRegex[1].find(text)?.let { m ->
            return buildTime(
                now.get(Calendar.YEAR), m.groupValues[1].toIntOrNull(), m.groupValues[2].toIntOrNull(),
                m.groupValues[3].toIntOrNull() ?: 0, m.groupValues[4].toIntOrNull() ?: 0, 0,
            )
        }
        // 3) MM-dd HH:mm（使用当前年份）
        dateTimeRegex[2].find(text)?.let { m ->
            return buildTime(
                now.get(Calendar.YEAR), m.groupValues[1].toIntOrNull(), m.groupValues[2].toIntOrNull(),
                m.groupValues[3].toIntOrNull() ?: 0, m.groupValues[4].toIntOrNull() ?: 0, 0,
            )
        }
        // 4) 仅有日期
        dateTimeRegex[3].find(text)?.let { m ->
            return buildTime(
                m.groupValues[1].toIntOrNull(), m.groupValues[2].toIntOrNull(), m.groupValues[3].toIntOrNull(),
                12, 0, 0,
            )
        }
        return null
    }

    private fun buildTime(year: Int?, month: Int?, day: Int?, hour: Int, minute: Int, second: Int): Long? {
        if (year == null || month == null || day == null) return null
        if (year !in 2000..2100 || month !in 1..12 || day !in 1..31) return null
        return try {
            val cal = Calendar.getInstance()
            cal.isLenient = false
            cal.set(year, month - 1, day, hour.coerceIn(0, 23), minute.coerceIn(0, 59), second.coerceIn(0, 59))
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }
}
