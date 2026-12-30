package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 淘宝 / 天猫订单详情页解析器单元测试（纯 JVM，使用脱敏合成数据）。
 */
public class TaobaoOrderDetailParserTest {

    @Test
    public void parse_signedWaitingConfirmReceipt() {
        List<String> lines = Arrays.asList(
                "已签收,待确认收货",
                "还剩7天21小时自动确认",
                "已签收 示例校区示例宿舍楼",
                "测试用户 86-138****0001",
                "查看隐私号 >",
                "知心旅途",
                "88VIP好评率97%",
                "进店逛逛 >",
                "明日方舟通行认证保护套PVC...",
                "¥11.8",
                "透明5片+镭射5片",
                "x1",
                "退货宝",
                "15天价保",
                "极速退款",
                "实付价 ¥6.9 价格明细 >",
                "加入购物车",
                "申请售后",
                "商品总价 共1件",
                "¥11.8",
                "平台优惠",
                "红包已抵0.2元",
                "-¥4.9",
                "实付款",
                "优惠解析 ↗",
                "共减¥4.9",
                "¥6.9",
                "明细 ^",
                "订单信息 共5项",
                "1000000000000000001",
                "复制",
                "订单保障",
                "凭据: 12月27日下单交易快照 >",
                "客服",
                "更多",
                "延长收货",
                "查看物流",
                "确认收货"
        );

        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(6.9d, result.amount, 0.001d);
        assertEquals("1000000000000000001", result.orderId);
        assertEquals("知心旅途", result.merchant);
        assertFalse(result.partialRefund);
        assertEquals("", result.refundDetail);
        assertEquals("", result.paymentMethod);
        assertEquals(0L, result.transactionTime);
    }

    @Test
    public void parse_partialRefundKeepsOriginalActualPaidAndExtractsRefundDetail() {
        List<String> lines = Arrays.asList(
                "已签收,部分退款成功",
                "还剩4天1小时自动确认",
                "已签收 示例地址",
                "测试用户 86-138****0002",
                "查看隐私号 >",
                "百知旗舰店",
                "88VIP好评率98%，客服平均16秒回复",
                "直播中 >",
                "百知水彩水粉画颜料套装24色...",
                "¥14.8",
                "24色水粉颜料【12ml】单盒",
                "x1",
                "实付价 ¥9.22 价格明细 >",
                "退款成功 微信支付渠道¥1.80，优惠¥0.20 >",
                "加入购物车",
                "申请售后",
                "商品总价 共1件",
                "¥14.8",
                "平台优惠",
                "淘金币已抵1.48元",
                "-¥5.58",
                "实付款",
                "优惠解析",
                "共减¥5.58",
                "¥9.22",
                "明细 ^",
                "订单信息 共6项",
                "1000000000000000002",
                "复制",
                "订单保障",
                "凭据: 12月24日下单交易快照 >"
        );

        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(9.22d, result.amount, 0.001d);
        assertEquals("1000000000000000002", result.orderId);
        assertEquals("百知旗舰店", result.merchant);
        assertTrue(result.partialRefund);
        assertEquals("微信支付渠道¥1.80，优惠¥0.20", result.refundDetail);
        assertEquals("微信支付", result.paymentMethodRaw);
        assertEquals("微信零钱", result.paymentMethod);
    }

    @Test
    public void parse_tradeSuccessWithShopDiscountAndRefundSubtitleNoise() {
        List<String> lines = Arrays.asList(
                "交易成功",
                "已签收 示例地址",
                "测试用户 86-138****0003",
                "淘工厂",
                "好货严选工厂",
                "88VIP好评率96%，平均2小时退款",
                "直播中 >",
                "男士纯棉平角裤",
                "¥68.6",
                "x1",
                "退货宝",
                "极速退款",
                "7天无理由退换",
                "实付价 ¥18.61 价格明细 >",
                "闲鱼转卖",
                "申请售后",
                "加入购物车",
                "商品总价 共1件",
                "¥68.6",
                "店铺优惠",
                "-¥47 >",
                "平台优惠",
                "红包已抵2.31元",
                "-¥2.99",
                "实付款 优惠解析 共减¥49.99 ¥18.61 明细 ^",
                "订单信息 共8项 v",
                "1000000000000000003",
                "复制",
                "订单保障 共4项",
                "凭据: 12月2日下单交易快照 >",
                "推荐商品",
                "实付款 ¥999.00"
        );

        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(18.61d, result.amount, 0.001d);
        assertEquals("1000000000000000003", result.orderId);
        assertEquals("好货严选工厂", result.merchant);
        assertFalse(result.partialRefund);
    }

    @Test
    public void parse_tradeSuccessWithMergedShopBadgeAndSplitCurrencyNodes() {
        List<String> lines = Arrays.asList(
                "交易成功\n还剩0天0小时自动确认",
                "淘工厂 国货严选旗舰",
                "88VIP好评率96%，客服平均28秒回复",
                "直播中 >",
                "豆奶粉525g袋装",
                "¥24.9",
                "x1",
                "实付价 ¥11.14 价格明细 >",
                "商品总价 共1件",
                "¥24.9",
                "店铺优惠",
                "-¥11 >",
                "平台优惠",
                "红包已抵1.52元",
                "-¥2.76",
                "实付款",
                "优惠解析",
                "共减",
                "¥",
                "13.76",
                "¥",
                "11.14",
                "明细 ^",
                "订单信息 共8项 v",
                "1000000000000000004",
                "复制",
                "订单保障 共6项"
        );

        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(11.14d, result.amount, 0.001d);
        assertEquals("1000000000000000004", result.orderId);
        assertEquals("国货严选旗舰", result.merchant);
        assertFalse(result.partialRefund);
    }

    @Test
    public void parse_expandedOrderInfoExtractsPaymentMethodAndTime() {
        List<String> lines = Arrays.asList(
                "卖家已发货",
                "示例旗舰店",
                "88VIP好评率99%",
                "进店逛逛 >",
                "商品总价 共1件",
                "¥100.00",
                "实付款",
                "¥88.50",
                "订单信息 共8项",
                "1000000000000000005",
                "订单编号",
                "1000000000000000005",
                "复制",
                "支付方式",
                "花呗(分3期免息)",
                "付款时间",
                "2026-12-27 14:22:35"
        );

        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(88.50d, result.amount, 0.001d);
        assertEquals("1000000000000000005", result.orderId);
        assertEquals("花呗", result.paymentMethod);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_SECOND, result.timePrecision);
        assertTrue(result.transactionTime > 0L);
    }

    @Test
    public void parse_allowsPaidFulfillmentStatuses() {
        String[] statuses = {"待发货", "等待卖家发货", "买家已付款", "卖家已发货", "运输中", "待收货"};
        for (int i = 0; i < statuses.length; i++) {
            List<String> lines = Arrays.asList(
                    statuses[i],
                    "示例店铺",
                    "进店逛逛 >",
                    "实付款",
                    "¥12.34",
                    "订单信息 共5项",
                    "100000000000000001" + i
            );
            TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
            assertNotNull("应放行状态: " + statuses[i], result);
            assertEquals(12.34d, result.amount, 0.001d);
        }
    }

    @Test
    public void parse_rejectsUnpaidClosedFullRefundAndPasswordPrompts() {
        String[][] blockedHeaders = {
                {"待付款", "还剩23小时自动关闭"},
                {"等待买家付款"},
                {"交易关闭"},
                {"订单已取消"},
                {"退款成功"},
                {"已全额退款"},
                {"退款中"},
                {"交易成功", "请输入支付密码"}
        };
        for (int i = 0; i < blockedHeaders.length; i++) {
            List<String> lines = new java.util.ArrayList<>();
            lines.addAll(Arrays.asList(blockedHeaders[i]));
            lines.addAll(Arrays.asList(
                    "示例店铺",
                    "实付款",
                    "¥29.90",
                    "订单信息 共5项",
                    "100000000000000002" + i
            ));
            assertTrue("应识别为单笔订单详情页以拦截兜底误抓",
                    TaobaoOrderDetailParser.looksLikeOrderDetailPage(lines));
            assertNull("应拦截状态: " + blockedHeaders[i][0],
                    TaobaoOrderDetailParser.parse(lines));
        }

        // 底部含「立即付款」按钮也应拦截
        List<String> unpaidButton = Arrays.asList(
                "买家已付款",
                "实付款",
                "¥29.90",
                "订单信息 共5项",
                "1000000000000000030",
                "立即付款"
        );
        assertNull(TaobaoOrderDetailParser.parse(unpaidButton));
    }

    @Test
    public void parse_rejectsMultipleOrderIdsAndConflictingAmounts() {
        List<String> multiOrders = Arrays.asList(
                "交易成功",
                "实付款",
                "¥20.00",
                "订单信息 共5项",
                "1000000000000000041",
                "订单编号",
                "1000000000000000042"
        );
        assertFalse(TaobaoOrderDetailParser.looksLikeOrderDetailPage(multiOrders));
        assertNull(TaobaoOrderDetailParser.parse(multiOrders));

        List<String> conflicting = Arrays.asList(
                "交易成功",
                "实付款",
                "¥20.00",
                "¥25.00",
                "订单信息 共5项",
                "1000000000000000043"
        );
        assertTrue(TaobaoOrderDetailParser.looksLikeOrderDetailPage(conflicting));
        assertNull(TaobaoOrderDetailParser.parse(conflicting));
    }

    @Test
    public void parse_itemPaidFallbackOnlyForSingleItemOrders() {
        List<String> singleItem = Arrays.asList(
                "交易成功",
                "示例店铺",
                "进店逛逛 >",
                "实付价 ¥15.50 价格明细 >",
                "商品总价 共1件",
                "¥20.00",
                "订单信息 共5项",
                "1000000000000000051"
        );
        TaobaoOrderDetailParser.Result ok = TaobaoOrderDetailParser.parse(singleItem);
        assertNotNull(ok);
        assertEquals(15.50d, ok.amount, 0.001d);

        List<String> multiItem = Arrays.asList(
                "交易成功",
                "示例店铺",
                "进店逛逛 >",
                "实付价 ¥15.50 价格明细 >",
                "商品总价 共2件",
                "¥40.00",
                "订单信息 共5项",
                "1000000000000000052"
        );
        assertNull(TaobaoOrderDetailParser.parse(multiItem));
    }

    @Test
    public void parse_fullRefundWithPartialRefundInTitleIsRejected() {
        List<String> lines = Arrays.asList(
                "退款成功",
                "支持部分退款定制商品",
                "实付款",
                "¥50.00",
                "订单信息 共5项",
                "1000000000000000088"
        );
        assertTrue(TaobaoOrderDetailParser.looksLikeOrderDetailPage(lines));
        assertNull(TaobaoOrderDetailParser.parse(lines));
    }

    @Test
    public void parse_partialRefundStillVetoedByClosedOrPassword() {
        List<String> closed = Arrays.asList(
                "已签收,部分退款成功",
                "交易关闭",
                "实付款",
                "¥9.22",
                "订单信息 共6项",
                "1000000000000000089"
        );
        assertNull(TaobaoOrderDetailParser.parse(closed));

        List<String> auth = Arrays.asList(
                "已签收,部分退款成功",
                "请输入支付密码",
                "实付款",
                "¥9.22",
                "订单信息 共6项",
                "1000000000000000090"
        );
        assertNull(TaobaoOrderDetailParser.parse(auth));
    }

    @Test
    public void parse_singleItemConflictingActualPaidAndItemPaidIsRejected() {
        List<String> conflict = Arrays.asList(
                "交易成功",
                "示例店铺",
                "进店逛逛 >",
                "实付价 ¥28.61 价格明细 >",
                "商品总价 共1件",
                "¥30.00",
                "实付款",
                "¥18.61",
                "订单信息 共5项",
                "1000000000000000091"
        );
        assertTrue(TaobaoOrderDetailParser.looksLikeOrderDetailPage(conflict));
        assertNull(TaobaoOrderDetailParser.parse(conflict));
    }

    @Test
    public void parse_actualPaidWithUsedRedPacketLabelAndSavedPrefix() {
        List<String> usedRedPacket = Arrays.asList(
                "交易成功",
                "示例店铺",
                "进店逛逛 >",
                "实付款",
                "优惠解析",
                "已用红包",
                "¥18.61",
                "订单信息 共5项",
                "1000000000000000092"
        );
        TaobaoOrderDetailParser.Result r1 = TaobaoOrderDetailParser.parse(usedRedPacket);
        assertNotNull(r1);
        assertEquals(18.61d, r1.amount, 0.001d);

        List<String> totalSaved = Arrays.asList(
                "交易成功",
                "示例店铺",
                "进店逛逛 >",
                "实付款",
                "优惠解析",
                "共省¥4.9",
                "¥18.61",
                "订单信息 共5项",
                "1000000000000000093"
        );
        TaobaoOrderDetailParser.Result r2 = TaobaoOrderDetailParser.parse(totalSaved);
        assertNotNull(r2);
        assertEquals(18.61d, r2.amount, 0.001d);
    }

    @Test
    public void parse_expandedOrderInfoWithAlipayTradeNoUsesOrderId() {
        List<String> lines = Arrays.asList(
                "交易成功",
                "示例店铺",
                "进店逛逛 >",
                "实付款",
                "¥88.50",
                "订单信息 共8项",
                "支付宝交易号",
                "2026122722001400000000000001",
                "订单编号",
                "1000000000000000095",
                "创建时间",
                "2026-12-27 14:22"
        );
        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals("1000000000000000095", result.orderId);
        assertEquals(88.50d, result.amount, 0.001d);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_MINUTE, result.timePrecision);
    }

    @Test
    public void parse_missingShopNameNeverLeaksAddressOrNameAndFiltersPiiLines() {
        List<String> lines = Arrays.asList(
                "已签收,待确认收货",
                "已签收 示例校区示例宿舍楼",
                "测试用户 86-138****0009",
                "天猫",
                "88VIP好评率97%",
                "进店逛逛 >",
                "实付款",
                "¥12.00",
                "订单信息 共5项",
                "1000000000000000096"
        );
        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals("", result.merchant);

        List<String> filtered = TaobaoOrderDetailParser.filterPiiLines(lines);
        assertTrue(filtered.contains("已签收,待确认收货"));
        assertFalse(filtered.contains("已签收 示例校区示例宿舍楼"));
        assertFalse(filtered.contains("测试用户 86-138****0009"));
    }

    @Test
    public void parse_longBankCardRefundChannelHintAndOrderGuaranteeStop() {
        List<String> lines = Arrays.asList(
                "已签收,部分退款成功",
                "百知旗舰店",
                "88VIP好评率98%",
                "退款成功 中国农业银行储蓄卡（尾号4085）渠道¥1.80，优惠¥0.20 >",
                "实付款",
                "¥9.22",
                "订单信息 共6项",
                "1000000000000000097",
                "订单保障 共4项",
                "支付方式",
                "支付宝",
                "付款时间",
                "2026-12-27 14:22:35"
        );
        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals("中国农业银行储蓄卡（尾号4085）", result.paymentMethodRaw);
        assertEquals("中国农业银行储蓄卡(4085)", result.paymentMethod);
        assertEquals(0L, result.transactionTime);
    }

    @Test
    public void parse_ignoresActualPaidExplanationAnchorAndExtractsInlineLiveMerchant() {
        List<String> lines = Arrays.asList(
                "交易成功",
                "百知旗舰店 直播中 >",
                "88VIP好评率98%",
                "实付说明",
                "¥99.99",
                "实付款",
                "¥19.90",
                "订单信息 共5项",
                "1000000000000000098"
        );
        TaobaoOrderDetailParser.Result result = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals("百知旗舰店", result.merchant);
        assertEquals(19.90d, result.amount, 0.001d);
    }

    @Test
    public void buildConfirmItem_setsTmallAppNamePartialRefundFieldsAndFiltersPii() {
        List<String> lines = Arrays.asList(
                "已签收,部分退款成功",
                "已签收 示例地址",
                "测试用户 86-138****0002",
                "查看隐私号 >",
                "百知旗舰店",
                "88VIP好评率98%",
                "退款成功 微信支付渠道¥1.80，优惠¥0.20 >",
                "实付款",
                "¥9.22",
                "订单信息 共6项",
                "1000000000000000099"
        );
        TaobaoOrderDetailParser.Result parsed = TaobaoOrderDetailParser.parse(lines);
        assertNotNull(parsed);

        long nowMs = 1700000000000L;
        AutoTrackConfirmItem tmallItem = TaobaoOrderDetailParser.buildConfirmItem(
                parsed, lines, TaobaoOrderDetailParser.PKG_TMALL, nowMs);
        assertNotNull(tmallItem);
        assertEquals("天猫", tmallItem.appName);
        assertEquals(TaobaoOrderDetailParser.PKG_TMALL, tmallItem.packageName);
        assertEquals(9.22d, tmallItem.amount, 0.001d);
        assertEquals(0, tmallItem.type);
        assertEquals("购物", tmallItem.category);
        assertEquals("百知旗舰店", tmallItem.merchant);
        assertEquals("百知旗舰店（部分退款）", tmallItem.summary);
        assertEquals("百知旗舰店（部分退款）", tmallItem.remark);
        assertEquals("部分退款：微信支付渠道¥1.80，优惠¥0.20", tmallItem.note);
        assertEquals("微信零钱", tmallItem.payMethodRaw);
        assertEquals("1000000000000000099", tmallItem.fingerprintOrderId);
        assertEquals(nowMs, tmallItem.transactionTime);
        assertFalse(tmallItem.sourceText.contains("示例地址"));
        assertFalse(tmallItem.sourceText.contains("86-138****0002"));
        assertFalse(tmallItem.sourceText.contains("查看隐私号"));

        TaobaoOrderDetailParser.Result noMerchant = new TaobaoOrderDetailParser.Result(
                12.5d, "1000000000000000100", "", "", "", 0L, 0, true, "", 0.8d);
        AutoTrackConfirmItem fallbackItem = TaobaoOrderDetailParser.buildConfirmItem(
                noMerchant, lines, "", nowMs);
        assertNotNull(fallbackItem);
        assertEquals("淘宝", fallbackItem.appName);
        assertEquals(TaobaoOrderDetailParser.PKG_TAOBAO, fallbackItem.packageName);
        assertEquals("淘宝购物（部分退款）", fallbackItem.summary);
        assertEquals("部分退款", fallbackItem.note);
        assertEquals("淘宝", TaobaoOrderDetailParser.resolveAppName(null));
    }

    @Test
    public void filterPiiLines_splitsMergedNodesWithoutDroppingStatusAndTruncatesLongSourceText() {
        List<String> merged = Arrays.asList(
                null,
                "   ",
                "已签收,待确认收货\n已签收 示例校区示例宿舍楼\n测试用户 86-138****0001\n查看隐私号 >",
                "已签收 还剩7天21小时自动确认",
                "交易成功\n\n\n¥18.61"
        );
        List<String> filtered = TaobaoOrderDetailParser.filterPiiLines(merged);
        assertEquals(Arrays.asList(
                "已签收,待确认收货",
                "已签收 还剩7天21小时自动确认",
                "交易成功",
                "¥18.61"
        ), filtered);

        StringBuilder longLine = new StringBuilder();
        for (int i = 0; i < 800; i++) {
            longLine.append("商品描述文本");
        }
        List<String> hugeLines = Arrays.asList(
                "交易成功",
                "示例店铺",
                longLine.toString(),
                "尾部行"
        );
        TaobaoOrderDetailParser.Result parsed = new TaobaoOrderDetailParser.Result(
                18.61d, "1000000000000000101", "示例店铺", "", "", 0L, 0, false, "", 0.8d);
        AutoTrackConfirmItem item = TaobaoOrderDetailParser.buildConfirmItem(
                parsed, hugeLines, TaobaoOrderDetailParser.PKG_TAOBAO, 1700000000000L);
        assertNotNull(item);
        assertTrue(item.sourceText.length() <= TaobaoOrderDetailParser.MAX_SOURCE_TEXT_LENGTH);
        assertTrue(item.sourceText.startsWith("交易成功\n示例店铺"));
        assertFalse(item.sourceText.endsWith("\n"));
        assertEquals("交易成功\n示例店铺", item.sourceText);

        // 单行本身超过上限时硬截断至 MAX_SOURCE_TEXT_LENGTH
        String singleHuge = longLine.toString() + longLine.toString();
        AutoTrackConfirmItem hardCapped = TaobaoOrderDetailParser.buildConfirmItem(
                parsed, java.util.Collections.singletonList(singleHuge),
                TaobaoOrderDetailParser.PKG_TAOBAO, 1700000000000L);
        assertNotNull(hardCapped);
        assertEquals(TaobaoOrderDetailParser.MAX_SOURCE_TEXT_LENGTH, hardCapped.sourceText.length());
    }
}
