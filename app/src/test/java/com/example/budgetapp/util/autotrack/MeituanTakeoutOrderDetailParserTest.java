package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@link MeituanTakeoutOrderDetailParser} 单元测试与端到端 {@link ParserRegistry#dispatch} 链路验证。
 *
 * <p>重点验证：外卖与团购在统一 {@code "meituan"} 注册链中互不误吞，
 * 且两者的退款成功订单与 {@code ¥0 / ¥0.00} 订单均在 dispatch 层直接拦截，0 弹窗、不落入兜底。</p>
 */
public class MeituanTakeoutOrderDetailParserTest {

    private static final long FIXED_NOW = 1798612800000L;

    private static class DispatchHarness {
        final ParserRegistry<List<String>> registry = new ParserRegistry<>();
        final List<AutoTrackConfirmItem> popups = new ArrayList<>();
        final AtomicBoolean fallbackCalled = new AtomicBoolean(false);
        final AtomicBoolean takeoutBlocked = new AtomicBoolean(false);
        final AtomicBoolean groupBuyBlocked = new AtomicBoolean(false);
        final String pkg;

        DispatchHarness(String pkg) {
            this.pkg = pkg;
            // 与 SelectToSpeakService.buildParserRegistry() 保持一致的注册顺序：
            // 支付成功页 → 外卖订单详情页 → 团购订单详情页
            registry.register("meituan",
                    MeituanTakeoutOrderDetailParser::isMeituanPackage,
                    null,
                    lines -> lines != null && lines.contains("支付成功"),
                    lines -> {
                        MeituanTakeoutOrderDetailParser.Result parsed =
                                MeituanTakeoutOrderDetailParser.parse(lines);
                        if (parsed == null) {
                            if (MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(lines)) {
                                takeoutBlocked.set(true);
                                return true;
                            }
                            return false;
                        }
                        AutoTrackConfirmItem item = MeituanTakeoutOrderDetailParser.buildConfirmItem(
                                parsed, lines, this.pkg, FIXED_NOW);
                        if (item == null) return false;
                        popups.add(item);
                        return true;
                    },
                    lines -> {
                        MeituanOrderDetailParser.Result parsed =
                                MeituanOrderDetailParser.parse(lines);
                        if (parsed == null) {
                            if (MeituanOrderDetailParser.looksLikeOrderDetailPage(lines)) {
                                groupBuyBlocked.set(true);
                                return true;
                            }
                            return false;
                        }
                        AutoTrackConfirmItem item = MeituanOrderDetailParser.buildConfirmItem(
                                parsed, lines, this.pkg, FIXED_NOW);
                        if (item == null) return false;
                        popups.add(item);
                        return true;
                    });
        }

        boolean dispatchWithFallback(List<String> lines) {
            boolean handled = registry.dispatch(lines, pkg);
            if (!handled) {
                fallbackCalled.set(true);
            }
            return handled;
        }
    }

    // ==================== 正常外卖订单解析 ====================

    @Test
    public void parse_completedTakeoutOrder_extractsActualPaidMerchantOrderIdTimeAndPayMethod() {
        List<String> lines = Arrays.asList(
                "订单已完成",
                "感谢您对美团外卖的信任，期待再次光临",
                "乡村基（南山科技园店）",
                "联系商家",
                "宫保鸡丁套餐",
                "x1",
                "¥28.00",
                "打包费",
                "¥2.00",
                "配送费",
                "¥4.00",
                "已优惠¥5.00 实付¥29.00",
                "配送信息",
                "配送地址",
                "张三",
                "13812345678",
                "深圳市南山区科苑南路100号A栋501",
                "配送服务",
                "美团专送",
                "送达时间：2026-12-30 12:35:00",
                "订单信息",
                "订单号码：401234567890123456",
                "下单时间：2026-12-30 12:05:18",
                "支付时间：2026-12-30 12:05:40",
                "支付方式：美团月付"
        );

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertTrue(harness.dispatchWithFallback(lines));
        assertFalse(harness.fallbackCalled.get());
        assertFalse(harness.takeoutBlocked.get());
        assertFalse(harness.groupBuyBlocked.get());
        assertEquals(1, harness.popups.size());

        AutoTrackConfirmItem item = harness.popups.get(0);
        assertEquals(29.00d, item.amount, 0.0001d);
        assertEquals(0, item.type);
        assertEquals("餐饮", item.category);
        assertEquals("美团外卖", item.appName);
        assertEquals("乡村基（南山科技园店）", item.merchant);
        assertEquals("401234567890123456", item.fingerprintOrderId);
        assertEquals("美团月付", item.payMethodRaw);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_SECOND, item.fingerprintTimePrecision);
        assertEquals(0.85d, item.confidence, 0.0001d);

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(item.transactionTime);
        assertEquals(12, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals(5, cal.get(Calendar.MINUTE));
        assertEquals(40, cal.get(Calendar.SECOND));

        assertFalse("不得泄漏收货人姓名", item.sourceText.contains("张三"));
        assertFalse("不得泄漏手机号", item.sourceText.contains("13812345678"));
        assertFalse("不得泄漏配送地址", item.sourceText.contains("科苑南路100号"));
        assertTrue("应保留商家名称", item.sourceText.contains("乡村基（南山科技园店）"));
    }

    @Test
    public void parse_inProgressTakeoutOrder_insideMainMeituanApp_splitAmountAllowed() {
        List<String> lines = Arrays.asList(
                "骑手已接单",
                "预计送达 13:15",
                "老乡鸡（软件园店）",
                "致电商家",
                "肥西老母鸡汤",
                "¥22",
                "打包费 ¥2",
                "配送费 ¥3",
                "小计 ¥27.00",
                "已优惠 ¥8.50",
                "实付",
                "¥",
                "18",
                ".50>",
                "致电骑手",
                "美团快送",
                "放心吃"
        );

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(harness.dispatchWithFallback(lines));
        assertFalse(harness.fallbackCalled.get());
        assertEquals(1, harness.popups.size());
        AutoTrackConfirmItem item = harness.popups.get(0);
        assertEquals(18.50d, item.amount, 0.0001d);
        assertEquals("美团外卖", item.appName);
        assertEquals("老乡鸡（软件园店）", item.merchant);
        assertEquals(0, item.fingerprintTimePrecision);
        assertEquals(FIXED_NOW, item.transactionTime);
    }

    @Test
    public void parse_takeoutDeliveredAndMerchantAccepted_allowedWithInlineNoSpace() {
        List<String> delivered = Arrays.asList(
                "已送达",
                "黄焖鸡米饭（中心店）",
                "联系商家",
                "打包费 ¥1.50",
                "配送费 ¥3.00",
                "已优惠¥12.00实付¥16.80",
                "美团配送"
        );
        MeituanTakeoutOrderDetailParser.Result r1 = MeituanTakeoutOrderDetailParser.parse(delivered);
        assertNotNull(r1);
        assertEquals(16.80d, r1.amount, 0.0001d);
        assertEquals("黄焖鸡米饭（中心店）", r1.merchant);

        List<String> accepted = Arrays.asList(
                "商家已接单",
                "霸王茶姬（高新店）",
                "联系商家",
                "打包费 ¥1",
                "配送费 ¥2",
                "实付款 ¥15.90",
                "准时宝",
                "下单时间：2026-12-30 14:10:00"
        );
        MeituanTakeoutOrderDetailParser.Result r2 = MeituanTakeoutOrderDetailParser.parse(accepted);
        assertNotNull(r2);
        assertEquals(15.90d, r2.amount, 0.0001d);
        assertEquals(ConfirmDedupPolicy.TIME_PRECISION_SECOND, r2.timePrecision);
    }

    // ==================== 端到端阻断：退款成功 & ¥0 订单 ====================

    @Test
    public void e2eDispatch_takeoutRefundSuccess_blockedWithoutPopupOrFallback() {
        List<String> lines = Arrays.asList(
                "退款成功",
                "钱款已退回至原支付方",
                "沙县小吃（科技园店）",
                "联系商家",
                "鸭腿饭",
                "¥20.00",
                "打包费 ¥2.00",
                "配送费 ¥4.00",
                "实付 ¥21.00",
                "订单号码：409999888877776666",
                "美团配送"
        );

        assertTrue(MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(lines));
        assertNull(MeituanTakeoutOrderDetailParser.parse(lines));

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertTrue("退款成功外卖单必须在 dispatch 层拦截返回 true", harness.dispatchWithFallback(lines));
        assertTrue(harness.takeoutBlocked.get());
        assertFalse(harness.groupBuyBlocked.get());
        assertFalse("禁止继续落入通用兜底", harness.fallbackCalled.get());
        assertTrue("禁止弹出确认窗", harness.popups.isEmpty());
    }

    @Test
    public void e2eDispatch_takeoutPartialRefundAndRefunding_blockedWithoutPopupOrFallback() {
        List<String> partialRefund = Arrays.asList(
                "部分退款成功",
                "部分菜品已退款",
                "某餐厅",
                "打包费 ¥2",
                "配送费 ¥3",
                "实付 ¥35.00",
                "美团配送"
        );
        DispatchHarness h1 = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(h1.dispatchWithFallback(partialRefund));
        assertTrue(h1.takeoutBlocked.get());
        assertFalse(h1.fallbackCalled.get());
        assertTrue(h1.popups.isEmpty());

        List<String> refunding = Arrays.asList(
                "退款中",
                "商家处理中",
                "某餐厅",
                "打包费 ¥2",
                "配送费 ¥3",
                "实付 ¥18.00",
                "订单编号：401111222233334444"
        );
        DispatchHarness h2 = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertTrue(h2.dispatchWithFallback(refunding));
        assertTrue(h2.takeoutBlocked.get());
        assertFalse(h2.fallbackCalled.get());
        assertTrue(h2.popups.isEmpty());
    }

    @Test
    public void e2eDispatch_takeoutZeroYuanOrders_blockedWithoutPopupOrFallback() {
        // 场景 A：已完成但神券抵扣后实付 ¥0（页面仍存在商品原价/打包费/配送费干扰）
        List<String> zeroPaid = Arrays.asList(
                "订单已完成",
                "蜜雪冰城（大学城店）",
                "联系商家",
                "冰鲜柠檬水",
                "¥6.00",
                "打包费 ¥1.00",
                "配送费 ¥3.00",
                "已优惠¥10.00 实付¥0",
                "美团配送"
        );
        assertTrue(MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(zeroPaid));
        assertNull(MeituanTakeoutOrderDetailParser.parse(zeroPaid));
        DispatchHarness h1 = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertTrue(h1.dispatchWithFallback(zeroPaid));
        assertTrue(h1.takeoutBlocked.get());
        assertFalse(h1.fallbackCalled.get());
        assertTrue(h1.popups.isEmpty());

        // 场景 B：已送达且实付拆分为 ¥0.00（带订单号码）
        List<String> zeroDecimal = Arrays.asList(
                "已送达",
                "瑞幸咖啡（科技园店）",
                "打包费 ¥1.00",
                "配送费 ¥4.00",
                "实付",
                "¥0.00>",
                "订单号码：405555666677778888",
                "美团专送"
        );
        DispatchHarness h2 = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(h2.dispatchWithFallback(zeroDecimal));
        assertTrue(h2.takeoutBlocked.get());
        assertFalse(h2.fallbackCalled.get());
        assertTrue(h2.popups.isEmpty());
    }

    @Test
    public void e2eDispatch_groupBuyRefundSuccessAndZeroYuan_passThroughTakeoutAndBlockedByGroupBuy() {
        List<String> groupBuyRefund = Arrays.asList(
                "退款成功",
                "券码已过期，已为你自动退款 查看详情>",
                "【7周年】饿了吃鸡柳1份(>",
                "¥4.9",
                "x1",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥0.01>",
                "已退款 (1)",
                "喜姐炸串（保利广场店）",
                "营业中 11:00-23:30",
                "距你 13.7km | 百旺中路16号保利中宇...",
                "1869 家适用门店>",
                "团购详情",
                "· 饿了吃鸡柳（小份）", "¥7.49",
                "使用须知"
        );
        DispatchHarness h1 = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(h1.dispatchWithFallback(groupBuyRefund));
        assertFalse("团购退款页不得被外卖解析器误吞", h1.takeoutBlocked.get());
        assertTrue("团购退款页必须由团购解析器拦截", h1.groupBuyBlocked.get());
        assertFalse(h1.fallbackCalled.get());
        assertTrue(h1.popups.isEmpty());

        List<String> groupBuyZero = Arrays.asList(
                "参团失败",
                "钱款已退回至原支付方 查看进度>",
                "【必喝榜】奶茶&果茶(10选1>",
                "¥9.99",
                "过期自动退 · 免预约",
                "实付 ¥0>",
                "茶百道（风采楼店）",
                "营业中 10:00-23:00",
                "7155 家适用门店>",
                "团购详情",
                "· 西瓜啵啵", "¥14",
                "使用须知"
        );
        DispatchHarness h2 = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(h2.dispatchWithFallback(groupBuyZero));
        assertFalse(h2.takeoutBlocked.get());
        assertTrue(h2.groupBuyBlocked.get());
        assertFalse(h2.fallbackCalled.get());
        assertTrue(h2.popups.isEmpty());
    }

    @Test
    public void e2eDispatch_validGroupBuyOrder_passesTakeoutAndHandledByGroupBuy() {
        List<String> groupBuyUsed = Arrays.asList(
                "已使用",
                "M165【随心选】人气爆款6>",
                "¥4.9",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥4.33>",
                "已使用 (1)",
                "快乐番薯（曲仁园店）",
                "营业中 09:00-23:00",
                "1190 家适用门店>",
                "团购详情",
                "· 超长杯冰鲜柠檬水", "¥10"
        );
        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(harness.dispatchWithFallback(groupBuyUsed));
        assertFalse(harness.takeoutBlocked.get());
        assertFalse(harness.groupBuyBlocked.get());
        assertFalse(harness.fallbackCalled.get());
        assertEquals(1, harness.popups.size());
        assertEquals(4.33d, harness.popups.get(0).amount, 0.0001d);
        assertEquals("美团", harness.popups.get(0).appName);
        assertEquals("快乐番薯（曲仁园店）", harness.popups.get(0).merchant);
    }

    // ==================== 边界与负样本 ====================

    @Test
    public void parse_rejectsCheckoutUnpaidCancelledConflictAndPasswordPages() {
        List<String> checkout = Arrays.asList(
                "提交订单",
                "乡村基",
                "打包费 ¥2",
                "配送费 ¥4",
                "预计送达 12:30",
                "合计 ¥29.00"
        );
        DispatchHarness hc = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertFalse("结算预览页不应被当作订单详情拦截", hc.dispatchWithFallback(checkout));
        assertTrue(hc.fallbackCalled.get());
        assertTrue(hc.popups.isEmpty());

        List<String> unpaid = Arrays.asList(
                "待付款",
                "立即支付",
                "打包费 ¥2",
                "配送费 ¥4",
                "实付 ¥29.00",
                "订单号码：4011111111111111"
        );
        DispatchHarness hu = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertTrue(hu.dispatchWithFallback(unpaid));
        assertTrue(hu.takeoutBlocked.get());
        assertTrue(hu.popups.isEmpty());

        List<String> cancelled = Arrays.asList(
                "订单已取消",
                "打包费 ¥2",
                "配送费 ¥4",
                "实付 ¥29.00",
                "美团配送"
        );
        DispatchHarness hCan = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertTrue(hCan.dispatchWithFallback(cancelled));
        assertTrue(hCan.takeoutBlocked.get());
        assertTrue(hCan.popups.isEmpty());

        List<String> conflict = Arrays.asList(
                "订单已完成",
                "打包费 ¥2",
                "配送费 ¥4",
                "实付 ¥19.00",
                "实付 ¥21.00",
                "美团配送"
        );
        assertTrue(MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(conflict));
        assertNull(MeituanTakeoutOrderDetailParser.parse(conflict));

        List<String> password = Arrays.asList(
                "订单已完成",
                "请输入支付密码",
                "打包费 ¥2",
                "配送费 ¥4",
                "实付 ¥19.00",
                "美团配送"
        );
        assertNull(MeituanTakeoutOrderDetailParser.parse(password));
    }

    @Test
    public void parse_rejectsMultiOrderListAndEstimatedDeliveryTimeAndKeepsBenignPolicy() {
        List<String> multiOrders = Arrays.asList(
                "订单已完成",
                "打包费 ¥2",
                "配送费 ¥3",
                "订单号码：4011111111111111",
                "实付 ¥19.00",
                "订单号码：4022222222222222",
                "实付 ¥22.00"
        );
        assertFalse(MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(multiOrders));
        assertNull(MeituanTakeoutOrderDetailParser.parse(multiOrders));

        List<String> withBenignAndEstimatedTime = Arrays.asList(
                "已完成",
                "放心吃",
                "申请退款",
                "准时宝",
                "预计送达：2026-12-30 13:00:00",
                "打包费 ¥1.00",
                "配送费 ¥2.00",
                "实付 ¥14.50",
                "美团快送"
        );
        MeituanTakeoutOrderDetailParser.Result res =
                MeituanTakeoutOrderDetailParser.parse(withBenignAndEstimatedTime);
        assertNotNull(res);
        assertEquals(14.50d, res.amount, 0.0001d);
        assertEquals("预计送达不得当作交易时间", 0L, res.transactionTime);
        assertEquals(0, res.timePrecision);
    }

    @Test
    public void parse_ignoresGroupBuyAndTakeoutMyTabNotSwallowed() {
        List<String> myTab = Arrays.asList("我的", "待付款", "待使用", "待评价", "退款/售后");
        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN_WAIMAI);
        assertFalse(harness.dispatchWithFallback(myTab));
        assertTrue(harness.fallbackCalled.get());
        assertTrue(harness.popups.isEmpty());
    }

    // ==================== 5 张真实截图样本回归（脱敏 PII 与单号） ====================

    @Test
    public void e2eDispatch_realFlashBuySample1_itemZeroPaidWithOrderPaidOneYuan() {
        List<String> lines = Arrays.asList(
                "订单已完成",
                "感谢您对美团的信任，期待再次光临。",
                "更多",
                "致电骑手",
                "再来一单",
                "查看骑手照片",
                "商品费用",
                "诚食生鲜（安居路店）>",
                "收藏",
                "王老吉凉茶植物饮料250ml/盒（...",
                "实付 ¥0",
                "¥20.4",
                "数量：4",
                "7天无理由退货（拆封后不支持）>",
                "打包费",
                "¥1 v",
                "配送费",
                "¥3 免配送费",
                "实付款",
                "¥1 ∨",
                "安心闪购",
                "7天无理由退货 1项保障>",
                "专属权益",
                "普通会员",
                "本单成长值+1",
                "订单信息",
                "配送地址",
                "某省某市某区示例路示例花园",
                "示例花园（99栋101）",
                "张**（先生） 138****0000"
        );

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(harness.dispatchWithFallback(lines));
        assertFalse(harness.takeoutBlocked.get());
        assertFalse(harness.groupBuyBlocked.get());
        assertFalse(harness.fallbackCalled.get());
        assertEquals(1, harness.popups.size());

        AutoTrackConfirmItem item = harness.popups.get(0);
        assertEquals("订单级实付款 ¥1 必须优先于商品行实付 ¥0", 1.00d, item.amount, 0.0001d);
        assertEquals("诚食生鲜（安居路店）", item.merchant);
        assertFalse(item.sourceText.contains("示例花园"));
        assertFalse(item.sourceText.contains("138****0000"));
        assertFalse(item.sourceText.contains("张**"));
    }

    @Test
    public void e2eDispatch_realPindanTakeoutSample2_actualPaidThreePointNine() {
        List<String> lines = Arrays.asList(
                "订单已完成>",
                "准时宝",
                "保障已结束 >",
                "更多",
                "再来一单",
                "服务保障中",
                "号码保护 >",
                "拼单信息",
                "拼单成功 >",
                "苍井寿司（曲仁园店）",
                "苍井日式鸡扒饭+海草+玉米",
                "新人特价 ¥13.7",
                "默认",
                "x1",
                "实付",
                "¥3.9 >",
                "配送地址",
                "某省某市某区示例路示例花园",
                "示例花园（99栋101）",
                "张** 139****0001",
                "查看更多 v",
                "更多推荐",
                "苍井寿司（风采店）"
        );

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(harness.dispatchWithFallback(lines));
        assertFalse(harness.fallbackCalled.get());
        assertEquals(1, harness.popups.size());

        AutoTrackConfirmItem item = harness.popups.get(0);
        assertEquals(3.90d, item.amount, 0.0001d);
        assertEquals("苍井寿司（曲仁园店）", item.merchant);
        assertFalse(item.sourceText.contains("示例花园"));
        assertFalse(item.sourceText.contains("139****0001"));
    }

    @Test
    public void e2eDispatch_realCancelledSample3_noActualPaid_blockedWithoutRecommendationLeak() {
        List<String> lines = Arrays.asList(
                "订单已取消",
                "支付超时，订单已取消",
                "更多",
                "联系商家",
                "再来一单",
                "订单信息",
                "配送地址",
                "某驾校示例地址",
                "张**（先生） 138****0000",
                "支付方式/期望时间等 v",
                "商品费用",
                "瑞幸咖啡（云浮硫都广场店）>",
                "收藏",
                "共1件",
                "合计 ¥6.12",
                "费用明细 v",
                "更多推荐",
                "¥0.99",
                "¥0.1"
        );

        assertTrue("取消页应被识别为外卖订单详情以阻断兜底误抓",
                MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(lines));
        assertNull(MeituanTakeoutOrderDetailParser.parse(lines));

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(harness.dispatchWithFallback(lines));
        assertTrue(harness.takeoutBlocked.get());
        assertFalse(harness.groupBuyBlocked.get());
        assertFalse(harness.fallbackCalled.get());
        assertTrue(harness.popups.isEmpty());
    }

    @Test
    public void e2eDispatch_realPickupZeroYuanSample4_blockedEndToEnd() {
        List<String> lines = Arrays.asList(
                "订单详情",
                "已完成",
                "取单码",
                "2142",
                "沪上阿姨·精选茶饮（云浮云城...",
                "示例区示例街道示例四路示例广场3号楼一层商铺",
                "联系",
                "地址",
                "商品明细",
                "【畅销特惠】芒芒椰椰中...",
                "¥16",
                "¥0",
                "共1份",
                "团购抵扣及优惠16元",
                "好大一桶西瓜椰椰（1L）...",
                "¥24",
                "¥0",
                "共1份",
                "团购抵扣及优惠24元",
                "实付 ¥0",
                "订单信息",
                "美团订单号",
                "503500000000000001",
                "复制",
                "再来一单"
        );

        assertTrue("取单码实付 ¥0 订单必须被识别并拦截",
                MeituanTakeoutOrderDetailParser.looksLikeOrderDetailPage(lines));
        assertNull(MeituanTakeoutOrderDetailParser.parse(lines));

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(harness.dispatchWithFallback(lines));
        assertTrue(harness.takeoutBlocked.get());
        assertFalse(harness.groupBuyBlocked.get());
        assertFalse(harness.fallbackCalled.get());
        assertTrue(harness.popups.isEmpty());

        List<String> filtered = MeituanTakeoutOrderDetailParser.filterPiiLines(lines);
        assertFalse("门店门牌地址行应被过滤",
                String.join("\n", filtered).contains("3号楼一层商铺"));
    }

    @Test
    public void e2eDispatch_realGroupBuyUsedSample5_passesTakeoutToGroupBuy() {
        List<String> lines = Arrays.asList(
                "已使用",
                "【国庆节特惠】好大一桶西瓜>",
                "¥10.9",
                "x1",
                "随时退 · 过期自动退 · 免预约",
                "实付 ¥1.9>",
                "已使用 (1)",
                "查看详情>",
                "普通会员",
                "本单成长值+2",
                "沪上阿姨·精选茶饮（韶关黄金村...",
                "营业中 10:00-23:30",
                "距你 2.3km | 示例路综合市场",
                "导航",
                "联系商家",
                "10099 家适用门店>",
                "团购详情",
                "饮品",
                "· 好大一桶西瓜椰椰（1L）",
                "(1 杯)",
                "¥24",
                "备注",
                "评审赚币",
                "再来一单"
        );

        DispatchHarness harness = new DispatchHarness(MeituanTakeoutOrderDetailParser.PKG_MEITUAN);
        assertTrue(harness.dispatchWithFallback(lines));
        assertFalse(harness.takeoutBlocked.get());
        assertFalse(harness.groupBuyBlocked.get());
        assertFalse(harness.fallbackCalled.get());
        assertEquals(1, harness.popups.size());
        assertEquals(1.90d, harness.popups.get(0).amount, 0.0001d);
        assertEquals("美团", harness.popups.get(0).appName);
        assertEquals("沪上阿姨·精选茶饮（韶关黄金村...", harness.popups.get(0).merchant);
        assertFalse(harness.popups.get(0).sourceText.contains("距你"));
    }
}
