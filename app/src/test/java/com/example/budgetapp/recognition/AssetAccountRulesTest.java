package com.example.budgetapp.recognition;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 资产账户识别规则回归：支付宝/微信账单里的组合支付方式、红包立减券、钱包别名与银行卡尾号。
 */
public class AssetAccountRulesTest {

    @Test
    public void alipayCombinedPaymentMethodsMapToSingleWallet() {
        // 截图里的脏账户来源：支付宝「收/付款方式」把营销优惠拼在资产名后面
        assertEquals("支付宝余额", canonical("账户余额&碰友日立减", "alipay"));
        assertEquals("支付宝余额", canonical("账户余额&闪购支付红包", "alipay"));
        assertEquals("支付宝余额", canonical("账户余额&支付宝打车券", "alipay"));
        assertEquals("支付宝余额", canonical("账户余额&红包", "alipay"));
        assertEquals("支付宝余额", canonical("账户余额&支付宝减减卡", "alipay"));
        assertEquals("支付宝余额", canonical("账户余额&阿宝专享", "alipay"));
        assertEquals("支付宝余额", canonical("账户余额(个人余额)", "alipay"));
        assertEquals("支付宝余额", canonical("余额", "alipay"));
        assertEquals("余额宝", canonical("余额宝&红包&现金抵价券", "alipay"));
        assertEquals("网商银行储蓄卡(8853)", canonical("网商银行储蓄卡(8853)&网商银行支付红包", "alipay"));
        assertEquals("数字人民币", canonical("数字人民币立减", "alipay"));
    }

    @Test
    public void wechatAndWalletAliasesUseCanonicalNames() {
        assertEquals("微信零钱", canonical("零钱", "wechat"));
        assertEquals("微信零钱", canonical("微信零钱", "wechat"));
        assertEquals("微信零钱通", canonical("零钱通", "wechat"));
        assertEquals("微信零钱通", canonical("微信零钱通", "wechat"));
        assertEquals("微信零钱", canonical("零钱&红包", "wechat"));
        assertEquals("花呗", canonical("花呗分期", "alipay"));
        assertEquals("花呗", canonical("花呗分期免息", "alipay"));
        assertEquals("花呗", canonical("花呗(分12期免息)", "alipay"));
        assertEquals("京东白条", canonical("白条", ""));
        assertEquals("京东白条", canonical("临近还款 京东白条", "jd_mall"));
        assertEquals("京东白条", canonical("临近还款京东白条", "jd_mall"));
        assertEquals("京东白条", canonical("临近还款 京东白条(分6期免息)", "jd_mall"));
        assertEquals("京东白条", canonical("临近还款 京东白条（分12期）", "jd_mall"));
        assertEquals("京东白条", canonical("京东白条(分3期免息)", "jd_mall"));
        assertEquals("京东白条", canonical("京东白条(6期)", "jd_mall"));
        assertEquals("京东白条", canonical("京东白条分6期免息", "jd_mall"));
        assertEquals("京东白条", canonical("京东白条分6期", "jd_mall"));
        assertEquals("支付宝余额", canonical("支付宝", "alipay"));
        assertEquals("微信零钱", canonical("微信支付", "taobao"));
    }

    @Test
    public void bankCardsKeepNameAndTailButDropPromotions() {
        assertEquals("招商银行信用卡(1234)", canonical("招商银行信用卡(1234)&红包", "wechat"));
        assertEquals("招商银行信用卡(1234)", canonical("招商银行信用卡（尾号1234）", "wechat"));
        assertEquals("招商银行信用卡(1234)", canonical("招商银行信用卡(1234)", "wechat"));
        assertEquals("招商银行信用卡(1234)", canonical("招商银行信用卡(1234)(分6期免息)", "jd_mall"));
        assertEquals("中国农业银行储蓄卡(4085)", canonical("农业银行储蓄卡(4085)", "wechat"));
    }

    @Test
    public void promoOnlyPaymentMethodsNeverCreateAssets() {
        assertEquals("", canonical("支付宝打车券", "alipay"));
        assertEquals("", canonical("阿宝专享", "alipay"));
        assertEquals("", canonical("红包", "wechat"));
        assertEquals("", canonical("现金抵价券", "alipay"));
        assertEquals("", canonical("闪购支付红包", "alipay"));
        assertEquals("", canonical("/", "alipay"));
        assertEquals("", canonical("", "alipay"));
        assertEquals("", canonical(null, "alipay"));
        assertEquals("", canonical("余额宝红包", "alipay"));
    }

    @Test
    public void matchingPrefersCleanAliasAndIgnoresLegacyJunkAccounts() {
        // 已有规范账户直接命中
        assertEquals(1, index("账户余额&碰友日立减", "alipay", "现金", "支付宝余额"));
        // 已有用户自定义的「账户余额」也能命中
        assertEquals(0, index("账户余额&碰友日立减", "alipay", "账户余额", "现金"));
        // 已有微信「零钱」账户能对上「零钱&红包」
        assertEquals(0, index("零钱&红包", "wechat", "微信零钱", "余额宝"));
        assertEquals(0, index("零钱", "wechat", "微信零钱"));
        assertEquals(1, index("微信支付", "taobao", "支付宝余额", "微信零钱"));
        // 京东白条去除「临近还款」标签与分期后缀后应命中已有账户
        assertEquals(0, index("临近还款 京东白条(分6期免息)", "jd_mall", "京东白条", "微信零钱"));
        assertEquals(0, index("临近还款 京东白条", "jd_mall", "京东白条", "现金"));
        // 旧版导入留下的脏账户不参与匹配，避免新账单继续挂在脏账户上
        assertEquals(-1, index("账户余额&碰友日立减", "alipay", "账户余额&碰友日立减"));
        assertEquals(-1, index("数字人民币立减", "alipay", "数字人民币立减"));
    }

    @Test
    public void matchingDoesNotCrossWalletsOrDifferentCardTails() {
        // 旧版双向 contains 会把「余额」配到「余额宝」
        assertEquals(-1, index("余额宝", "alipay", "余额", "现金"));
        assertEquals(-1, index("余额", "alipay", "余额宝", "现金"));
        // 旧版会把不同尾号的同一银行信用卡混在一起
        assertEquals(-1, index("招商银行信用卡(5678)", "wechat", "招商银行信用卡(1234)"));
        // 没有尾号的通用账户可以与带尾号的卡匹配
        assertEquals(0, index("招商银行信用卡(1234)", "wechat", "招商银行信用卡"));
        assertEquals(0, index("招商银行信用卡", "wechat", "招商银行信用卡(1234)"));
        // 有两张同银行不同尾号的卡时，不带尾号的不做猜测
        assertEquals(-1, index("招商银行信用卡", "wechat", "招商银行信用卡(1234)", "招商银行信用卡(5678)"));
        // 不同卡种不匹配
        assertEquals(-1, index("招商银行储蓄卡(1234)", "wechat", "招商银行信用卡"));
        // 银行简称规范化后匹配
        assertEquals(0, index("招商银行信用卡(1234)", "wechat", "招行信用卡(1234)"));
    }

    @Test
    public void normalizeTextStripsGenericParensButKeepsTailDigits() {
        assertEquals("账户余额", AssetAccountRules.normalizeText("账户余额（个人余额）"));
        assertEquals("招商银行信用卡(1234)", AssetAccountRules.normalizeText("招商银行信用卡(尾号1234)"));
        assertEquals("零钱通", AssetAccountRules.normalizeText("零钱通(推荐)"));
        assertEquals("京东白条", AssetAccountRules.normalizeText("临近还款 京东白条(分6期免息)"));
        assertEquals("招商银行信用卡(1234)", AssetAccountRules.normalizeText("招商银行信用卡（尾号1234）(分6期免息)"));
        assertTrue(AssetAccountRules.normalizeText("余额宝&红包").contains("&"));
    }

    private static String canonical(String raw, String channel) {
        return AssetAccountRules.canonicalAssetName(raw, channel);
    }

    private static int index(String raw, String channel, String... existing) {
        return AssetAccountRules.findExistingAssetIndex(raw, channel,
                existing == null ? Collections.<String>emptyList() : Arrays.asList(existing));
    }
}