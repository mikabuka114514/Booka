package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link AutoTrackPackagePolicy} 宽松智能白名单策略单测。
 */
public class AutoTrackPackagePolicyTest {

    @Test
    public void registeredChannelsAndQwen_areAllowedAndFast() {
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.eg.android.AlipayGphone", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.tencent.mm", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.sankuai.meituan", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.aliyun.tongyi", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isFastChannel("com.eg.android.AlipayGphone"));
        assertTrue(AutoTrackPackagePolicy.isFastChannel("com.aliyun.tongyi"));
    }

    @Test
    public void bankAndFinancePackages_areAllowedAutomatically() {
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.icbc", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.chinamworld.main", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "cmb.pb", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.bankofbeijing.mobilebanking", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.example.bank.app", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.example.wallet.app", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.evil.fakebank", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.evil.payapp", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.ccb.other", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.unionpay.fake", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.tencent.mobileqq.fake", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isFastChannel("com.bankofbeijing.mobilebanking"));
        assertFalse(AutoTrackPackagePolicy.isFastChannel("com.ccb.other"));
    }

    @Test
    public void extraAllowlist_allowsQqAndTravelApps() {
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.tencent.mobileqq", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.sdu.didi.psnger", Collections.emptySet(), false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.autonavi.minimap", Collections.emptySet(), false));
    }

    @Test
    public void unrelatedApps_areBlockedUnlessUserAllowlistedOrRuleBound() {
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.app.market", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.hypergryph.skland", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "fork.risin42.nagramx", Collections.emptySet(), false));
        assertFalse(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.google.android.apps.antigravity", Collections.emptySet(), false));

        Set<String> custom = new HashSet<>();
        custom.add("com.custom.shop");
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.custom.shop", custom, false));
        assertTrue(AutoTrackPackagePolicy.isAllowedInAllowlistMode(
                "com.hypergryph.skland", Collections.emptySet(), true));
        assertEquals("内置渠道", AutoTrackPackagePolicy.allowlistReason(
                "com.eg.android.AlipayGphone", Collections.emptySet(), false));
        assertEquals("银行·金融", AutoTrackPackagePolicy.allowlistReason(
                "com.bankofbeijing.mobilebanking", Collections.emptySet(), false));
        assertEquals("常见兜底", AutoTrackPackagePolicy.allowlistReason(
                "com.tencent.mobileqq", Collections.emptySet(), false));
        assertEquals("规则绑定", AutoTrackPackagePolicy.allowlistReason(
                "com.hypergryph.skland", Collections.emptySet(), true));
        assertEquals("已自选", AutoTrackPackagePolicy.allowlistReason(
                "com.custom.shop", custom, false));
        assertEquals("", AutoTrackPackagePolicy.allowlistReason(
                "com.app.market", Collections.emptySet(), false));
    }
}
