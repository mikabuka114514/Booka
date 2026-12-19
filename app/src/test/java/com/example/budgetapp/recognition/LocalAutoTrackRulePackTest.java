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
        // 2725：层 2 裸词「退款」已移除（避免「申请退款」「退款详情」页面误入退款流转），
        // 其他退款词（退款成功/退款到账/部分退款等）保留。
        // 2724：层 1 屏蔽词「确认收货」已移除（避免支付宝/淘宝/闲鱼账单详情页「等待确认收货」被误杀为 IGNORED）。
        assertEquals(2723, groupKeywordCount());
        assertEquals(142, keywordCountAtLayer(1));
        assertTrue("层 6 词条数应超过 2000", keywordCountAtLayer(6) > 2000);
        assertEquals(103, keywordCountAtLayer(7));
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
    }
}