package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * 短信规则引擎单元测试。
 *
 * <p>测试模板逐字取自 {@code app/src/main/assets/sms_rules.json}
 * （921 条规则，877 解析 + 44 过滤，解密自附件2 {@code assets/s}）。
 * 出处：{@code apk_analysis/work/base2_report.md} 第三节。</p>
 *
 * <p><b>字段码对齐语义</b>（由 {@code parser.a.w} 字节码确认）：
 * 模板按 {@code #x;} 切成 literals 后，{@code codes[i]} 对应
 * {@code literals[i]} 与 {@code literals[i+1]} 之间的文本槽位。
 * 因此 codes 数量应等于 literals 数量减 1。</p>
 *
 * <p><b>已知数据问题</b>：规则表中有 10 条规则的字段码数量与占位符数量不一致
 * （4/5、3/4、5/4、4/3 各若干）。原实现按 {@code i < literals.length-1} 循环，
 * 多余的码被忽略；本引擎同样如此，行为与原版一致，不做额外"修正"以免偏离原规则。</p>
 */
public class SmsRuleEngineTest {

    /** 构造一条规则。 */
    private static SmsRuleEngine.Rule rule(String bank, int dir, String codes, String template) {
        SmsRuleEngine.Rule r = new SmsRuleEngine.Rule();
        r.bank = bank;
        r.direction = dir;
        r.fieldCodes = codes;
        r.template = template;
        return r;
    }

    // ==================== 预处理（parser.a.v） ====================

    @Test
    public void preprocess_convertsDigitCommaToFullWidth() {
        // 数字间半角逗号 → 全角，避免 1,234.56 被拆开
        assertEquals("1，234.56", SmsRuleEngine.preprocess("1,234.56"));
        // 非数字间的逗号不动
        assertEquals("您,好", SmsRuleEngine.preprocess("您,好"));
    }

    @Test
    public void preprocess_convertsBrackets() {
        // 字节码确认：仅在短信含 [ 与 ] 时替换为 【 】
        assertEquals("【建设银行】", SmsRuleEngine.preprocess("[建设银行]"));
        // 已是全角则不变
        assertEquals("【建设银行】", SmsRuleEngine.preprocess("【建设银行】"));
    }

    @Test
    public void preprocess_normalizesBankNames() {
        // 信合/农信/信用卡/农商行/农金/农商 → 银行
        assertEquals("【银行】", SmsRuleEngine.preprocess("【信合】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农信】"));
        assertEquals("【信用卡】".replace("信用卡", "银行"),
                SmsRuleEngine.preprocess("【信用卡】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农商行】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农金】"));
        assertEquals("【银行】", SmsRuleEngine.preprocess("【农商】"));
    }

    @Test
    public void preprocess_nullSafe() {
        assertEquals("", SmsRuleEngine.preprocess(null));
    }

    // ==================== 模板匹配（parser.a.u） ====================

    @Test
    public void match_buildBankSavingsExpense() {
        // 真实规则：您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]，codes=1;d;a;i（1=账户/卡尾号，a=金额）
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建设银行储蓄卡", 0, "1;d;a;i",
                "您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "您1234的储蓄卡12月08日21:04支出人民币88.50元[建设银行]");
        assertNotNull("模板应命中", m);
        assertFalse(m.isFilter);
        assertEquals(0, m.direction);
        assertEquals("金额应取 a 槽位", 88.50d, m.amount, 0.001d);
        assertEquals("账户应取 1 槽位", "1234", m.account);
        assertTrue("时间应解析成功", m.time > 0);
    }

    @Test
    public void match_amountSlotAlignedExtractsCorrectly() {
        // literals: [您尾号, 的储蓄卡, 支出人民币, 元, 【建行】] → 槽位：卡号(1) | 时间(d) | 金额(a) | 附言(i)
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建行", 0, "1;d;a;i",
                "您尾号#x;的储蓄卡#x;支出人民币#x;元#x;【建行】"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "您尾号1234的储蓄卡12月08日支出人民币88.50元【建行】");
        assertNotNull(m);
        assertEquals("金额应正确提取", 88.50d, m.amount, 0.001d);
        assertEquals("账户应取卡号槽位", "1234", m.account);
        assertTrue("时间应解析成功", m.time > 0);
    }

    @Test
    public void match_amountFromSecondSlotAndSecondaryAccount() {
        // 规则表中 2 为次账户/对手卡尾号，不应作为金额解析
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建设银行", 2, "1;d;2;i;a;i",
                "您#x;卡#x;向#x;信用卡#x;还款支出人民币#x;元#x;[建设银行]"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "您1234卡12月08日向5678信用卡还款支出人民币500.00元[建设银行]");
        assertNotNull(m);
        assertEquals("金额应取 a 槽位而非 2 槽位", 500.00d, m.amount, 0.001d);
        assertEquals("主账户应取 1 槽位", "1234", m.account);
    }

    @Test
    public void match_bankSuffixNormalizedSymmetrically() {
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("交通银行信用卡", 0, "1;d;a;i",
                "【交通银行信用卡】您尾号#x;信用卡#x;成功消费#x;人民币元#x;"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "【交通银行信用卡】您尾号1234信用卡12月29日成功消费88.50人民币元。");
        assertNotNull("模板与正文均应做银行后缀归一后命中", m);
        assertEquals(88.50d, m.amount, 0.001d);
        assertEquals("1234", m.account);
    }

    @Test
    public void match_filterRuleReturnsIsFilter() {
        // 过滤规则模板原文：#x;参与#x;回#x;退订#x;（r 为空）
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("", 0, "", "#x;参与#x;回#x;退订#x;"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "恭喜您参与抽奖活动，回复T退订");
        assertNotNull(m);
        assertTrue("应识别为营销过滤规则", m.isFilter);
    }

    @Test
    public void match_noMatchReturnsNull() {
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建设银行", 0, "1;d;a;i",
                "您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]"));

        assertNull("完全不相关的文本不应命中",
                SmsRuleEngine.matchWithRules(rules, "今天天气不错"));
    }

    @Test
    public void match_segmentsMustAppearInOrder() {
        // 分段顺序错乱不应命中
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("建设银行", 0, "1;d;a;i",
                "您#x;的储蓄卡#x;支出人民币#x;元#x;[建设银行]"));

        assertNull("分段顺序错乱不应命中",
                SmsRuleEngine.matchWithRules(rules,
                        "支出人民币88元您尾号1234的储蓄卡[建设银行]"));
    }

    @Test
    public void match_emptyInputSafe() {
        assertNull(SmsRuleEngine.matchWithRules(null, "任意"));
        assertNull(SmsRuleEngine.matchWithRules(new ArrayList<>(), "任意"));
        assertNull(SmsRuleEngine.matchWithRules(new ArrayList<>(), ""));
        assertNull(SmsRuleEngine.matchWithRules(new ArrayList<>(), null));
    }

    // ==================== 金额校验（La4.e.t） ====================

    @Test
    public void amount_rejectsOverLimit() {
        // abs(amount) <= 9999999.0
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("测试银行", 0, "a;i", "消费#x;元【测试银行】"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "消费99999999元【测试银行】");
        assertNotNull(m);
        assertTrue("超过 9999999 上限应被拒绝", m.amount < 0);
    }

    @Test
    public void amount_acceptsValidValue() {
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("测试银行", 0, "a;i", "消费#x;元【测试银行】"));

        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "消费1234.56元【测试银行】");
        assertNotNull(m);
        assertEquals(1234.56d, m.amount, 0.001d);
    }

    @Test
    public void amount_stripsThousandSeparator() {
        List<SmsRuleEngine.Rule> rules = new ArrayList<>();
        rules.add(rule("测试银行", 0, "a;i", "消费#x;元【测试银行】"));

        // 预处理会把 1,234 转成 1，234，金额解析需去掉全角逗号
        SmsRuleEngine.Match m = SmsRuleEngine.matchWithRules(rules,
                "消费1,234.56元【测试银行】");
        assertNotNull(m);
        assertEquals(1234.56d, m.amount, 0.001d);
    }

    @Test
    public void assetRules_removeBroadCmbFiltersAndFixIncomeDirections() throws Exception {
        java.io.File file = new java.io.File("src/main/assets/sms_rules.json");
        if (!file.exists()) {
            file = new java.io.File("app/src/main/assets/sms_rules.json");
        }
        String json = new String(java.nio.file.Files.readAllBytes(file.toPath()), java.nio.charset.StandardCharsets.UTF_8);
        org.json.JSONArray arr = new org.json.JSONObject(json).getJSONArray("d");
        List<SmsRuleEngine.Rule> loaded = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            org.json.JSONObject o = arr.getJSONObject(i);
            SmsRuleEngine.Rule r = new SmsRuleEngine.Rule();
            r.bank = o.optString("b", "");
            r.direction = o.optInt("d", -1);
            r.fieldCodes = o.optString("r", "");
            r.template = o.optString("s", "");
            if (!r.template.isEmpty()) loaded.add(r);
        }

        SmsRuleEngine.Match cmb1 = SmsRuleEngine.matchWithRules(loaded,
                "【招商银行】尊敬的客户，您尾号1234账户12月29日消费88.50元。");
        assertTrue("招行尊敬的短信不应被过滤", cmb1 == null || !cmb1.isFilter);

        SmsRuleEngine.Match cmb2 = SmsRuleEngine.matchWithRules(loaded,
                "【招商银行】您账户1234于12月29日消费88.50元，如有疑问请致电客服电话95555。");
        assertTrue("招行含客服电话短信不应被过滤", cmb2 == null || !cmb2.isFilter);

        SmsRuleEngine.Match ccbIncome = SmsRuleEngine.matchWithRules(loaded,
                "您1234卡12月29日10:00收入人民币500.00元[建设银行]");
        assertNotNull(ccbIncome);
        assertEquals(1, ccbIncome.direction);
        assertEquals(500.00d, ccbIncome.amount, 0.001d);
        assertEquals("1234", ccbIncome.account);

        SmsRuleEngine.Match changanIncome = SmsRuleEngine.matchWithRules(loaded,
                "【长安银行】您尾号为1234卡于12月29日到账200.00元");
        assertNotNull(changanIncome);
        assertEquals(1, changanIncome.direction);
        assertEquals(200.00d, changanIncome.amount, 0.001d);

        SmsRuleEngine.Match salary = SmsRuleEngine.matchWithRules(loaded,
                "【招商银行】您1234账户12月29日代发8888.00元");
        assertNotNull(salary);
        assertEquals(1, salary.direction);
        assertEquals(8888.00d, salary.amount, 0.001d);

        // Batch 4：退款不再归入收入 d=1，贷款还款/e招贷/随星借统一为 d=2
        SmsRuleEngine.Match refund = SmsRuleEngine.matchWithRules(loaded,
                "【招商银行】您1234的招行信用卡12月29日发生退款，金额88.50元。");
        if (refund != null) {
            assertEquals("银行退款短信不应硬编码为收入", 0, refund.direction);
        }
        SmsRuleEngine.Match loanRepay = SmsRuleEngine.matchWithRules(loaded,
                "【小米随星借】您已成功还款1000.00元。");
        assertNotNull(loanRepay);
        assertEquals(2, loanRepay.direction);

        SmsRuleEngine.Match eZhaoDai = SmsRuleEngine.matchWithRules(loaded,
                "尊敬的客户【招商银行】您申请的e招贷5000.00元已转入尾号1234储蓄卡中。");
        assertNotNull(eZhaoDai);
        assertEquals(2, eZhaoDai.direction);
        for (int i = 0; i < arr.length(); i++) {
            org.json.JSONObject o = arr.getJSONObject(i);
            String r = o.optString("r", "");
            String s = o.optString("s", "");
            int d = o.optInt("d", -1);
            if (!r.isEmpty()) {
                assertFalse("退款规则不应为 d=1: " + s, s.contains("退款") && d == 1);
                assertFalse("还款规则不应为 d=0: " + s, (s.contains("还款") || s.contains("还贷") || s.contains("归还")) && d == 0);
                assertFalse("不应残留 d=3: " + s, d == 3);
            }
        }
    }

    // ==================== 常量与规则属性 ====================

    @Test
    public void maxAmountConstant() {
        assertEquals(9999999.0d, SmsRuleEngine.MAX_AMOUNT, 0.001d);
    }

    @Test
    public void rule_isFilterDetection() {
        SmsRuleEngine.Rule parse = rule("建设银行", 0, "1;d;a;i", "模板");
        assertFalse("r 非空不是过滤规则", parse.isFilter());

        SmsRuleEngine.Rule filter = rule("", 0, "", "模板");
        assertTrue("r 为空是过滤规则", filter.isFilter());

        SmsRuleEngine.Rule blank = rule("", 0, "   ", "模板");
        assertTrue("r 全空白也算过滤规则", blank.isFilter());
    }
}
