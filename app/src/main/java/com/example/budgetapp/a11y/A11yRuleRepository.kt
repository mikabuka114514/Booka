package com.example.budgetapp.a11y

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 无障碍规则集仓库：负责本地持久化、内置默认规则集、JSON 导入导出与引擎开关。
 */
object A11yRuleRepository {

    private const val PREFS_NAME = "app_prefs"
    private const val KEY_RULE_ENGINE_ENABLED = "a11y_rule_engine_enabled"
    private const val KEY_LEGACY_FALLBACK_ENABLED = "a11y_legacy_fallback_enabled"
    private const val KEY_RULES_SCHEMA_VER = "a11y_rules_builtin_ver"
    private const val CURRENT_BUILTIN_VER = 3
    private const val RULES_FILE_NAME = "a11y_rules_v1.json"

    // 金额提取正则：负向后行断言排除优惠/立减/原价等干扰金额（兼容负号与空白），支持千分位逗号
    private const val AMOUNT_REGEX_YUAN_SIGN =
        "(?<!(?:优惠|立减|已省|共省|立省|减免|抵扣|返现|原价|满减|直降|补贴|最高省|券减|红包减)[：:\\s]{0,2}[-−+]?\\s{0,1})[¥￥]\\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]{1,2})?)(?![0-9.]|,[0-9])"
    private const val AMOUNT_REGEX_DECIMAL_2 =
        "(?<!(?:优惠|立减|已省|共省|立省|减免|抵扣|返现|原价|满减|直降|补贴|最高省|券减|红包减)[：:\\s]{0,2}[-−+]?\\s{0,1}[¥￥]?\\s{0,1})(?<![0-9.,])[¥￥]?\\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)\\.[0-9]{2})(?![0-9.]|,[0-9])"
    private const val AMOUNT_REGEX_SIGNED_DECIMAL_2 =
        "(?<!(?:优惠|立减|已省|共省|立省|减免|抵扣|返现|原价|满减|直降|补贴|最高省|券减|红包减)[：:\\s]{0,2}[-−+＋]?\\s{0,1}[¥￥]?\\s{0,1})(?<![0-9.,])([-−+＋]?\\s*[¥￥]?\\s*(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)\\.[0-9]{2})(?![0-9.]|,[0-9])"
    private const val MERCHANT_REGEX_ALIPAY =
        "([\\u4e00-\\u9fa5A-Za-z0-9（）()·_-]{2,24}(?:平台商户|便利店|超市|商行|餐厅|餐饮|商店|旗舰店|专营店|专卖店|咖啡|茶饮|药房|医院|公司|中心|百货|小店))"

    @Volatile
    private var cachedRules: List<A11yRule>? = null
    @Volatile
    private var cachedEnabledPackages: Set<String> = emptySet()

    data class ImportResult(
        val success: Boolean,
        val importedCount: Int,
        val totalCount: Int,
        val message: String
    )

    @JvmStatic
    fun isRuleEngineEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_RULE_ENGINE_ENABLED, true)
    }

    @JvmStatic
    fun setRuleEngineEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_RULE_ENGINE_ENABLED, enabled)
            .apply()
    }

    /** 是否保留原有微信/支付宝硬编码逻辑作为默认兜底 */
    @JvmStatic
    fun isLegacyFallbackEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LEGACY_FALLBACK_ENABLED, true)
    }

    @JvmStatic
    fun setLegacyFallbackEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LEGACY_FALLBACK_ENABLED, enabled)
            .apply()
    }

    /**
     * 内置默认规则集（完整覆盖 20 个应用、32 个支付/账单页面，可查看、开关、复制修改、一键恢复与导出）。
     */
    @JvmStatic
    fun getDefaultBuiltInRules(): List<A11yRule> = listOf(
        // ==================== 微信 (com.tencent.mm) ====================
        A11yRule(
            id = "builtin_wechat_merchant_app_pay_success",
            name = "微信 · 商户/小程序支付成功页",
            enabled = true,
            priority = 96,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("支付成功", "商户"),
            mustNotContainTexts = listOf(
                "账单详情", "申请退款", "转入零钱通", "零钱通转入", "零钱通转出", "零钱通买入",
                "转入理财通", "理财通申购", "理财通买入", "信用卡还款", "零钱提现", "提现成功",
                "转入零钱", "零钱充值"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf(
                "已存入零钱", "已存入余额", "你已收款", "已收钱", "收款成功",
                "已全额退款", "退款成功", "已退款"
            ),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_wechat_pay_success",
            name = "微信 · 支付成功页",
            enabled = true,
            priority = 95,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "商户", "账单详情", "申请退款", "转入零钱通", "零钱通转入", "零钱通转出",
                "零钱通买入", "转入理财通", "理财通申购", "理财通买入", "信用卡还款", "零钱提现",
                "提现成功", "转入零钱", "零钱充值"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf(
                "已存入零钱", "已存入余额", "你已收款", "已收钱", "收款成功",
                "已全额退款", "退款成功", "已退款"
            ),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_wechat_payment_confirm",
            name = "微信 · 支付确认页（默认关闭防未付误触）",
            enabled = false,
            priority = 90,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("立即支付"),
            mustNotContainTexts = listOf(
                "账单详情", "支付成功", "已完成", "转入零钱通", "零钱通转入",
                "理财通申购", "信用卡还款", "零钱提现"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("已存入零钱", "你已收款", "退款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款给", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 10
        ),
        A11yRule(
            id = "builtin_wechat_bill_detail",
            name = "微信 · 账单详情页",
            enabled = true,
            priority = 88,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("账单详情", "支付时间"),
            mustNotContainTexts = listOf(
                "转入零钱通", "零钱通转入", "零钱通转出", "零钱通买入", "转入理财通",
                "理财通申购", "理财通买入", "信用卡还款", "零钱提现", "提现成功",
                "转入零钱", "零钱充值"
            ),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            incomeKeywords = listOf(
                "已存入零钱", "已收钱", "你已收款", "收款成功",
                "已全额退款", "退款成功", "已退款"
            ),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_SIGNED_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商品", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付时间", 1),
            cooldownSeconds = 10
        ),
        A11yRule(
            id = "builtin_wechat_red_packet",
            name = "微信 · 红包领取页（收入）",
            enabled = true,
            priority = 87,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("已存入零钱"),
            mustNotContainTexts = listOf("零钱通转出", "零钱提现", "已全额退款", "退款成功"),
            txTypeMode = A11yRule.TX_TYPE_INCOME,
            incomeKeywords = listOf("已存入零钱"),
            amountSelector = FieldSelector(
                FieldSelector.MODE_REGEX,
                "(?<!(?:优惠|立减|已省|共省|立省|减免|抵扣|返现|原价|满减|直降|补贴)[：:\\s]{0,2}[-−+]?\\s{0,1})(?<![0-9.,])((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]{1,2})?)\\s*元"
            ),
            remarkSelector = FieldSelector(FieldSelector.MODE_REGEX, "([^\\s，,。]{1,20}的红包)"),
            assetSelector = FieldSelector(),
            cooldownSeconds = 10
        ),
        A11yRule(
            id = "builtin_wechat_transfer_pending",
            name = "微信 · 转账待对方收款页（默认关闭防未结误触）",
            enabled = false,
            priority = 86,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("待对方确认收款"),
            mustNotContainTexts = listOf("已收款", "已到账", "收款成功", "待你收款", "已退还"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("已存入零钱", "你已收款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账说明", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账时间", 1),
            cooldownSeconds = 10
        ),
        A11yRule(
            id = "builtin_wechat_transfer_received",
            name = "微信 · 转账已收款页",
            enabled = true,
            priority = 86,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("已收款", "转账时间"),
            mustNotContainTexts = listOf("待确认收款", "已退还"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            incomeKeywords = listOf("你已收款", "已存入零钱", "已收钱"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账说明", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账时间", 1),
            cooldownSeconds = 10
        ),
        A11yRule(
            id = "builtin_wechat_qr_transfer",
            name = "微信 · 二维码转账输入页（默认关闭防输入误触）",
            enabled = false,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("转账金额"),
            mustNotContainTexts = listOf("支付成功", "账单详情"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("已存入零钱", "你已收款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账给", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_wechat_merchant_transfer",
            name = "微信 · 向商家付款输入页（默认关闭防输入误触）",
            enabled = false,
            priority = 84,
            isBuiltIn = true,
            packageName = "com.tencent.mm",
            mustContainTexts = listOf("向商家付款"),
            mustNotContainTexts = listOf("支付成功", "账单详情"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("已存入零钱", "你已收款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "向商家付款", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 8
        ),

        // ==================== 支付宝 (com.eg.android.AlipayGphone) ====================
        A11yRule(
            id = "builtin_alipay_pay_success",
            name = "支付宝 · 支付成功页",
            enabled = true,
            priority = 95,
            isBuiltIn = true,
            packageName = "com.eg.android.AlipayGphone",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "账单详情", "转入余额宝", "余额宝转入", "余额宝转出", "转入余利宝", "余利宝转入",
                "买入理财", "理财申购", "基金申购", "买入基金", "定投成功", "信用卡还款",
                "花呗还款", "借呗还款", "余额提现", "提现成功", "余额充值", "转入余额"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("已存入余额", "收款成功", "退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_REGEX, MERCHANT_REGEX_ALIPAY),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_alipay_transfer_detail",
            name = "支付宝 · 个人转账账单详情页",
            enabled = true,
            priority = 92,
            isBuiltIn = true,
            packageName = "com.eg.android.AlipayGphone",
            mustContainTexts = listOf("账单详情", "转账备注"),
            mustNotContainTexts = listOf(
                "转入余额宝", "余额宝转入", "余额宝转出", "转入余利宝", "余利宝转入",
                "信用卡还款", "花呗还款", "借呗还款", "余额提现", "提现成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            incomeKeywords = listOf(
                "已存入余额", "你已收款", "收款成功", "已收钱", "退款成功", "已全额退款"
            ),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_SIGNED_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "转账备注", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "创建时间", 1),
            cooldownSeconds = 10
        ),
        A11yRule(
            id = "builtin_alipay_bill_detail",
            name = "支付宝 · 账单详情/免密支付页",
            enabled = true,
            priority = 88,
            isBuiltIn = true,
            packageName = "com.eg.android.AlipayGphone",
            mustContainTexts = listOf("账单详情", "创建时间"),
            mustNotContainTexts = listOf(
                "待付款", "付款中", "正在付款", "转入余额宝", "余额宝转入", "余额宝转出",
                "转入余利宝", "余利宝转入", "买入理财", "理财申购", "基金申购", "买入基金",
                "定投成功", "信用卡还款", "花呗还款", "借呗还款", "余额提现", "提现成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            incomeKeywords = listOf(
                "已存入余额", "你已收款", "收款成功", "已收钱", "退款成功", "已全额退款", "已退款"
            ),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_SIGNED_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_REGEX, MERCHANT_REGEX_ALIPAY),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "创建时间", 1),
            cooldownSeconds = 10
        ),

        // ==================== 淘宝 / 饿了么 / 滴滴 / 12306 ====================
        A11yRule(
            id = "builtin_taobao_pay_success",
            name = "淘宝 · 支付成功页",
            enabled = true,
            priority = 86,
            isBuiltIn = true,
            packageName = "com.taobao.taobao",
            mustContainTexts = listOf("支付成功", "查看订单"),
            mustNotContainTexts = listOf(
                "待付款", "订单详情", "申请退款", "退款成功", "交易关闭",
                "人工客服", "发送消息", "按住说话", "余额宝转入", "花呗还款"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_eleme_pay_success",
            name = "饿了么 · 支付成功页",
            enabled = true,
            priority = 86,
            isBuiltIn = true,
            packageName = "me.ele",
            mustContainTexts = listOf("支付成功"),
            mustNotContainTexts = listOf(
                "待支付", "去支付", "订单详情", "申请退款", "退款成功",
                "订单已取消", "人工客服", "发送消息", "按住说话"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_didi_pay_success",
            name = "滴滴出行 · 支付成功页",
            enabled = true,
            priority = 86,
            isBuiltIn = true,
            packageName = "com.sdu.didi.psnger",
            mustContainTexts = listOf("支付成功"),
            mustNotContainTexts = listOf(
                "待支付", "立即支付", "确认支付", "已取消", "退款成功",
                "人工客服", "发送消息", "历史行程", "余额充值"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(
                FieldSelector.MODE_REGEX,
                "(?<!(?:优惠|立减|已省|共省|立省|减免|抵扣|返现|原价|满减|直降|补贴|最高省|券减|红包减)[：:\\s]{0,2}[-−+]?\\s{0,1}[¥￥]?\\s{0,1})(?<![0-9.,])(?:[¥￥]\\s*|(?=(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]{1,2})?\\s*元))((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]{1,2})?)"
            ),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_12306_pay_success",
            name = "铁路12306 · 支付成功页",
            enabled = true,
            priority = 86,
            isBuiltIn = true,
            packageName = "com.MobileTicket",
            mustContainTexts = listOf("支付成功", "订单号"),
            mustNotContainTexts = listOf("待支付", "立即支付", "退票成功", "已退票", "取消订单", "订单详情"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退票成功", "退款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(FieldSelector.MODE_REGEX, "([GDCZTKY][0-9]{1,4})"),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 10
        ),

        // ==================== 拼多多 (com.xunmeng.pinduoduo) ====================
        A11yRule(
            id = "builtin_pdd_payment",
            name = "拼多多 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.xunmeng.pinduoduo",
            mustContainTexts = listOf("支付成功"),
            mustNotContainTexts = listOf(
                "订单编号", "订单详情", "待付款", "申请退款", "退款成功",
                "人工客服", "发送消息", "按住说话"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_pdd_order_detail",
            name = "拼多多 · 订单详情页",
            enabled = true,
            priority = 84,
            isBuiltIn = true,
            packageName = "com.xunmeng.pinduoduo",
            mustContainTexts = listOf("交易成功", "实付", "订单编号"),
            mustNotContainTexts = listOf("待付款", "拼团中", "待收货", "省钱月卡", "确认支付", "退款成功"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(
                FieldSelector.MODE_REGEX,
                "实付[：:]?[,，]?\\s*[¥￥]?\\s*((?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)(?:\\.[0-9]{1,2})?)\\s*元?"
            ),
            remarkSelector = FieldSelector(
                FieldSelector.MODE_REGEX,
                "([\\u4e00-\\u9fa5A-Za-z0-9（）()·_-]{2,24}(?:福利社|百货|旗舰店|专营店|专卖店|超市|商行|便利店))"
            ),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "下单时间", 1),
            cooldownSeconds = 10
        ),

        // ==================== 京东 (com.jingdong.app.mall) ====================
        A11yRule(
            id = "builtin_jd_pay_success",
            name = "京东 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.jingdong.app.mall",
            mustContainTexts = listOf("支付成功", "查看订单"),
            mustNotContainTexts = listOf(
                "待付款", "订单详情", "申请售后", "退款成功", "人工客服", "发送消息",
                "按住说话", "白条还款", "金条还款", "小金库转入", "转入小金库"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 8
        ),

        // ==================== 抖音 & 抖省省 & 美团 ====================
        A11yRule(
            id = "builtin_douyin_payment",
            name = "抖音 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.ss.android.ugc.aweme",
            mustContainTexts = listOf("支付成功"),
            mustNotContainTexts = listOf(
                "待支付", "订单详情", "申请退款", "退款成功", "人工客服", "发送消息",
                "按住说话", "月付还款", "零钱提现", "提现成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_doushengsheng_payment",
            name = "抖省省 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.ss.android.ugc.lifeservices",
            mustContainTexts = listOf("支付成功"),
            mustNotContainTexts = listOf(
                "待支付", "订单详情", "申请退款", "退款成功", "人工客服", "发送消息", "按住说话"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款方式", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_meituan_pay_success",
            name = "美团 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.sankuai.meituan",
            mustContainTexts = listOf("支付成功"),
            mustNotContainTexts = listOf(
                "待支付", "订单详情", "申请退款", "退款成功", "人工客服", "发送消息",
                "按住说话", "月付还款", "余额提现", "提现成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "支付方式", 1),
            cooldownSeconds = 8
        ),

        // ==================== 通义千问 (com.aliyun.tongyi) ====================
        A11yRule(
            id = "builtin_qwen_payment_confirm",
            name = "通义千问 · 确认付款页（默认关闭防未付误触）",
            enabled = false,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.aliyun.tongyi",
            mustContainTexts = listOf("确认付款"),
            mustNotContainTexts = listOf("支付成功", "付款成功", "交易成功"),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_YUAN_SIGN),
            remarkSelector = FieldSelector(),
            cooldownSeconds = 10
        ),

        // ==================== 云闪付 (com.unionpay) ====================
        A11yRule(
            id = "builtin_unionpay_pay_success",
            name = "云闪付 · 付款成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.unionpay",
            mustContainTexts = listOf("付款成功"),
            mustNotContainTexts = listOf(
                "账单详情", "信用卡还款", "还款成功", "转账成功", "理财申购",
                "买入理财", "基金申购", "买入基金", "提现成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("收款成功", "退款成功", "已全额退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款卡", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_unionpay_bill_detail",
            name = "云闪付 · 账单详情页",
            enabled = true,
            priority = 84,
            isBuiltIn = true,
            packageName = "com.unionpay",
            mustContainTexts = listOf("交易时间", "商户名称"),
            mustNotContainTexts = listOf("信用卡还款", "理财申购", "买入理财", "基金申购", "买入基金", "提现成功"),
            txTypeMode = A11yRule.TX_TYPE_AUTO,
            incomeKeywords = listOf("收款成功", "退款成功", "已全额退款", "已退款"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_SIGNED_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款卡", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 10
        ),

        // ==================== 主流银行 App 支付成功页 ====================
        A11yRule(
            id = "builtin_cmb_pay_success",
            name = "招商银行 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "cmb.pb",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "转账成功", "收款人", "理财申购", "买入理财", "基金申购", "买入基金",
                "朝朝宝转入", "转入朝朝宝", "信用卡还款", "还款成功", "收支明细", "明细详情",
                "提现成功", "个人购汇", "购汇成功", "结汇成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "收款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款账户", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_icbc_pay_success",
            name = "工商银行 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.icbc",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "转账成功", "汇款成功", "收款人", "理财申购", "买入理财", "基金申购", "买入基金",
                "存款存入", "定期存款存入", "信用卡还款", "还款成功", "收支明细", "明细详情",
                "交易明细", "提现成功", "个人购汇", "购汇成功", "结汇成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "收款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款卡", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_ccb_pay_success",
            name = "建设银行 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.chinamworld.main",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "转账成功", "收款人", "理财申购", "买入理财", "基金申购", "买入基金",
                "龙钱宝转入", "转入龙钱宝", "存款存入", "定期存款存入", "信用卡还款", "还款成功",
                "收支明细", "明细详情", "交易明细", "提现成功", "个人购汇", "购汇成功", "结汇成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "收款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款账户", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_abc_pay_success",
            name = "农业银行 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.android.bankabc",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "转账成功", "收款人", "理财申购", "买入理财", "基金申购", "买入基金",
                "存款存入", "定期存款存入", "信用卡还款", "还款成功", "收支明细", "明细详情",
                "交易明细", "提现成功", "个人购汇", "购汇成功", "结汇成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "收款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款账户", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_boc_pay_success",
            name = "中国银行 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.chinamworld.bocmbci",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "转账成功", "收款人", "理财申购", "买入理财", "基金申购", "买入基金",
                "存款存入", "定期存款存入", "信用卡还款", "还款成功", "收支明细", "明细详情",
                "交易明细", "提现成功", "个人购汇", "购汇成功", "结汇成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "收款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款账户", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_bocom_pay_success",
            name = "交通银行 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.bankcomm.Bankcomm",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "转账成功", "收款人", "理财申购", "买入理财", "基金申购", "买入基金",
                "活期富转入", "转入活期富", "信用卡还款", "还款成功", "收支明细", "明细详情",
                "交易明细", "提现成功", "个人购汇", "购汇成功", "结汇成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "收款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款卡", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        ),
        A11yRule(
            id = "builtin_psbc_pay_success",
            name = "邮储银行 · 支付成功页",
            enabled = true,
            priority = 85,
            isBuiltIn = true,
            packageName = "com.yitong.mbank.psbc",
            mustContainTexts = listOf("支付成功", "完成"),
            mustNotContainTexts = listOf(
                "转账成功", "收款人", "理财申购", "买入理财", "基金申购", "买入基金",
                "邮益宝转入", "转入邮益宝", "信用卡还款", "还款成功", "收支明细", "明细详情",
                "交易明细", "提现成功", "个人购汇", "购汇成功", "结汇成功"
            ),
            txTypeMode = A11yRule.TX_TYPE_EXPENSE,
            incomeKeywords = listOf("退款成功", "收款成功"),
            amountSelector = FieldSelector(FieldSelector.MODE_REGEX, AMOUNT_REGEX_DECIMAL_2),
            remarkSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "商户名称", 1),
            assetSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "付款账号", 1),
            timeSelector = FieldSelector(FieldSelector.MODE_ANCHOR_NEXT, "交易时间", 1),
            cooldownSeconds = 8
        )
    )

    @JvmStatic
    fun hasEnabledRuleForPackage(context: Context, packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (cachedRules == null) {
            loadRules(context)
        }
        return packageName in cachedEnabledPackages
    }

    @JvmStatic
    @Synchronized
    fun loadRules(context: Context): List<A11yRule> {
        cachedRules?.let { return it }
        val appCtx = context.applicationContext
        val file = File(appCtx.filesDir, RULES_FILE_NAME)
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!file.exists()) {
            val defaults = getDefaultBuiltInRules()
            saveRulesInternal(appCtx, defaults)
            prefs.edit().putInt(KEY_RULES_SCHEMA_VER, CURRENT_BUILTIN_VER).apply()
            return defaults
        }
        return try {
            val raw = file.readText(Charsets.UTF_8)
            val parsed = A11yRuleSet.fromJsonString(raw)?.rules
            if (parsed != null) {
                val savedVer = prefs.getInt(KEY_RULES_SCHEMA_VER, 1)
                if (savedVer < CURRENT_BUILTIN_VER) {
                    // 增量补全新增的内置默认规则，不覆盖用户自定义规则
                    val existingIds = parsed.map { it.id }.toSet()
                    val merged = parsed.toMutableList()
                    for (def in getDefaultBuiltInRules()) {
                        if (def.id !in existingIds) {
                            merged.add(def)
                        }
                    }
                    saveRulesInternal(appCtx, merged)
                    prefs.edit().putInt(KEY_RULES_SCHEMA_VER, CURRENT_BUILTIN_VER).apply()
                    merged
                } else {
                    updateCache(parsed)
                    parsed
                }
            } else {
                val defaults = getDefaultBuiltInRules()
                updateCache(defaults)
                defaults
            }
        } catch (_: Throwable) {
            val defaults = getDefaultBuiltInRules()
            updateCache(defaults)
            defaults
        }
    }

    @JvmStatic
    @Synchronized
    fun saveRules(context: Context, rules: List<A11yRule>) {
        saveRulesInternal(context.applicationContext, rules)
    }

    @JvmStatic
    @Synchronized
    fun upsertRule(context: Context, rule: A11yRule): List<A11yRule> {
        val current = loadRules(context).toMutableList()
        val idx = current.indexOfFirst { it.id == rule.id }
        if (idx >= 0) {
            current[idx] = rule
        } else {
            current.add(0, rule)
        }
        saveRulesInternal(context.applicationContext, current)
        return current
    }

    @JvmStatic
    @Synchronized
    fun deleteRule(context: Context, ruleId: String): List<A11yRule> {
        val updated = loadRules(context).filterNot { it.id == ruleId }
        saveRulesInternal(context.applicationContext, updated)
        return updated
    }

    /**
     * 从热更新规则包 JSON（若包含 `a11yRules` 数组）按 ID 增量覆盖内置规则的提取配置：
     * - 已有内置规则：更新正则、筛选词、选择器、类型模式与优先级，但**保留用户原有的 `enabled` 开关**；
     * - 缺失且标记 `isBuiltIn = true` 的规则：作为新内置规则追加；
     * - 用户自定义规则（`isBuiltIn == false`）：绝不覆盖、绝不删除。
     */
    /** 纯内存合并：用于单测直接验证“只覆盖内置提取配置、保留用户自定义规则与开关”。 */
    internal fun mergeBuiltInOverlay(
        existingRules: List<A11yRule>,
        root: JSONObject
    ): Pair<List<A11yRule>, Int> {
        val arr = root.optJSONArray("a11yRules") ?: return existingRules to 0
        if (arr.length() == 0) return existingRules to 0
        val current = existingRules.toMutableList()
        var updatedCount = 0
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val incoming = try {
                A11yRule.fromJson(obj)
            } catch (_: Throwable) {
                continue
            }
            if (incoming.id.isBlank() || incoming.packageName.isBlank()) continue
            val idx = current.indexOfFirst { it.id == incoming.id }
            if (idx >= 0) {
                val existing = current[idx]
                if (!existing.isBuiltIn) continue
                current[idx] = incoming.copy(
                    isBuiltIn = true,
                    enabled = existing.enabled
                )
                updatedCount++
            } else if (incoming.isBuiltIn) {
                current.add(incoming)
                updatedCount++
            }
        }
        return current to updatedCount
    }

    @JvmStatic
    @Synchronized
    fun applyBuiltInOverlayFromJson(context: Context, root: JSONObject): Int {
        val (merged, updatedCount) = mergeBuiltInOverlay(loadRules(context), root)
        if (updatedCount > 0) {
            saveRulesInternal(context.applicationContext, merged)
        }
        return updatedCount
    }

    /**
     * 纯内存恢复内置规则：用于「恢复纯内置」时撤回远端 `a11yRules` 热更新覆盖：
     * - 仅移除 `id` 明确出现在 `remoteOverlayIds` 且不在默认内置列表中的规则；
     * - 即使某条自定义规则被误标 `isBuiltIn = true`（且不在远端覆盖包中），也不会被误删；
     * - 默认内置规则恢复提取配置，保留用户原有 `enabled` 开关。
     */
    internal fun restoreBuiltInsToDefaults(
        existingRules: List<A11yRule>,
        remoteOverlayIds: Set<String> = emptySet()
    ): List<A11yRule> {
        val defaultMap = LinkedHashMap<String, A11yRule>()
        for (def in getDefaultBuiltInRules()) {
            defaultMap[def.id] = def
        }
        val restored = ArrayList<A11yRule>(existingRules.size)
        for (rule in existingRules) {
            if (!rule.isBuiltIn) {
                restored.add(rule)
                continue
            }
            val def = defaultMap[rule.id]
            if (def != null) {
                restored.add(def.copy(enabled = rule.enabled))
            } else if (rule.id !in remoteOverlayIds) {
                // 非默认 ID 但不在远端覆盖包中（例如被误标 isBuiltIn=true 的自定义规则）：保守保留
                restored.add(rule)
            }
        }
        return restored
    }

    @JvmStatic
    @Synchronized
    @JvmOverloads
    fun restoreBuiltInsToDefaults(
        context: Context,
        remoteOverlayIds: Set<String> = emptySet()
    ): List<A11yRule> {
        val restored = restoreBuiltInsToDefaults(loadRules(context), remoteOverlayIds)
        saveRulesInternal(context.applicationContext, restored)
        return restored
    }

    /** 供单测/内部复用：直接以指定 filesDir 读写规则文件并刷新内存缓存。 */
    internal fun saveRulesToDir(filesDir: File, rules: List<A11yRule>) {
        updateCache(rules)
        val file = File(filesDir, RULES_FILE_NAME)
        val json = A11yRuleSet(
            name = "布卡记账无障碍规则集",
            version = 1,
            updatedAt = System.currentTimeMillis(),
            rules = rules
        ).toJsonString(pretty = false)
        file.writeText(json, Charsets.UTF_8)
    }

    internal fun restoreBuiltInsInDir(
        filesDir: File,
        remoteOverlayIds: Set<String> = emptySet()
    ): List<A11yRule> {
        val file = File(filesDir, RULES_FILE_NAME)
        val current = if (file.exists()) {
            A11yRuleSet.fromJsonString(file.readText(Charsets.UTF_8))?.rules ?: getDefaultBuiltInRules()
        } else {
            getDefaultBuiltInRules()
        }
        val restored = restoreBuiltInsToDefaults(current, remoteOverlayIds)
        saveRulesToDir(filesDir, restored)
        return restored
    }

    internal fun readCachedRulesForTest(): List<A11yRule>? = cachedRules

    @JvmStatic
    @Synchronized
    fun resetToDefaults(context: Context): List<A11yRule> {
        val defaults = getDefaultBuiltInRules()
        saveRulesInternal(context.applicationContext, defaults)
        return defaults
    }

    @JvmStatic
    fun exportRuleSetJson(context: Context): String {
        val rules = loadRules(context)
        return A11yRuleSet(
            name = "布卡记账无障碍规则集",
            version = 1,
            author = "布卡记账用户",
            updatedAt = System.currentTimeMillis(),
            rules = rules
        ).toJsonString(pretty = true)
    }

    @JvmStatic
    @Synchronized
    fun importRuleSetJson(context: Context, jsonText: String, merge: Boolean): ImportResult {
        val parsed = A11yRuleSet.fromJsonString(jsonText)
            ?: return ImportResult(false, 0, loadRules(context).size, "规则集 JSON 格式无效")
        if (parsed.rules.isEmpty()) {
            return ImportResult(false, 0, loadRules(context).size, "规则集中没有任何有效规则")
        }
        val finalList = if (merge) {
            val map = LinkedHashMap<String, A11yRule>()
            for (r in loadRules(context)) map[r.id] = r
            for (r in parsed.rules) map[r.id] = r
            map.values.toList()
        } else {
            parsed.rules
        }
        saveRulesInternal(context.applicationContext, finalList)
        return ImportResult(
            success = true,
            importedCount = parsed.rules.size,
            totalCount = finalList.size,
            message = if (merge) "已合并导入 ${parsed.rules.size} 条规则" else "已覆盖导入 ${parsed.rules.size} 条规则"
        )
    }

    private fun updateCache(rules: List<A11yRule>) {
        cachedRules = rules
        cachedEnabledPackages = rules.filter { it.enabled && it.packageName.isNotBlank() }
            .map { it.packageName }
            .toSet()
    }

    private fun saveRulesInternal(appCtx: Context, rules: List<A11yRule>) {
        updateCache(rules)
        try {
            val file = File(appCtx.filesDir, RULES_FILE_NAME)
            val json = A11yRuleSet(
                name = "布卡记账无障碍规则集",
                version = 1,
                updatedAt = System.currentTimeMillis(),
                rules = rules
            ).toJsonString(pretty = false)
            file.writeText(json, Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }
}

/**
 * 持久化最近 20 条无障碍节点树快照，与「日志」页深度集成（供一键建规则与沙盒试跑）。
 */
object A11ySnapshotStore {
    private const val SNAPSHOT_FILE = "a11y_node_snapshots_v1.json"
    private const val MAX_SNAPSHOTS = 20

    @Volatile
    private var cache: MutableList<A11yNodeSnapshot>? = null

    @JvmStatic
    @Synchronized
    fun loadSnapshots(context: Context): List<A11yNodeSnapshot> {
        cache?.let { return it.toList() }
        val file = File(context.applicationContext.cacheDir, SNAPSHOT_FILE)
        val list = ArrayList<A11yNodeSnapshot>()
        if (file.exists()) {
            try {
                val arr = JSONArray(file.readText(Charsets.UTF_8))
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list.add(A11yNodeSnapshot.fromJson(it)) }
                }
            } catch (_: Throwable) {
            }
        }
        cache = list
        return list.toList()
    }

    @JvmStatic
    @Synchronized
    fun saveSnapshot(context: Context, snapshot: A11yNodeSnapshot) {
        if (snapshot.nodes.isEmpty()) return
        val list = loadSnapshots(context).toMutableList()
        // 若与最新一条包名、Activity 和节点数完全一致且间隔 < 2.5s，去重覆盖
        val latest = list.firstOrNull()
        if (latest != null &&
            latest.packageName == snapshot.packageName &&
            latest.activityName == snapshot.activityName &&
            latest.nodes.size == snapshot.nodes.size &&
            (snapshot.timestamp - latest.timestamp) < 2500L
        ) {
            list[0] = snapshot
        } else {
            list.add(0, snapshot)
        }
        while (list.size > MAX_SNAPSHOTS) {
            list.removeAt(list.lastIndex)
        }
        cache = list
        persist(context.applicationContext, list)
    }

    @JvmStatic
    @Synchronized
    fun getById(context: Context, id: String?): A11yNodeSnapshot? {
        if (id.isNullOrBlank()) return null
        return loadSnapshots(context).firstOrNull { it.id == id }
    }

    @JvmStatic
    @Synchronized
    fun clearAll(context: Context) {
        cache = mutableListOf()
        try {
            File(context.applicationContext.cacheDir, SNAPSHOT_FILE).delete()
        } catch (_: Throwable) {
        }
    }

    private fun persist(appCtx: Context, list: List<A11yNodeSnapshot>) {
        try {
            val arr = JSONArray()
            for (s in list) arr.put(s.toJson())
            File(appCtx.cacheDir, SNAPSHOT_FILE).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }
}
