package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 拼多多订单详情专属解析器单元测试（全部使用脱敏占位数据）。
 */
public class PinduoduoOrderDetailParserTest {

    private static long parseMs(String text) throws Exception {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        sdf.setLenient(false);
        return sdf.parse(text).getTime();
    }

    @Test
    public void parse_collapsedDiscountOrder_matchesActualPaidAndIgnoresFeedAds() {
        List<String> lines = Arrays.asList(
                "已签收",
                "包裹已签收！（凭取件码）如有问题请电...",
                "今天 11:58:17",
                "张三 138****0001",
                "号码保护中",
                "示例市示例区测试路12号1栋6号铺(学校往西) 展开",
                "示例日用品小店168",
                "黑色加厚家用背心袋子手提式垃圾袋特厚特惠",
                "¥45.01",
                "×1",
                "升级特棒：48只一捆+特惠",
                "7天无理由退货>",
                "联系商家",
                "申请退款",
                "共优惠¥45",
                "实付：¥0.01 (免运费)",
                "订单编号： 261227-100000000000001",
                "复制",
                "商品快照：发生交易争议时，可作为判断依据>",
                "查看更多订单和优惠信息",
                "加黑加厚400只",
                "活动特价】黑色垃圾袋加厚",
                "已包邮 正品险 先用后付 即将售罄",
                "¥0.85",
                "本店已拼20.8万+件",
                "¥27.32",
                "更多",
                "再次拼单",
                "查看物流",
                "确认收货"
        );

        assertTrue(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(lines));
        PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(lines);
        assertNotNull(r);
        assertEquals(0.01d, r.amount, 0.0001d);
        assertEquals("261227-100000000000001", r.orderId);
        assertEquals("示例日用品小店168", r.merchant);
        assertEquals("", r.paymentMethodRaw);
        assertEquals("", r.paymentMethod);
        assertEquals(0L, r.transactionTime);
        assertEquals(0, r.timePrecision);
        assertEquals(0.80d, r.confidence, 0.0001d);
    }

    @Test
    public void parse_expandedNoDiscountOrder_extractsPayMethodAndOrderTime() throws Exception {
        List<String> lines = Arrays.asList(
                "已签收",
                "包裹已签收！（凭取件码）如有问题请电...",
                "今天 11:58:09",
                "李四 139****0002",
                "号码保护中",
                "示例市示例区测试街88号2栋101室 展开",
                "笔墨测试小铺",
                "[预售] 可折叠水桶洗笔桶水彩水粉涮笔筒户外...",
                "¥2.34",
                "×1",
                "锌灰小号 1个装",
                "7天无理由退货>",
                "分享商品",
                "联系商家",
                "申请退款",
                "实付：¥2.34 (免运费)",
                "订单编号： 261224-200000000000002",
                "复制",
                "商品快照：发生交易争议时，可作为判断依据>",
                "支付方式： 支付宝",
                "物流公司： 极兔速递",
                "快递单号： JT0000000000001",
                "复制",
                "下单时间： 2026-12-24 08:56:54",
                "拼单时间： 2026-12-24 09:27:08",
                "发货时间： 2026-12-24 14:15:42",
                "圆形 灰色",
                "已包邮",
                "更多",
                "再次拼单",
                "查看物流",
                "确认收货"
        );

        PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(lines);
        assertNotNull(r);
        assertEquals(2.34d, r.amount, 0.0001d);
        assertEquals("261224-200000000000002", r.orderId);
        assertEquals("笔墨测试小铺", r.merchant);
        assertEquals("支付宝", r.paymentMethodRaw);
        assertEquals("支付宝余额", r.paymentMethod);
        assertEquals(parseMs("2026-12-24 08:56:54"), r.transactionTime);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_SECOND, r.timePrecision);
        assertEquals(0.85d, r.confidence, 0.0001d);
    }

    @Test
    public void parse_expandedDiscountOrder_matchesCollapsedOrderIdAndUsesActualPaid() throws Exception {
        List<String> lines = Arrays.asList(
                "已签收",
                "包裹已签收！（凭取件码）如有问题请电...",
                "今天 11:58:17",
                "张三 138****0001",
                "号码保护中",
                "示例市示例区测试路12号1栋6号铺 展开",
                "示例日用品小店168",
                "黑色加厚家用背心袋子手提式垃圾袋特厚特惠",
                "¥45.01",
                "×1",
                "7天无理由退货>",
                "联系商家",
                "申请退款",
                "共优惠¥45",
                "实付：¥0.01 (免运费)",
                "已购规格",
                "升级特棒：48只一捆+特惠",
                "该规格拼单价",
                "¥45.01",
                "已购数量",
                "1",
                "合计拼单价",
                "¥45.01",
                "店铺优惠",
                "-¥20",
                "平台优惠",
                "-¥25",
                "订单编号： 261227-100000000000001",
                "复制",
                "商品快照：发生交易争议时，可作为判断依据>",
                "支付方式： 支付宝",
                "物流公司： 极兔速递",
                "快递单号： JT0000000000002",
                "下单时间： 2026-12-27 14:30:33",
                "拼单时间： 2026-12-27 15:00:39",
                "发货时间： 2026-12-28 10:21:04",
                "更多",
                "再次拼单",
                "查看物流",
                "确认收货"
        );

        PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(lines);
        assertNotNull(r);
        assertEquals(0.01d, r.amount, 0.0001d);
        assertEquals("261227-100000000000001", r.orderId);
        assertEquals("示例日用品小店168", r.merchant);
        assertEquals("支付宝", r.paymentMethodRaw);
        assertEquals("支付宝余额", r.paymentMethod);
        assertEquals(parseMs("2026-12-27 14:30:33"), r.transactionTime);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_SECOND, r.timePrecision);
    }

    @Test
    public void parse_allowsWaitShipAndWaitReceiveStatuses() throws Exception {
        for (String status : Arrays.asList("待发货", "待收货", "已发货")) {
            List<String> lines = Arrays.asList(
                    status,
                    "王五 137****0003",
                    "示例市示例区示例路1号3栋502室",
                    "测试商店",
                    "测试商品",
                    "¥19.90",
                    "申请退款",
                    "实付：¥15.90 (免运费)",
                    "订单编号： 261229-300000000000003",
                    "拼单时间： 2026-12-29 10:11:12"
            );
            PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(lines);
            assertNotNull("应放行状态：" + status, r);
            assertEquals(15.90d, r.amount, 0.0001d);
            assertEquals("测试商店", r.merchant);
            assertEquals(parseMs("2026-12-29 10:11:12"), r.transactionTime);
        }
    }

    @Test
    public void parse_timePriority_payThenOrderThenGroup() throws Exception {
        List<String> allThree = Arrays.asList(
                "已签收",
                "实付：¥10.00",
                "订单编号： 261229-400000000000001",
                "支付时间： 2026-12-29 09:00:01",
                "下单时间： 2026-12-29 08:59:00",
                "拼单时间： 2026-12-29 09:05:00"
        );
        assertEquals(parseMs("2026-12-29 09:00:01"),
                PinduoduoOrderDetailParser.parse(allThree).transactionTime);

        List<String> orderAndGroup = Arrays.asList(
                "已签收",
                "实付：¥10.00",
                "订单编号： 261229-400000000000002",
                "下单时间： 2026-12-29 08:59:00",
                "拼单时间： 2026-12-29 09:05:00"
        );
        assertEquals(parseMs("2026-12-29 08:59:00"),
                PinduoduoOrderDetailParser.parse(orderAndGroup).transactionTime);

        List<String> groupOnly = Arrays.asList(
                "已签收",
                "实付：¥10.00",
                "订单编号： 261229-400000000000003",
                "拼单时间： 2026-12-29 09:05:00"
        );
        assertEquals(parseMs("2026-12-29 09:05:00"),
                PinduoduoOrderDetailParser.parse(groupOnly).transactionTime);
    }

    @Test
    public void parse_splitNodes_extractsCorrectly() throws Exception {
        List<String> lines = Arrays.asList(
                "待收货",
                "赵六 136****0004",
                "号码保护中",
                "示例市某区某路8号2楼 展开",
                "拆分节点测试店 >",
                "实付：",
                "¥",
                "12.80",
                "(免运费)",
                "订单编号：",
                "261228-500000000000005",
                "复制",
                "支付方式：",
                "微信支付",
                "下单时间：",
                "2026-12-28 20:30:15"
        );

        PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(lines);
        assertNotNull(r);
        assertEquals(12.80d, r.amount, 0.0001d);
        assertEquals("261228-500000000000005", r.orderId);
        assertEquals("拆分节点测试店", r.merchant);
        assertEquals("微信支付", r.paymentMethodRaw);
        assertEquals("微信零钱", r.paymentMethod);
        assertEquals(parseMs("2026-12-28 20:30:15"), r.transactionTime);
    }

    @Test
    public void parse_vetoesNonTerminalRefundCancelledAndSecurityPages() {
        List<String> vetoStatuses = Arrays.asList(
                "待付款", "待支付", "待拼单", "订单已取消", "交易关闭",
                "退款中", "退款成功", "已全额退款", "请输入多多钱包密码"
        );
        for (String status : vetoStatuses) {
            List<String> lines = Arrays.asList(
                    status,
                    "实付：¥33.00 (免运费)",
                    "订单编号： 261229-600000000000006"
            );
            assertTrue("应识别为订单详情页以阻止兜底误抓：" + status,
                    PinduoduoOrderDetailParser.looksLikeOrderDetailPage(lines));
            assertNull("应否决状态：" + status, PinduoduoOrderDetailParser.parse(lines));
        }
    }

    @Test
    public void parse_collapsedFeedNoiseDoesNotVetoOrPollute() {
        List<String> lines = Arrays.asList(
                "已签收",
                "实付：¥0.01 (免运费)",
                "订单编号： 261227-700000000000007",
                "商品快照：发生交易争议时，可作为判断依据>",
                "查看更多订单和优惠信息",
                "待付款",
                "实付：¥99.00",
                "订单编号： 261227-888888888888888"
        );
        PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(lines);
        assertNotNull(r);
        assertEquals(0.01d, r.amount, 0.0001d);
        assertEquals("261227-700000000000007", r.orderId);
    }

    @Test
    public void parse_rejectsMissingOrConflictingActualPaidAndMultipleOrderIds() {
        List<String> missingPaid = Arrays.asList(
                "已签收",
                "¥45.01",
                "合计拼单价 ¥45.01",
                "共优惠¥45",
                "订单编号： 261227-900000000000001"
        );
        assertTrue(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(missingPaid));
        assertNull(PinduoduoOrderDetailParser.parse(missingPaid));

        List<String> conflictingPaid = Arrays.asList(
                "已签收",
                "实付：¥10.00",
                "实付：¥12.00",
                "订单编号： 261227-900000000000002"
        );
        assertTrue(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(conflictingPaid));
        assertNull(PinduoduoOrderDetailParser.parse(conflictingPaid));

        List<String> multiOrders = Arrays.asList(
                "已签收",
                "实付：¥10.00",
                "订单编号： 261227-900000000000003",
                "订单编号： 261227-900000000000004"
        );
        assertFalse(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(multiOrders));
        assertNull(PinduoduoOrderDetailParser.parse(multiOrders));
    }

    @Test
    public void parse_neverLeaksPrivacyInfoWhenNoShopRow() {
        List<String> lines = Arrays.asList(
                "已签收",
                "测试收货人 138****1234",
                "号码保护中",
                "示例市示例区测试大道99号5栋802室",
                "联系商家",
                "申请退款",
                "实付：¥8.80 (免运费)",
                "订单编号： 261227-900000000000009"
        );
        PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(lines);
        assertNotNull(r);
        assertEquals("", r.merchant);
        assertFalse(r.merchant.contains("138"));
        assertFalse(r.merchant.contains("测试收货人"));
        assertFalse(r.merchant.contains("测试大道"));
    }

    @Test
    public void parse_multiOrderListSeparatedByActionOrFeedMarker_isRejected() {
        List<String> listPage = Arrays.asList(
                "已签收",
                "实付：¥10.00 (免运费)",
                "订单编号： 261227-100000000000010",
                "再次拼单",
                "待收货",
                "实付：¥20.00 (免运费)",
                "订单编号： 261227-100000000000011",
                "再次拼单"
        );
        assertFalse(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(listPage));
        assertNull(PinduoduoOrderDetailParser.parse(listPage));
    }

    @Test
    public void parse_splitIntegerAndFractionNodes_preservesCents() {
        List<String> zeroPointZeroOne = Arrays.asList(
                "已签收",
                "实付：",
                "¥",
                "0",
                ".01",
                "(免运费)",
                "订单编号： 261227-100000000000012"
        );
        PinduoduoOrderDetailParser.Result r1 = PinduoduoOrderDetailParser.parse(zeroPointZeroOne);
        assertNotNull(r1);
        assertEquals(0.01d, r1.amount, 0.0001d);

        List<String> twoPointThreeFour = Arrays.asList(
                "已签收",
                "实付：",
                "¥",
                "2",
                ".34 免运费",
                "订单编号： 261227-100000000000013"
        );
        PinduoduoOrderDetailParser.Result r2 = PinduoduoOrderDetailParser.parse(twoPointThreeFour);
        assertNotNull(r2);
        assertEquals(2.34d, r2.amount, 0.0001d);

        List<String> bareSuffix = Arrays.asList(
                "已签收",
                "实付：¥5.60 免运费",
                "订单编号： 261227-100000000000014"
        );
        PinduoduoOrderDetailParser.Result r3 = PinduoduoOrderDetailParser.parse(bareSuffix);
        assertNotNull(r3);
        assertEquals(5.60d, r3.amount, 0.0001d);
    }

    @Test
    public void parse_additionalRefundClosedAndMergedBenignLines_areProperlyVetoed() {
        List<String> vetoCases = Arrays.asList(
                "部分退款", "退款已成功", "退款已完成", "退货成功", "已退货",
                "售后中", "拼单失败", "交易已关闭", "订单已失效", "已拒收",
                "申请退款中", "7天无理由退货 退款中"
        );
        for (String veto : vetoCases) {
            List<String> lines = Arrays.asList(
                    "已签收",
                    veto,
                    "实付：¥18.00 (免运费)",
                    "订单编号： 261227-100000000000015"
            );
            assertNull("应否决异常/退款文案：" + veto, PinduoduoOrderDetailParser.parse(lines));
        }

        // 无独立状态行，仅商品文案含「已付款」子串，不得误放行。
        List<String> proseOnly = Arrays.asList(
                "下单后已付款24小时内发货",
                "实付：¥18.00 (免运费)",
                "订单编号： 261227-100000000000016"
        );
        assertNull(PinduoduoOrderDetailParser.parse(proseOnly));
    }

    @Test
    public void parse_fieldLabelBoundaries_preventCrossFieldAndPrivacyLeak() {
        // 支付时间为空时不得串读发货时间；支付方式说明不得当成支付方式。
        List<String> crossField = Arrays.asList(
                "已签收",
                "测试收货人 138****5678",
                "号码保护中",
                "某苑北区东门",
                "展开",
                "纯棉短袖T恤男夏季宽松",
                "¥19.90",
                "×1",
                "实付：¥12.00 (免运费)",
                "订单编号： 261227-100000000000017",
                "支付方式说明：支持多种方式",
                "支付时间：",
                "发货时间： 2026-12-28 10:21:04"
        );
        PinduoduoOrderDetailParser.Result r = PinduoduoOrderDetailParser.parse(crossField);
        assertNotNull(r);
        assertEquals("", r.merchant);
        assertEquals("", r.paymentMethodRaw);
        assertEquals(0L, r.transactionTime);

        // 订单编号后紧跟纯数字快递单号时不得误把快递单号当成订单编号。
        List<String> courierOnly = Arrays.asList(
                "已签收",
                "实付：¥12.00 (免运费)",
                "订单编号：",
                "快递单号： 1234567890123"
        );
        assertFalse(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(courierOnly));
        assertNull(PinduoduoOrderDetailParser.parse(courierOnly));

        // 展开页元数据区之后的底部无标记广告实付不得污染或触发冲突。
        List<String> expandedAdPaid = Arrays.asList(
                "已签收",
                "实付：¥2.34 (免运费)",
                "订单编号： 261227-100000000000018",
                "发货时间： 2026-12-28 10:21:04",
                "实付：¥99.00"
        );
        PinduoduoOrderDetailParser.Result rAd = PinduoduoOrderDetailParser.parse(expandedAdPaid);
        assertNotNull(rAd);
        assertEquals(2.34d, rAd.amount, 0.0001d);

        // 非订单行内的「订单编号」及超长数字串不得被截断误认。
        List<String> proseOrderId = Arrays.asList(
                "已签收",
                "实付：¥12.00",
                "请提供订单编号：261227-100000000000019 查询"
        );
        assertFalse(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(proseOrderId));
        assertNull(PinduoduoOrderDetailParser.parse(proseOrderId));

        List<String> overlyLongOrderId = Arrays.asList(
                "已签收",
                "实付：¥12.00",
                "订单编号： 261227-10000000000001234567890"
        );
        assertFalse(PinduoduoOrderDetailParser.looksLikeOrderDetailPage(overlyLongOrderId));
        assertNull(PinduoduoOrderDetailParser.parse(overlyLongOrderId));
    }
}
