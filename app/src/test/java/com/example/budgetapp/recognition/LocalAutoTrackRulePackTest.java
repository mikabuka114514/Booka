package com.example.budgetapp.recognition;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

/**
 * 本地规则总库编译产物测试：词库完整性、标准分类树约束、层序短路与关键消歧用例。
 */
public class LocalAutoTrackRulePackTest {

    private static Set<String> standardTargets() {
        Set<String> set = new HashSet<>();
        set.addAll(Arrays.asList(LocalAutoTrackRuleData.STANDARD_EXPENSE_TARGETS));
        set.addAll(Arrays.asList(LocalAutoTrackRuleData.STANDARD_INCOME_TARGETS));
        set.addAll(Arrays.asList(LocalAutoTrackRuleData.STANDARD_FLOW_TARGETS));
        return set;
    }

    private static long timeOfDay(int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 17, hour, minute, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    @Test
    public void everyTargetFollowsStandardTaxonomy() {
        Set<String> std = standardTargets();
        int groups = 0;
        for (LocalAutoTrackRuleData.Group g : LocalAutoTrackRuleData.GROUPS) {
            groups++;
            if (g.kind == LocalAutoTrackRuleData.KIND_BLOCK) {
                assertEquals("屏蔽组不应有目标分类", "", g.target);
                continue;
            }
            assertTrue("非法目标分类: " + g.id + " -> " + g.target, std.contains(g.target));
            assertEquals("目标分类必须为 一级/二级 两段", 2, g.target.split("/", -1).length);
            assertFalse("二级分类不得为空: " + g.id, g.subCategory().isEmpty());
            assertFalse("一级分类不得为空: " + g.id, g.category().isEmpty());
        }
        assertTrue("规则组数量应大于 240", groups > 240);
    }

    @Test
    public void keywordInventoryIsComplete() {
        // 只做区间/下限守卫，不再锁定精确词数，避免正常增删词条就导致单测崩溃；
        // 真正的质量约束由下方的冲突/屏蔽/消歧回归用例承担。
        assertTrue("全库唯一关键词应不少于 2500", groupKeywordCount() >= 2500);
        assertTrue("层 1 屏蔽词应不少于 100", keywordCountAtLayer(1) >= 100);
        assertTrue("层 6 词条数应超过 2000", keywordCountAtLayer(6) > 2000);
        assertTrue("层 7 收入词条数应不少于 80", keywordCountAtLayer(7) >= 80);
    }

    private static int groupKeywordCount() {
        Set<String> all = new HashSet<>();
        for (LocalAutoTrackRuleData.Group g : LocalAutoTrackRuleData.GROUPS) {
            all.addAll(Arrays.asList(LocalAutoTrackRuleData.split(g.keywordsCsv)));
        }
        return all.size();
    }

    private static int keywordCountAtLayer(int layer) {
        int n = 0;
        for (LocalAutoTrackRuleData.Group g : LocalAutoTrackRuleData.GROUPS) {
            if (g.layer == layer) {
                n += LocalAutoTrackRuleData.split(g.keywordsCsv).length;
            }
        }
        return n;
    }

    @Test
    public void layer1BlocksMarketingAndVerification() {
        assertNotNull(LocalAutoTrackRulePack.matchBlockWord("您有一张优惠券即将过期"));
        assertNotNull(LocalAutoTrackRulePack.matchBlockWord("验证码 123456"));
        assertNull(LocalAutoTrackRulePack.matchBlockWord("瑞幸咖啡"));
        LocalAutoTrackRulePack.Result r = LocalAutoTrackRulePack.evaluate(
                "您有一张优惠券即将过期", 0, 20, timeOfDay(12, 0));
        assertTrue(r.isBlocked());
    }

    @Test
    public void layer2FlowTargetsUseStandardFlowTree() {
        LocalAutoTrackRulePack.Result wallet = LocalAutoTrackRulePack.matchFlow("余额宝转出到银行卡");
        assertNotNull(wallet);
        assertEquals(LocalAutoTrackRulePack.Kind.TRANSFER, wallet.kind);
        assertEquals(2, wallet.type);
        assertEquals("内部转账/余额宝零钱通", wallet.target());
        assertTrue(wallet.excludeFromStats);
        assertTrue(wallet.excludeFromBudget);

        LocalAutoTrackRulePack.Result withdraw = LocalAutoTrackRulePack.matchFlow("零钱提现到银行卡");
        assertNotNull(withdraw);
        assertEquals("内部转账/提现充值", withdraw.target());

        LocalAutoTrackRulePack.Result fund = LocalAutoTrackRulePack.matchFlow("基金申购扣款");
        assertNotNull(fund);
        assertEquals("投资本金/基金股票申赎", fund.target());

        LocalAutoTrackRulePack.Result deposit = LocalAutoTrackRulePack.matchFlow("存入定期存款");
        assertNotNull(deposit);
        assertEquals("投资本金/定期大额存单", deposit.target());

        LocalAutoTrackRulePack.Result repay = LocalAutoTrackRulePack.matchFlow("花呗还款");
        assertNotNull(repay);
        assertEquals(LocalAutoTrackRulePack.Kind.REPAYMENT, repay.kind);
        assertEquals("信用还款/花呗白条月付", repay.target());

        LocalAutoTrackRulePack.Result credit = LocalAutoTrackRulePack.matchFlow("信用卡还款");
        assertNotNull(credit);
        assertEquals("信用还款/信用卡还款", credit.target());

        LocalAutoTrackRulePack.Result refund = LocalAutoTrackRulePack.matchFlow("退款到账 订单价保");
        assertNotNull(refund);
        assertEquals(LocalAutoTrackRulePack.Kind.REFUND, refund.kind);
        assertEquals(0, refund.type);
        assertEquals("往来冲正/退款冲正", refund.target());
        assertTrue(refund.excludeFromStats);

        LocalAutoTrackRulePack.Result family = LocalAutoTrackRulePack.matchFlow("亲属卡消费 美团");
        assertNotNull(family);
        assertEquals("往来冲正/亲属卡结算", family.target());
        assertEquals("亲属卡支出（家庭账本）", family.specialTag);
    }

    @Test
    public void layer4PlatformSplitUsesStandardTree() {
        LocalAutoTrackRulePack.Match taxi = LocalAutoTrackRulePack.matchPriority4("美团打车 订单", 0, null);
        assertNotNull(taxi);
        assertEquals("城市交通/网约出租车", taxi.target());

        LocalAutoTrackRulePack.Match medicine = LocalAutoTrackRulePack.matchPriority4("美团买药 外卖单", 0, null);
        assertNotNull(medicine);
        assertEquals("医疗健康/药店购药", medicine.target());

        LocalAutoTrackRulePack.Match fresh = LocalAutoTrackRulePack.matchPriority4("盒马鲜生 门店消费", 0, null);
        assertNotNull(fresh);
        assertEquals("商超日用/超市卖场", fresh.target());

        LocalAutoTrackRulePack.Match vip = LocalAutoTrackRulePack.matchPriority4("88VIP 年费", 0, null);
        assertNotNull(vip);
        assertEquals("数字游戏/电商生活会员", vip.target());
    }

    @Test
    public void layer5DisambiguationRules() {
        LocalAutoTrackRulePack.Match catCafe = LocalAutoTrackRulePack.matchLayer5("猫咖 双人套餐", 0, null, null);
        assertNotNull(catCafe);
        assertEquals("文娱运动/乐园展馆", catCafe.target());

        LocalAutoTrackRulePack.Match glasses = LocalAutoTrackRulePack.matchLayer5("验光 检查", 0, null, null);
        assertNotNull(glasses);
        assertEquals("医疗健康/眼科视光", glasses.target());

        LocalAutoTrackRulePack.Match airportBus = LocalAutoTrackRulePack.matchLayer5("机场大巴 车票", 0, null, null);
        assertNotNull(airportBus);
        assertEquals("差旅出行/客运船票", airportBus.target());

        LocalAutoTrackRulePack.Result taxRefund = LocalAutoTrackRulePack.evaluate("个税退税 到账", 0, 520.0, 0);
        assertEquals(LocalAutoTrackRulePack.Kind.INCOME, taxRefund.kind);
        assertEquals(1, taxRefund.type);
        assertEquals("报销退税/个税退税", taxRefund.target());

        LocalAutoTrackRulePack.Match appleFruit = LocalAutoTrackRulePack.matchLayer5("水果苹果 红富士", 0, null, null);
        assertNotNull(appleFruit);
        assertEquals("餐饮/水果鲜果", appleFruit.target());
    }

    @Test
    public void layer6MerchantScenarios() {
        LocalAutoTrackRulePack.Match coffee = LocalAutoTrackRulePack.matchLayer6OrFallback("瑞幸咖啡 生椰拿铁", 0, null, null);
        assertNotNull(coffee);
        assertEquals("餐饮/现制咖啡", coffee.target());

        LocalAutoTrackRulePack.Match supermarket = LocalAutoTrackRulePack.matchLayer6OrFallback("山姆会员商店", 0, null, null);
        assertNotNull(supermarket);
        assertEquals("商超日用/超市卖场", supermarket.target());

        LocalAutoTrackRulePack.Result powerBank = LocalAutoTrackRulePack.evaluate("街电 共享充电宝", 0, 4.0, 0);
        assertNotNull(powerBank);
        assertEquals("商超日用/共享充电宝", powerBank.target());

        LocalAutoTrackRulePack.Match carrier = LocalAutoTrackRulePack.matchLayer6OrFallback("中国移动 话费", 0, null, null);
        assertNotNull(carrier);
        assertEquals("通讯物流/手机话费", carrier.target());

        LocalAutoTrackRulePack.Match beauty = LocalAutoTrackRulePack.matchLayer6OrFallback("赫莲娜 面霜", 0, null, null);
        assertNotNull(beauty);
        assertEquals("服饰美妆/护肤美妆", beauty.target());

        LocalAutoTrackRulePack.Match carFilm = LocalAutoTrackRulePack.matchLayer6OrFallback("汽车贴膜 施工", 0, null, null);
        assertNotNull(carFilm);
        assertEquals("私家车/洗车美容", carFilm.target());

        LocalAutoTrackRulePack.Match phoneFilm = LocalAutoTrackRulePack.matchLayer6OrFallback("手机贴膜 高清膜", 0, null, null);
        assertNotNull(phoneFilm);
        assertEquals("数码家居/手机电脑", phoneFilm.target());

        LocalAutoTrackRulePack.Result pet = LocalAutoTrackRulePack.evaluate("宠物医院 打疫苗", 0, 120.0, timeOfDay(15, 0));
        assertNotNull(pet);
        assertEquals(5, pet.layer);
        assertEquals("宠物/宠物医疗", pet.target());
    }

    @Test
    public void layer7IncomeTargets() {
        LocalAutoTrackRulePack.Match salary = LocalAutoTrackRulePack.matchLayer6OrFallback("工资 代发", 1, null, null);
        assertNotNull(salary);
        assertEquals("工资薪金/基本工资", salary.target());

        LocalAutoTrackRulePack.Match bonus = LocalAutoTrackRulePack.matchLayer6OrFallback("年终奖 发放", 1, null, null);
        assertNotNull(bonus);
        assertEquals("工资薪金/年终奖金", bonus.target());

        LocalAutoTrackRulePack.Match secondHand = LocalAutoTrackRulePack.matchLayer6OrFallback("闲鱼收款", 1, null, null);
        assertNotNull(secondHand);
        assertEquals("闲置返利/二手变现", secondHand.target());

        LocalAutoTrackRulePack.Match rent = LocalAutoTrackRulePack.matchLayer6OrFallback("收房租 房租收入", 1, null, null);
        assertNotNull(rent);
        assertEquals("理财收益/房租车位收入", rent.target());
    }

    @Test
    public void heuristicFallbackUsesPendingBranch() {
        // 兜底绝不默认选中「餐饮」或其他具体分类：一律落入「兜底待确认/待确认支出」并强制确认。
        LocalAutoTrackRulePack.Result lunch = LocalAutoTrackRulePack.heuristicFallback(10.0, timeOfDay(12, 0), false);
        assertEquals("兜底待确认/待确认支出", lunch.target());
        assertEquals(LocalAutoTrackRulePack.Kind.UNCONFIRMED, lunch.kind);
        assertTrue(lunch.needsConfirm);
        LocalAutoTrackRulePack.Result breakfast = LocalAutoTrackRulePack.heuristicFallback(10.0, timeOfDay(7, 30), false);
        assertEquals("兜底待确认/待确认支出", breakfast.target());

        LocalAutoTrackRulePack.Result dinner = LocalAutoTrackRulePack.heuristicFallback(28.0, timeOfDay(18, 0), false);
        assertEquals("兜底待确认/待确认支出", dinner.target());

        LocalAutoTrackRulePack.Result unknown = LocalAutoTrackRulePack.heuristicFallback(12.0, timeOfDay(15, 0), false);
        assertEquals("兜底待确认/待确认支出", unknown.target());

        LocalAutoTrackRulePack.Result rent = LocalAutoTrackRulePack.heuristicFallback(2000.0, timeOfDay(10, 0), true);
        assertEquals("兜底待确认/待确认支出", rent.target());
    }

    @Test
    public void singleCharAndAsciiBoundaryRules() {
        LocalAutoTrackRulePack.Match single = LocalAutoTrackRulePack.matchLayer6OrFallback("今天播了一首歌", 0, null, null);
        assertNull("单字「播」不得独立命中", single);

        LocalAutoTrackRulePack.Match kfc = LocalAutoTrackRulePack.matchLayer6OrFallback("kfc 套餐", 0, null, null);
        assertNotNull(kfc);
        assertEquals("餐饮/洋快餐披萨", kfc.target());

        LocalAutoTrackRulePack.Match notKfc = LocalAutoTrackRulePack.matchLayer6OrFallback("kfcx 门店", 0, null, null);
        assertNull("ASCII 关键词必须有词边界", notKfc);
    }

    @Test
    public void silentPolicyUsesNewTaxonomy() {
        assertTrue(LocalAutoTrackRulePack.isSilentEligible(6, "城市交通", "地铁轨交", 4.0));
        assertTrue(LocalAutoTrackRulePack.isSilentEligible(6, "通讯物流", "宽带固话", 80.0));
        assertTrue(LocalAutoTrackRulePack.isSilentEligible(7, "工资薪金", "基本工资", 300.0));
        assertFalse(LocalAutoTrackRulePack.isSilentEligible(6, "服饰美妆", "护肤美妆", 300.0));
        assertFalse(LocalAutoTrackRulePack.isSilentEligible(4, "差旅出行", "机票贵宾厅", 900.0));
        assertFalse(LocalAutoTrackRulePack.isSilentEligible(4, "兜底待确认", "外卖本地兜底", 20.0));
    }

    // ===================== 审计回归：屏蔽词与真实支付页互斥 =====================

    @Test
    public void paymentSuccessPageWithSoftNoiseIsNotBlocked() {
        String page = "支付成功\n实付款 ¥48.00\n美团外卖\n满减 -5.00\n取餐码 A12\n骑手已接单\n免密开通";
        assertNull(LocalAutoTrackRulePack.matchBlockWord(page));
        LocalAutoTrackRulePack.Result r = LocalAutoTrackRulePack.evaluate(page, 0, 48.0, timeOfDay(12, 0));
        assertNotNull(r);
        assertFalse("真实支付成功页不得被营销/物流软屏蔽词误杀", r.isBlocked());

        String shipped = "交易成功\n等待确认收货\n卖家已发货\n实付 ¥129.00\n淘宝商户";
        assertNull(LocalAutoTrackRulePack.matchBlockWord(shipped));
        LocalAutoTrackRulePack.Result r2 = LocalAutoTrackRulePack.evaluate(shipped, 0, 129.0, timeOfDay(12, 0));
        assertNotNull(r2);
        assertFalse(r2.isBlocked());

        String invoice = "支付成功\n¥35.00\n电子发票已开具\n信用免押";
        assertFalse(LocalAutoTrackRulePack.evaluate(invoice, 0, 35.0, 0).isBlocked());

        // 但硬阻断仍然生效：验证码/失败/待付款不因出现“实付”而放行
        assertNotNull(LocalAutoTrackRulePack.matchBlockWord("支付成功\n实付 ¥20.00\n验证码 123456"));
        assertNotNull(LocalAutoTrackRulePack.matchBlockWord("实付 ¥20.00\n扣款失败"));
        assertEquals("待付款", LocalAutoTrackRulePack.matchBlockWord("交易金额 ¥20.00\n待付款"));
    }

    @Test
    public void layer2TightenedBareWordsAndShopDeposit() {
        assertNull("说明/帮助文案中的裸词原路退回不得判退款", LocalAutoTrackRulePack.matchFlow("购买商品后可原路退回"));
        assertNull("裸词提现不得判转账（仅保留明确提现到卡/零钱）", LocalAutoTrackRulePack.matchFlow("提现说明与限额"));
        assertNull("买衣服提现说明不得误判", LocalAutoTrackRulePack.matchFlow("买衣服提现说明"));

        // 店铺保证金应让位给层 6「店铺保证金」，不得被层 2 押金往来截胡
        LocalAutoTrackRulePack.Result deposit = LocalAutoTrackRulePack.matchFlow("店铺保证金 缴纳");
        assertNull(deposit);
        LocalAutoTrackRulePack.Match shopDeposit =
                LocalAutoTrackRulePack.matchLayer6OrFallback("店铺保证金 缴纳", 0, null, null);
        assertNotNull(shopDeposit);
        assertEquals("金融政务/办公垫付经营", shopDeposit.target());

        // 正常退款/提现关键词仍生效
        assertNotNull(LocalAutoTrackRulePack.matchFlow("退款成功 原路退回"));
        assertNotNull(LocalAutoTrackRulePack.matchFlow("零钱提现到银行卡"));
    }

    @Test
    public void walletTransferDirectionDistinguishesSource() {
        assertTrue(LocalAutoTrackRulePack.isWalletTransferOutbound("余额宝转出到银行卡"));
        assertTrue(LocalAutoTrackRulePack.isWalletTransferOutbound("零钱提现到银行卡"));
        assertFalse("银行卡转出到余额宝是转入余额宝，不得判成余额宝转出",
                LocalAutoTrackRulePack.isWalletTransferOutbound("银行卡转出到余额宝"));
        assertFalse(LocalAutoTrackRulePack.isWalletTransferOutbound("转入余额宝"));
    }

    @Test
    public void nearNeighborCategoriesDoNotCross() {
        // 小绿人/驴充充等两轮充电品牌不能因层 5 裸词「充电站」落入汽车充电
        LocalAutoTrackRulePack.Match twoWheel = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "小绿人 充电站 扫码充电", 0, null, null);
        assertNotNull(twoWheel);
        assertEquals("城市交通/电动车充换电", twoWheel.target());

        // 网购充电宝（绿联/安克）不得被层 5 裸词「充电宝」抢成共享充电宝
        LocalAutoTrackRulePack.Match boughtPowerBank = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "绿联充电宝 20000mAh 移动电源", 0, null, null);
        assertNotNull(boughtPowerBank);
        assertEquals("数码家居/影音外设", boughtPowerBank.target());

        // 哈啰助力车应落共享电单车；哈啰单车仍落共享单车
        LocalAutoTrackRulePack.Match helloBike = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "哈啰出行 哈啰助力车", 0, null, null);
        assertNotNull(helloBike);
        assertEquals("城市交通/共享电单车", helloBike.target());
        LocalAutoTrackRulePack.Match helloCycle = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "哈啰单车 骑行", 0, null, null);
        assertNotNull(helloCycle);
        assertEquals("城市交通/共享单车", helloCycle.target());

        // 自有公路车与共享单车边界：捷安特/骑行不应落共享单车
        LocalAutoTrackRulePack.Match roadBike = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "捷安特 公路车 保养", 0, null, null);
        assertNotNull(roadBike);
        assertEquals("文娱运动/球类户外场馆", roadBike.target());
        LocalAutoTrackRulePack.Match ownBike = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "周末骑行 装备", 0, null, null);
        assertNotNull(ownBike);
        assertEquals("文娱运动/球类户外场馆", ownBike.target());
    }

    @Test
    public void platformFallbackVehiclesForceConfirmation() {
        // 抖音团购已下沉到层 8 兜底，且目标是兜底待确认，必须弹窗确认
        LocalAutoTrackRulePack.Result douyin = LocalAutoTrackRulePack.evaluate(
                "抖音团购 双人餐", 0, 88.0, timeOfDay(12, 0));
        assertNotNull(douyin);
        assertEquals(LocalAutoTrackRulePack.Kind.PLATFORM_FALLBACK, douyin.kind);
        assertEquals("兜底待确认/外卖本地兜底", douyin.target());
        assertTrue(douyin.needsConfirm);
        assertFalse(douyin.suggestSilent);
        assertNull("抖音团购不得再作为层 4 超级平台命中",
                LocalAutoTrackRulePack.matchPriority4("抖音团购 双人餐", 0, null));

        // 但具体门店仍应被层 6 精准识别
        LocalAutoTrackRulePack.Match coffee = LocalAutoTrackRulePack.matchLayer6OrFallback(
                "抖音团购 瑞幸咖啡", 0, null, null);
        assertNotNull(coffee);
        assertEquals("餐饮/现制咖啡", coffee.target());
    }

    @Test
    public void duplicateLowerLayerRulesWereRemoved() {
        // 层 5 已接管的词不应再在层 6 重复出现
        assertTrue(noKeywordAtLayer(6, "博士眼镜"));
        assertTrue(noKeywordAtLayer(6, "易捷"));
        assertTrue(noKeywordAtLayer(6, "宠物医院"));
        assertTrue(noKeywordAtLayer(6, "茶叶"));
        assertTrue(noKeywordAtLayer(6, "iCloud"));
        assertTrue(noKeywordAtLayer(6, "App Store"));
        assertTrue(noKeywordAtLayer(6, "美团打车"));
        assertTrue(noKeywordAtLayer(6, "高德打车"));
        assertTrue(noKeywordAtLayer(6, "京东养车"));
        assertTrue(noKeywordAtLayer(6, "面包车"));
    }

    @Test
    public void batch3Regression_refundCloseSpacedBlockWalletAndEvCollisions() {
        assertNull("退款完成页伴随交易关闭不得被屏蔽",
                LocalAutoTrackRulePack.matchBlockWord("退款成功\n交易关闭\n退款金额 ¥38.00"));
        assertNotNull("OCR 断字空格不得绕过硬屏蔽词",
                LocalAutoTrackRulePack.matchBlockWord("验 证 码 482910"));
        assertNotNull("OCR 断字空格不得绕过支付失败",
                LocalAutoTrackRulePack.matchBlockWord("支 付 失 败"));
        assertNull("外部微信红包已转入零钱不得误判内部转账",
                LocalAutoTrackRulePack.matchFlow("微信红包已转入零钱"));
        assertEquals(com.example.budgetapp.util.autotrack.NormalizedTransaction.Status.REFUND_SUCCESS,
                com.example.budgetapp.util.autotrack.TransactionStatusResolver.resolve("退款成功\n交易关闭\n退款金额 ¥38.00"));

        assertEquals("城市交通/共享电单车",
                LocalAutoTrackRulePack.matchLayer6OrFallback("美团骑行电单车", 0, null, null).target());
        assertEquals("城市交通/电动车充换电",
                LocalAutoTrackRulePack.matchLayer6OrFallback("哈啰单车换电", 0, null, null).target());
        assertEquals("城市交通/电动车充换电",
                LocalAutoTrackRulePack.matchLayer6OrFallback("电动车换电", 0, null, null).target());
        assertEquals("城市交通/电动车充换电",
                LocalAutoTrackRulePack.matchLayer6OrFallback("电动自行车换电", 0, null, null).target());
        assertEquals("城市交通/共享单车",
                LocalAutoTrackRulePack.matchLayer6OrFallback("摩拜单车", 0, null, null).target());
        assertEquals("私家车/租车代驾",
                LocalAutoTrackRulePack.matchLayer6OrFallback("神州租车", 0, null, null).target());
        String[] mappedRental = CategoryTreeMapper.map(0, "私家车", "租车代驾", null);
        assertEquals("交通", mappedRental[0]);
        assertEquals("租车代驾", mappedRental[1]);

        LocalAutoTrackRulePack.Result pet = LocalAutoTrackRulePack.evaluate("瑞鹏", 0, 200.0, 0L);
        assertNotNull(pet);
        assertEquals("宠物/宠物医疗", pet.target());

        // Batch 4：消除同层截胡与缺失映射
        assertEquals("城市交通/共享单车",
                LocalAutoTrackRulePack.matchLayer6OrFallback("滴滴出行 青桔单车", 0, null, null).target());
        assertEquals("商超日用/生活杂货",
                LocalAutoTrackRulePack.matchLayer6OrFallback("拼多多 洗衣液", 0, null, null).target());
        assertEquals("通讯物流/宽带固话",
                LocalAutoTrackRulePack.matchLayer6OrFallback("中国联通 宽带", 0, null, null).target());
        assertEquals("餐饮/现制咖啡",
                LocalAutoTrackRulePack.matchLayer6OrFallback("酒店咖啡", 0, null, null).target());
        assertEquals("私家车/燃油加油",
                LocalAutoTrackRulePack.matchLayer6OrFallback("中石化易捷 加油站", 0, null, null).target());
        assertNotNull("退款入账应命中退款冲正", LocalAutoTrackRulePack.matchFlow("信用卡发生退款 88.50元"));

        // Batch 5：先享后付阻断、移除单字「播」
        assertEquals("先享后付", LocalAutoTrackRulePack.matchBlockWord("先享后付 0元下单"));
        assertTrue("规则库不应再包含单字「播」", noKeywordAtLayer(6, "播"));
    }

    private static boolean noKeywordAtLayer(int layer, String keyword) {
        for (LocalAutoTrackRuleData.Group g : LocalAutoTrackRuleData.GROUPS) {
            if (g.layer != layer) continue;
            for (String k : LocalAutoTrackRuleData.split(g.keywordsCsv)) {
                if (k.equals(keyword)) return false;
            }
        }
        return true;
    }
}