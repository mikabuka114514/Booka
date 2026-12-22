package com.example.budgetapp.util.autotrack;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BankAppCatalogTest {

    @Test
    public void resolvesMajorBankPackagesToReadableNames() {
        assertEquals("中国工商银行", BankAppCatalog.displayName("com.icbc"));
        assertEquals("中国农业银行", BankAppCatalog.displayName("com.android.bankabc"));
        assertEquals("中国银行", BankAppCatalog.displayName("com.chinamworld.bocmbci"));
        assertEquals("中国建设银行", BankAppCatalog.displayName("com.chinamworld.main"));
        assertEquals("交通银行", BankAppCatalog.displayName("com.bankcomm.Bankcomm"));
        assertEquals("邮储银行", BankAppCatalog.displayName("com.yitong.mbank.psbc"));
        assertEquals("招商银行", BankAppCatalog.displayName("cmb.pb"));
        assertEquals("招商银行掌上生活",
                BankAppCatalog.displayName("com.cmbchina.ccd.pluto.cmbActivity"));
        assertEquals("浦发银行", BankAppCatalog.displayName("cn.com.spdb.mobilebank.per"));
        assertEquals("平安口袋银行", BankAppCatalog.displayName("com.pingan.paces.ccms"));
    }

    @Test
    public void resolvesJointStockCityAndOnlineBanks() {
        assertEquals("兴业银行", BankAppCatalog.displayName("com.cib.cibmb"));
        assertEquals("广发银行", BankAppCatalog.displayName("com.cgbchina.xpt"));
        assertEquals("华夏银行", BankAppCatalog.displayName("com.hxb.mobile.client"));
        assertEquals("民生银行", BankAppCatalog.displayName("cn.com.cmbc.newmbank"));
        assertEquals("光大银行", BankAppCatalog.displayName("com.cebbank.mobile.cemb"));
        assertEquals("中信银行", BankAppCatalog.displayName("com.ecitic.bank.mobile"));
        assertEquals("北京银行", BankAppCatalog.displayName("com.bankofbeijing.mobilebanking"));
        assertEquals("上海银行", BankAppCatalog.displayName("cn.com.shbank.mper"));
        assertEquals("江苏银行", BankAppCatalog.displayName("cn.jsb.china"));
        assertEquals("宁波银行", BankAppCatalog.displayName("com.nbbank"));
        assertEquals("南京银行", BankAppCatalog.displayName("cn.com.njcb.android.mobilebank"));
        assertEquals("杭州银行", BankAppCatalog.displayName("cn.com.hzb.mobilebank.per"));
        assertEquals("徽商银行", BankAppCatalog.displayName("com.hsbank.mobilebank"));
        assertEquals("微众银行", BankAppCatalog.displayName("com.webank.wemoney"));
        assertEquals("网商银行", BankAppCatalog.displayName("com.mybank.android.phone"));
    }

    @Test
    public void unknownPackageIsNotForcedIntoBankCatalog() {
        assertNull(BankAppCatalog.displayName("com.example.unknown"));
        assertNull(BankAppCatalog.displayName(null));
        assertFalse(BankAppCatalog.isBankApp("com.example.unknown"));
        assertTrue(BankAppCatalog.isBankApp("com.icbc"));
        // 仅用于名称映射，不是 ChannelRegistry 白名单：未注册渠道仍走 channel == null 通用规则。
        assertNull(ChannelRouter.route("com.icbc", "com.icbc.activity.MainActivity"));
    }
}