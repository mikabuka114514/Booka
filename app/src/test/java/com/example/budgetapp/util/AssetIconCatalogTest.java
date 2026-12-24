package com.example.budgetapp.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.example.budgetapp.R;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 资产预设图标目录与 AssetIconHelper 预设编码的纯 JVM 单元测试。
 * 校验扩充后的图标分组（含 iCost 扩充图标）、银行列表、key 映射、自动匹配与存储格式。
 */
public class AssetIconCatalogTest {

    private static List<String> labelsOf(AssetIconCatalog.IconGroup group) {
        List<String> labels = new ArrayList<>();
        for (AssetIconCatalog.IconOption option : group.icons) {
            labels.add(option.label);
        }
        return labels;
    }

    private static AssetIconCatalog.IconOption findInGroup(String groupTitle, String label) {
        for (AssetIconCatalog.IconGroup group : AssetIconCatalog.GROUPS) {
            if (!group.title.equals(groupTitle)) continue;
            for (AssetIconCatalog.IconOption option : group.icons) {
                if (option.label.equals(label)) return option;
            }
        }
        return null;
    }

    @Test
    public void groupOrderAndSizesMatchYimuIconPanel() {
        List<String> titles = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        for (AssetIconCatalog.IconGroup group : AssetIconCatalog.GROUPS) {
            titles.add(group.title);
            sizes.add(group.icons.size());
        }
        assertEquals(Arrays.asList("资金账户", "信贷账户", "充值账户", "投资理财", "二手货物", "债务"), titles);
        assertEquals(Arrays.asList(24, 13, 16, 15, 3, 3), sizes);
    }

    @Test
    public void groupLabelsMatchExpandedCatalog() {
        assertEquals(Arrays.asList("现金", "银行卡", "微信钱包", "支付宝", "数字人民币", "抖音钱包", "京东金融", "多多钱包", "QQ钱包", "云闪付", "小荷包", "美团钱包", "飞猪钱包", "饿了么钱包", "澳门钱包", "PayPal", "Apple ID", "LINE Pay", "PayPay", "TNG eWallet", "X Money", "PayMe", "亲情账户", "自定义"),
                labelsOf(AssetIconCatalog.GROUPS.get(0)));
        assertEquals(Arrays.asList("信用卡", "花呗", "白条", "美团月付", "抖音月付", "借呗", "京东金条", "微粒贷", "微信分付", "备用金", "抖音放心借", "贷款", "自定义"),
                labelsOf(AssetIconCatalog.GROUPS.get(1)));
        assertEquals(Arrays.asList("会员卡", "公交卡", "饭卡", "押金", "加油卡", "话费", "八达通", "Suica", "ICOCA", "PASMO", "Tmoney", "澳门通", "医保卡", "天猫超市卡", "京东E卡", "自定义"),
                labelsOf(AssetIconCatalog.GROUPS.get(2)));
        assertEquals(Arrays.asList("余额宝", "零钱通", "保险", "虚拟货币", "余利宝", "京东小金库", "腾讯理财通", "蚂蚁财富", "基金", "股票", "黄金", "定期存款", "公积金", "养老金", "自定义"),
                labelsOf(AssetIconCatalog.GROUPS.get(3)));
        assertEquals(Arrays.asList("房子", "车子", "自定义"),
                labelsOf(AssetIconCatalog.GROUPS.get(4)));
        assertEquals(Arrays.asList("应付款/借入", "应收款/借出", "报销账户"),
                labelsOf(AssetIconCatalog.GROUPS.get(5)));
    }

    @Test
    public void sharedBrandIconsMapToDedicatedIcons() {
        assertEquals("ic_asset_weilidai", findInGroup("信贷账户", "微粒贷").key);
        assertEquals("ic_asset_jiebei", findInGroup("信贷账户", "借呗").key);
        assertEquals("ic_asset_jdjintiao", findInGroup("信贷账户", "京东金条").key);
        assertEquals("ic_asset_douyinyuefu", findInGroup("信贷账户", "抖音月付").key);
        assertEquals("ic_asset_yuebao", findInGroup("投资理财", "余额宝").key);
        assertEquals("ic_asset_lingqiantong", findInGroup("投资理财", "零钱通").key);
        assertEquals("ic_asset_qita", findInGroup("资金账户", "自定义").key);
        assertEquals("ic_asset_qita", findInGroup("信贷账户", "自定义").key);
        assertEquals("ic_asset_qita", findInGroup("二手货物", "自定义").key);
        assertEquals("ic_asset_jieru", findInGroup("债务", "应付款/借入").key);
        assertEquals("ic_asset_jiechu", findInGroup("债务", "应收款/借出").key);
        assertEquals("ic_asset_baoxiao", findInGroup("债务", "报销账户").key);
    }

    @Test
    public void everyGroupIconOptionHasValidDrawableAndResolvesByKey() {
        for (AssetIconCatalog.IconGroup group : AssetIconCatalog.GROUPS) {
            for (AssetIconCatalog.IconOption option : group.icons) {
                assertNotNull(option.label, option.key);
                assertFalse(option.label.trim().isEmpty());
                assertTrue(option.key + " should be an app icon resource", option.key.startsWith("ic_asset_") || option.key.startsWith("ic_bank_"));
                assertTrue(option.key + " drawable id missing", option.iconRes != 0);
                assertNotNull("findByKey failed for " + option.key, AssetIconCatalog.findByKey(option.key));
                assertTrue(AssetIconCatalog.isKnownKey(option.key));
            }
        }
    }

    @Test
    public void bankCatalogCoversExpandedBanks() {
        assertEquals(144, AssetIconCatalog.BANKS.size());
        assertEquals("ic_bank_zhongguo", AssetIconCatalog.BANKS.get(0).key);
        assertEquals("中国银行", AssetIconCatalog.BANKS.get(0).label);
        assertEquals("ic_bank_zhaoshang", AssetIconCatalog.BANKS.get(1).key);
        assertEquals("招商银行", AssetIconCatalog.BANKS.get(1).label);

        Set<String> labels = new LinkedHashSet<>();
        Set<String> keys = new LinkedHashSet<>();
        for (AssetIconCatalog.IconOption bank : AssetIconCatalog.BANKS) {
            assertTrue("bank label empty", bank.label != null && !bank.label.trim().isEmpty());
            assertTrue("bank key must start with ic_bank_: " + bank.key, bank.key.startsWith("ic_bank_"));
            assertTrue("bank drawable missing: " + bank.key, bank.iconRes != 0);
            assertTrue("duplicate bank label: " + bank.label, labels.add(bank.label));
            assertTrue("duplicate bank key: " + bank.key, keys.add(bank.key));
            assertSame(bank, AssetIconCatalog.findByKey(bank.key));
        }
        List<String> mustContain = Arrays.asList(
                "中国银行", "招商银行", "工商银行", "农业银行", "建设银行", "邮政储蓄", "广发银行", "交通银行",
                "浦发银行", "中信银行", "民生银行", "华夏银行", "花旗银行", "恒丰银行", "光大银行", "杭州银行",
                "兴业银行", "浙商银行", "浙江农村信用社联合社", "北京银行", "汇丰银行", "平安银行", "微众银行",
                "上海农村商业银行", "重庆银行", "国家开发银行");
        for (String name : mustContain) {
            assertTrue("missing bank: " + name, labels.contains(name));
        }
        assertEquals("other uses generic bank card icon", "ic_asset_yinhangka", AssetIconCatalog.BANK_OTHER.key);
        assertEquals("其他", AssetIconCatalog.BANK_OTHER.label);
        assertTrue(AssetIconCatalog.BANK_OTHER.iconRes != 0);

        // 微众银行在银行列表中的名称应优先于信贷分组的「微粒贷」作为摘要名
        assertEquals("微众银行", AssetIconCatalog.findByKey("ic_bank_weizhong").label);
        // 通用银行卡图标不被「其他」覆盖
        assertEquals("银行卡", AssetIconCatalog.findByKey("ic_asset_yinhangka").label);
        // 去重后共 214 个预设 key
        assertEquals(214, AssetIconCatalog.allKeys().size());
        assertEquals(214, new HashSet<>(AssetIconCatalog.allKeys()).size());
    }

    @Test
    public void autoSuggestIconMatchesNamesAndFallbackByType() {
        assertEquals("preset:ic_bank_zhongguo", AssetIconHelper.suggestIcon("中行工资卡", 0));
        assertEquals("preset:ic_asset_zhifubao", AssetIconHelper.suggestIcon("我的支付宝", 0));
        assertEquals("preset:ic_asset_weixin", AssetIconHelper.suggestIcon("微信零钱", 0));
        assertEquals("preset:ic_asset_yuebao", AssetIconHelper.suggestIcon("余额宝攒着", 3));
        assertEquals("preset:ic_asset_huabei", AssetIconHelper.suggestIcon("花呗", 1));
        // 类型兜底：0 资金 → 银行卡；1/4 负债 → 信用卡；2 借出 → 借出；3 理财 → 基金
        assertEquals("preset:ic_asset_yinhangka", AssetIconHelper.suggestIcon("一些不知名账户", 0));
        assertEquals("preset:ic_asset_xinyongka", AssetIconHelper.suggestIcon("日常透支账户", 1));
        assertEquals("preset:ic_asset_xinyongka", AssetIconHelper.suggestIcon("", 4));
        assertEquals("preset:ic_asset_jiechu", AssetIconHelper.suggestIcon("借给同事的钱", 2));
        assertEquals("preset:ic_asset_jijin", AssetIconHelper.suggestIcon("", 3));
        assertEquals("preset:ic_asset_gupiao", AssetIconHelper.suggestIcon("股票组合", 3));
        assertEquals("preset:ic_asset_yinhangka", AssetIconHelper.suggestIcon("", 0));

        // 显式设置优先，空值走智能兜底
        assertEquals(AssetIconHelper.encodePresetIcon("ic_asset_xianjin"),
                AssetIconHelper.effectiveIcon(AssetIconHelper.encodePresetIcon("ic_asset_xianjin"), "支付宝", 1));
        assertEquals("preset:ic_asset_zhifubao", AssetIconHelper.effectiveIcon("", "支付宝", 1));
        assertEquals("preset:ic_asset_zhifubao", AssetIconHelper.effectiveIcon(null, "支付宝", 1));
    }

    @Test
    public void presetEncodingAndDescriptionRoundTrip() {
        assertEquals("preset:ic_asset_xianjin", AssetIconHelper.encodePresetIcon("ic_asset_xianjin"));
        assertEquals("preset:ic_bank_zhongguo", AssetIconHelper.encodePresetIcon(" ic_bank_zhongguo "));
        assertEquals("", AssetIconHelper.encodePresetIcon(null));
        assertEquals("", AssetIconHelper.encodePresetIcon("   "));

        String fundPreset = AssetIconHelper.encodePresetIcon("ic_asset_zhifubao");
        assertTrue(AssetIconHelper.isPresetIcon(fundPreset));
        assertTrue(AssetIconHelper.isPresetIcon("  " + fundPreset + "  "));
        assertFalse(AssetIconHelper.isPresetIcon("<svg viewBox=\"0 0 24 24\"></svg>"));
        assertFalse(AssetIconHelper.isPresetIcon(null));
        assertEquals("ic_asset_zhifubao", AssetIconHelper.presetKeyOf(fundPreset));
        assertNull(AssetIconHelper.presetKeyOf("<svg></svg>"));
        assertNull(AssetIconHelper.presetKeyOf(""));
        assertNull(AssetIconHelper.presetKeyOf(null));

        AssetIconCatalog.IconOption bank = AssetIconHelper.findPreset(AssetIconHelper.encodePresetIcon("ic_bank_zhongguo"));
        assertNotNull(bank);
        assertEquals("中国银行", bank.label);
        assertEquals(R.drawable.ic_bank_zhongguo, bank.iconRes);
        assertNull(AssetIconHelper.findPreset(AssetIconHelper.encodePresetIcon("ic_bank_not_exists")));
        assertNull(AssetIconHelper.findPreset("<svg></svg>"));

        assertTrue(AssetIconHelper.hasSvgIcon(fundPreset));
        assertTrue(AssetIconHelper.hasSvgIcon("<svg></svg>"));
        assertFalse(AssetIconHelper.hasSvgIcon(""));
        assertFalse(AssetIconHelper.hasSvgIcon(null));
        assertFalse("unknown preset key must not reserve icon space", AssetIconHelper.hasSvgIcon("preset:not_a_real_icon"));
    }

    @Test
    public void describeIconCoversEmptyCustomAndPresetStates() {
        assertEquals("未设置", AssetIconHelper.describeIcon(""));
        assertEquals("未设置", AssetIconHelper.describeIcon(null));
        assertEquals("未设置", AssetIconHelper.describeIcon("   "));
        assertEquals("已选择：现金", AssetIconHelper.describeIcon(AssetIconHelper.encodePresetIcon("ic_asset_xianjin")));
        assertEquals("已选择：中国银行", AssetIconHelper.describeIcon(AssetIconHelper.encodePresetIcon("ic_bank_zhongguo")));
        assertEquals("已选择：微众银行", AssetIconHelper.describeIcon(AssetIconHelper.encodePresetIcon("ic_bank_weizhong")));
        assertEquals("已设置自定义 SVG 图标", AssetIconHelper.describeIcon("<svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"8\"/></svg>"));
        assertEquals("未设置", AssetIconHelper.describeIcon("preset:broken_key"));
    }
}
