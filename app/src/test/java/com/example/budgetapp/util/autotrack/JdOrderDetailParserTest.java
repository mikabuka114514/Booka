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
 * 京东订单详情页解析器单元测试（所有个人收货信息均已脱敏占位）。
 */
public class JdOrderDetailParserTest {

    @Test
    public void parse_expandedBaitiaoOrder_extractsAnchoredTotalPayTimeAndCleanAccount() throws Exception {
        List<String> lines = Arrays.asList(
                "完成",
                "自营",
                "光明京东自营旗舰店",
                "进店 >",
                "回头客超7.0万",
                "近90天1万好评",
                "京东超市 光明原生 A2...",
                "到手¥17.28",
                "¥27",
                "数量 ×1,【温和吸收】",
                "不支持7天无理由退货 · 7天价保",
                "评价晒单",
                "送朋友",
                "加购物车",
                "退款/售后",
                "实付款",
                "共减¥17.96",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585",
                "复制",
                "交易快照",
                "发生交易争议时，可作为判断依据 >",
                "支付方式",
                "临近还款",
                "京东白条 >",
                "支付时间",
                "2026-12-03 10:41:04",
                "下单时间",
                "2026-12-03 10:41:00",
                "配送方式",
                "京东快递",
                "收货信息",
                "张*138****0000",
                "收货地址",
                "示例省示例市示例区示例路1号",
                "收货方式",
                "送货上门"
        );

        JdOrderDetailParser.Result result = JdOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(15.04d, result.amount, 0.001d);
        assertEquals("3701484012082585", result.orderId);
        assertEquals("光明京东自营旗舰店", result.merchant);
        assertEquals("临近还款 京东白条", result.paymentMethodRaw);
        assertEquals("京东白条", result.paymentMethod);
        long expectedPayTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
                .parse("2026-12-03 10:41:04").getTime();
        assertEquals(expectedPayTime, result.transactionTime);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_SECOND, result.timePrecision);
        assertEquals(0.85d, result.confidence, 0.001d);
    }

    @Test
    public void parse_collapsedPayAfterDeliveryOrder_extractsTotalAndMarksNoTime() {
        List<String> lines = Arrays.asList(
                "完成",
                "自营",
                "哈客斯（HASK）京东自营旗舰店",
                "进店 >",
                "回头客超3千",
                "月销超8千件",
                "京东超市 哈客斯（HASK）...",
                "到手¥1",
                "¥1",
                "数量 ×1,【新鲜零食】",
                "无理由退货政策 · 7天价保",
                "先享后付",
                "共减¥0.99",
                "合计 ¥0.01 >",
                "订单编号",
                "3695484010597556",
                "复制",
                "支付方式",
                "先享后付 >",
                "全部订单信息",
                "安心保障",
                "7天价保 商品降价可申请价保服务",
                "下单后7日内",
                "已失效 >",
                "查看发票",
                "查看物流",
                "退款/售后"
        );

        JdOrderDetailParser.Result result = JdOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(0.01d, result.amount, 0.001d);
        assertEquals("3695484010597556", result.orderId);
        assertEquals("哈客斯（HASK）京东自营旗舰店", result.merchant);
        assertEquals("先享后付", result.paymentMethodRaw);
        assertEquals("先享后付", result.paymentMethod);
        assertEquals(0L, result.transactionTime);
        assertEquals(0, result.timePrecision);
        assertEquals(0.80d, result.confidence, 0.001d);
    }

    @Test
    public void parse_collapsedInstallmentBaitiaoOrder_cleansBadgeAndInstallmentSuffix() {
        List<String> lines = Arrays.asList(
                "完成",
                "自营",
                "Marie's 马利艺术生活京东自...",
                "进店 >",
                "退货率低于95%同行",
                "近期超3万人下单",
                "马利（Marie's）水...",
                "到手¥29.75",
                "¥35",
                "数量 ×1,【水粉颜料】",
                "支持7天无理由退货 · 7天价保",
                "实付款",
                "共减¥17.2",
                "合计 ¥23.8 >",
                "订单编号",
                "3715484007362111",
                "复制",
                "支付方式",
                "临近还款 京东白条(分6期免息) >",
                "全部订单信息",
                "安心保障",
                "已失效 >",
                "退款/售后",
                "评价晒单",
                "再次购买"
        );

        JdOrderDetailParser.Result result = JdOrderDetailParser.parse(lines);
        assertNotNull(result);
        assertEquals(23.80d, result.amount, 0.001d);
        assertEquals("3715484007362111", result.orderId);
        assertEquals("Marie's 马利艺术生活京东自...", result.merchant);
        assertEquals("临近还款 京东白条(分6期免息)", result.paymentMethodRaw);
        assertEquals("京东白条", result.paymentMethod);
        assertEquals(0L, result.transactionTime);
        assertEquals(0.80d, result.confidence, 0.001d);
    }

    @Test
    public void parse_supportsSplitAndMergedNodesAndOrderTimeFallback() throws Exception {
        List<String> splitLines = Arrays.asList(
                "✓ 已完成",
                "自营 示例京东自营旗舰店",
                "实付款",
                "共减",
                "¥10.00",
                "合计",
                "¥",
                "42.50",
                ">",
                "订单编号：3701484012089999 复制",
                "支付方式：临近还款 京东白条（分12期） >",
                "下单时间",
                "2026-12-03 09:15:30"
        );

        JdOrderDetailParser.Result split = JdOrderDetailParser.parse(splitLines);
        assertNotNull(split);
        assertEquals(42.50d, split.amount, 0.001d);
        assertEquals("3701484012089999", split.orderId);
        assertEquals("示例京东自营旗舰店", split.merchant);
        assertEquals("京东白条", split.paymentMethod);
        long expectedOrderTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
                .parse("2026-12-03 09:15:30").getTime();
        assertEquals(expectedOrderTime, split.transactionTime);

        List<String> mergedLines = Arrays.asList(
                "完成",
                "示例旗舰店",
                "进店 >",
                "实付款 到手¥30 共减¥17.96 合计 ¥15.04 >",
                "订单编号 3701484012088888",
                "支付方式 临近还款 京东白条"
        );
        JdOrderDetailParser.Result merged = JdOrderDetailParser.parse(mergedLines);
        assertNotNull(merged);
        assertEquals(15.04d, merged.amount, 0.001d);
        assertEquals("示例旗舰店", merged.merchant);
        assertEquals("京东白条", merged.paymentMethod);
    }

    @Test
    public void parse_skipsPendingPaymentOrder() {
        List<String> pending = Arrays.asList(
                "待付款",
                "请在23小时59分内完成支付",
                "自营 光明京东自营旗舰店",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585",
                "立即支付"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(pending));
        assertNull(JdOrderDetailParser.parse(pending));

        List<String> mixedVeto = Arrays.asList(
                "完成",
                "待付款",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(mixedVeto));
        assertNull(JdOrderDetailParser.parse(mixedVeto));
    }

    @Test
    public void parse_skipsCancelledOrder() {
        List<String> cancelled = Arrays.asList(
                "已取消",
                "订单已取消",
                "自营 光明京东自营旗舰店",
                "实付款",
                "共减¥17.96",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(cancelled));
        assertNull(JdOrderDetailParser.parse(cancelled));

        List<String> mixedCancelled = Arrays.asList(
                "完成",
                "已取消",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(mixedCancelled));
        assertNull(JdOrderDetailParser.parse(mixedCancelled));
    }

    @Test
    public void parse_skipsMissingTerminalStatus_suchAsScrolledOrderDetail() {
        // 对应上滑后顶部「完成」被滚出屏幕的截图 1
        List<String> scrolledWithoutStatus = Arrays.asList(
                "京东超市 光明原生 A2...",
                "到手¥17.28",
                "¥27",
                "实付款",
                "共减¥17.96",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585",
                "复制",
                "支付方式",
                "临近还款 京东白条 >",
                "支付时间",
                "2026-12-03 10:41:04",
                "下单时间",
                "2026-12-03 10:41:00"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(scrolledWithoutStatus));
        assertNull(JdOrderDetailParser.parse(scrolledWithoutStatus));
    }

    @Test
    public void parse_skipsMultiPriceInterferenceWithoutUniqueAnchoredTotal() {
        // 仅有多重干扰价（原价/到手/共减），没有锚定的「实付款/先享后付 + 合计 ¥x」
        List<String> unanchoredPrices = Arrays.asList(
                "完成",
                "自营 光明京东自营旗舰店",
                "到手¥17.28",
                "¥27",
                "共减¥17.96",
                "¥15.04",
                "订单编号",
                "3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(unanchoredPrices));
        assertNull(JdOrderDetailParser.parse(unanchoredPrices));

        // 两个不同的「合计」金额冲突
        List<String> conflictingTotals = Arrays.asList(
                "完成",
                "实付款",
                "合计 ¥15.04 >",
                "实付款",
                "合计 ¥17.28 >",
                "订单编号",
                "3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(conflictingTotals));
        assertNull(JdOrderDetailParser.parse(conflictingTotals));

        // 同一实付款区域存在两个不同合计金额
        List<String> conflictingSameWindow = Arrays.asList(
                "完成",
                "实付款",
                "共减¥17.96",
                "合计 ¥15.04",
                "合计 ¥17.28",
                "订单编号",
                "3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(conflictingSameWindow));
        assertNull(JdOrderDetailParser.parse(conflictingSameWindow));

        // 实付款后紧跟共减优惠再出现裸金额（无「合计」标识），禁止猜测
        List<String> discountThenBareAmount = Arrays.asList(
                "完成",
                "实付款",
                "共减¥17.96",
                "¥15.04",
                "订单编号",
                "3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(discountThenBareAmount));
        assertNull(JdOrderDetailParser.parse(discountThenBareAmount));
    }

    @Test
    public void parse_rejectsMultiOrderListAndNonSuccessStates() {
        List<String> multiOrders = Arrays.asList(
                "完成",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号 3701484012082585",
                "订单编号 3715484007362111"
        );
        assertFalse(JdOrderDetailParser.looksLikeOrderDetailPage(multiOrders));
        assertNull(JdOrderDetailParser.parse(multiOrders));

        List<String> awaitingReceipt = Arrays.asList(
                "待收货",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号 3701484012082585"
        );
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(awaitingReceipt));
        assertNull(JdOrderDetailParser.parse(awaitingReceipt));

        List<String> refunding = Arrays.asList(
                "完成",
                "退款中",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号 3701484012082585"
        );
        assertNull(JdOrderDetailParser.parse(refunding));
    }

    @Test
    public void dedupPolicy_usesOrderIdAsStrongStableKey() {
        ConfirmDedupPolicy.Input in = new ConfirmDedupPolicy.Input();
        in.packageName = JdOrderDetailParser.PKG_JD;
        in.amount = 23.80d;
        in.type = 0;
        in.orderId = "3715484007362111";
        in.currencySymbol = "¥";
        in.timePrecision = 0;

        ConfirmDedupPolicy.Decision d = ConfirmDedupPolicy.evaluate(in);
        assertEquals("order_id", d.reasonCode);
        assertEquals(ConfirmDedupPolicy.STRONG_SUPPRESS_TTL_MS, d.suppressTtlMs);
        assertTrue(d.bizKey.contains("3715484007362111"));
    }

    @Test
    public void dedupPolicy_afterEditingTimeInConfirmPopup_sameOrderIdDoesNotRepopup() {
        // 首次从折叠的订单详情页弹出：无支付时间（回退为当前时间、precision=0）
        ConfirmDedupPolicy.Input initial = new ConfirmDedupPolicy.Input();
        initial.packageName = JdOrderDetailParser.PKG_JD;
        initial.amount = 23.80d;
        initial.type = 0;
        initial.orderId = "3715484007362111";
        initial.currencySymbol = "¥";
        initial.transactionTime = 1_800_000_000_000L;
        initial.timePrecision = 0;

        ConfirmDedupPolicy.Decision first = ConfirmDedupPolicy.evaluate(initial);
        assertEquals("order_id", first.reasonCode);
        assertEquals(ConfirmDedupPolicy.STRONG_SUPPRESS_TTL_MS, first.suppressTtlMs);

        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(16);
        PromptSuppressTable suppressTable = new PromptSuppressTable(32);
        AutoTrackConfirmItem firstItem = new AutoTrackConfirmItem();
        firstItem.amount = initial.amount;
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue(first.bizKey, firstItem));
        suppressTable.remember(first.bizKey, 1_000L, first.suppressTtlMs);

        // 用户在确认窗手动改了时间（如往前改到两天前，且精度变为秒级），
        // 随后再次扫描同一订单详情页或展开「全部订单信息」带来不同时间
        ConfirmDedupPolicy.Input edited = new ConfirmDedupPolicy.Input();
        edited.packageName = JdOrderDetailParser.PKG_JD;
        edited.amount = 23.80d;
        edited.type = 0;
        edited.orderId = "3715484007362111";
        edited.currencySymbol = "¥";
        edited.transactionTime = initial.transactionTime - 2L * 24L * 3600L * 1000L;
        edited.timePrecision = ConfirmDedupPolicy.TIME_PRECISION_SECOND;

        ConfirmDedupPolicy.Decision afterEdit = ConfirmDedupPolicy.evaluate(edited);
        assertEquals("order_id", afterEdit.reasonCode);
        assertEquals("改时间后订单号去重键必须保持一致", first.bizKey, afterEdit.bizKey);

        AutoTrackConfirmItem retryItem = new AutoTrackConfirmItem();
        retryItem.amount = edited.amount;
        assertEquals("队列中已存在同一订单时不得重复入队",
                AutoTrackConfirmQueue.EnqueueResult.DUPLICATE,
                queue.enqueue(afterEdit.bizKey, retryItem));
        assertEquals(1, queue.size());
        assertTrue("抑制窗口内不得重复弹窗",
                suppressTable.isSuppressed(afterEdit.bizKey, 1_000L + 60_000L));
        assertFalse("超过 10 分钟强抑制 TTL 后允许再次弹出",
                suppressTable.isSuppressed(afterEdit.bizKey, 1_000L + first.suppressTtlMs));
    }

    @Test
    public void parse_mergesSplitIntegerAndDecimalPriceNodes() {
        List<List<String>> variants = Arrays.asList(
                Arrays.asList("完成", "实付款", "共减¥17.96", "合计", "¥15", ".04", ">", "订单编号", "3701484012082585"),
                Arrays.asList("完成", "实付款", "共减¥17.96", "合计", "¥", "15", ".04", ">", "订单编号", "3701484012082585"),
                Arrays.asList("完成", "实付款", "合计 ¥15", ".04", ">", "订单编号", "3701484012082585"),
                Arrays.asList("完成", "实付款", "合计 ¥", "15", ".04", ">", "订单编号", "3701484012082585"),
                Arrays.asList("完成", "实付款", "合计", "¥15", ".", "04", ">", "订单编号", "3701484012082585")
        );
        for (List<String> lines : variants) {
            JdOrderDetailParser.Result result = JdOrderDetailParser.parse(lines);
            assertNotNull("拆分小数节点应正确解析: " + lines, result);
            assertEquals("不得丢失小数位: " + lines, 15.04d, result.amount, 0.001d);
        }

        // 畸形小数必须 fail-closed 跳过，禁止截断成 15.00
        List<String> malformed = Arrays.asList(
                "完成", "实付款", "合计 ¥15", ".123", ">", "订单编号", "3701484012082585");
        assertNull(JdOrderDetailParser.parse(malformed));
    }

    @Test
    public void parse_requiresStandaloneTerminalLineAndRejectsNewVetoStates() {
        // 说明文案中出现「已支付/支付成功」但无独立终态行，必须跳过
        List<String> buriedSuccess = Arrays.asList(
                "为什么提示已支付但未收到货？",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585"
        );
        assertNull(JdOrderDetailParser.parse(buriedSuccess));

        String[] vetoStates = {
                "等待付款", "等待收货", "已发货", "运输中", "派送中", "正在出库",
                "部分退款", "退货中", "售后中", "换货中", "交易取消"
        };
        for (String veto : vetoStates) {
            List<String> lines = Arrays.asList(
                    "完成",
                    veto,
                    "实付款",
                    "合计 ¥15.04 >",
                    "订单编号",
                    "3701484012082585"
            );
            assertNull("命中否决词应跳过: " + veto, JdOrderDetailParser.parse(lines));
        }
    }

    @Test
    public void isOrderListPage_distinguishesMultiOrderListFromSingleDetail() {
        List<String> multiOrders = Arrays.asList(
                "已完成",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号 3701484012082585",
                "订单编号 3715484007362111"
        );
        assertTrue(JdOrderDetailParser.isOrderListPage(multiOrders));
        assertFalse(JdOrderDetailParser.looksLikeOrderDetailPage(multiOrders));
        assertNull(JdOrderDetailParser.parse(multiOrders));

        List<String> singleOrder = Arrays.asList(
                "完成",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号 3701484012082585"
        );
        assertFalse(JdOrderDetailParser.isOrderListPage(singleOrder));
        assertTrue(JdOrderDetailParser.looksLikeOrderDetailPage(singleOrder));
    }

    @Test
    public void sanitizeSourceText_removesShippingAndPhoneFieldsButKeepsOrderFields() {
        List<String> lines = Arrays.asList(
                "完成",
                "实付款",
                "合计 ¥15.04 >",
                "订单编号",
                "3701484012082585",
                "支付方式",
                "临近还款 京东白条 >",
                "支付时间",
                "2026-12-03 10:41:04",
                "配送方式",
                "京东快递",
                "收货信息",
                "测试人138****0000",
                "收货地址",
                "示例省示例市示例区示例路1号",
                "示例小区1栋101",
                "期望配送时间",
                "2026-12-04 09:00-21:00",
                "收货方式",
                "送货上门",
                "收起",
                "备注13900139000"
        );
        String sanitized = JdOrderDetailParser.sanitizeSourceText(lines);
        assertTrue(sanitized.contains("3701484012082585"));
        assertTrue(sanitized.contains("合计 ¥15.04 >"));
        assertTrue(sanitized.contains("支付时间"));
        assertTrue(sanitized.contains("收起"));
        assertFalse(sanitized.contains("收货信息"));
        assertFalse(sanitized.contains("测试人"));
        assertFalse(sanitized.contains("138****0000"));
        assertFalse(sanitized.contains("收货地址"));
        assertFalse(sanitized.contains("示例省示例市"));
        assertFalse(sanitized.contains("期望配送时间"));
        assertFalse(sanitized.contains("送货上门"));
        assertFalse(sanitized.contains("13900139000"));
    }
}
