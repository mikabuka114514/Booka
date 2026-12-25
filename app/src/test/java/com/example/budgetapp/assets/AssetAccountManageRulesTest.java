package com.example.budgetapp.assets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class AssetAccountManageRulesTest {

    @Test
    public void canSetDefaultPayment_onlyAssetAndLiability() {
        assertTrue(AssetAccountManageRules.canSetDefaultPayment(0));
        assertTrue(AssetAccountManageRules.canSetDefaultPayment(1));
        assertFalse(AssetAccountManageRules.canSetDefaultPayment(2));
        assertFalse(AssetAccountManageRules.canSetDefaultPayment(3));
        assertFalse(AssetAccountManageRules.canSetDefaultPayment(4));
    }

    @Test
    public void actionMenu_labelsAndCodesAlignForAllTypes() {
        for (int type = 0; type <= 4; type++) {
            for (boolean isDefault : new boolean[]{false, true}) {
                String[] labels = AssetAccountManageRules.buildActionLabels(type, isDefault);
                int[] codes = AssetAccountManageRules.buildActionCodes(type);
                assertEquals(labels.length, codes.length);
                // 弹窗自带「取消」，业务菜单里不能重复放取消
                for (String label : labels) {
                    assertFalse(label.contains("取消默认") && type >= 2);
                    assertTrue(!label.equals("取消"));
                }
                assertEquals("第一项应为重命名", AssetAccountManageRules.ACTION_RENAME, codes[0]);
                assertEquals("最后一项应为删除", AssetAccountManageRules.ACTION_DELETE,
                        AssetAccountManageRules.resolveAction(codes, codes.length - 1));

                if (AssetAccountManageRules.canSetDefaultPayment(type)) {
                    assertEquals(5, labels.length);
                    assertEquals(isDefault ? "取消默认支付项" : "设为默认支付项", labels[3]);
                    assertEquals(AssetAccountManageRules.ACTION_TOGGLE_DEFAULT,
                            AssetAccountManageRules.resolveAction(codes, 3));
                    assertEquals(AssetAccountManageRules.ACTION_DELETE,
                            AssetAccountManageRules.resolveAction(codes, 4));
                } else {
                    assertEquals(4, labels.length);
                    assertEquals(AssetAccountManageRules.ACTION_DELETE,
                            AssetAccountManageRules.resolveAction(codes, 3));
                }
            }
        }
        assertEquals(-1, AssetAccountManageRules.resolveAction(new int[]{1, 5}, -1));
        assertEquals(-1, AssetAccountManageRules.resolveAction(new int[]{1, 5}, 2));
        assertEquals(-1, AssetAccountManageRules.resolveAction(null, 0));
    }

    @Test
    public void validateRename_trimsAndRejectsInvalidInput() {
        List<AssetAccountManageRules.RenameCandidate> list = new ArrayList<>();
        list.add(new AssetAccountManageRules.RenameCandidate(1, "支付宝", 0));
        list.add(new AssetAccountManageRules.RenameCandidate(2, "微信钱包", 0));
        list.add(new AssetAccountManageRules.RenameCandidate(3, "微信钱包", 1)); // 不同类型同名允许

        assertNotNull(AssetAccountManageRules.validateRename(null, "支付宝", 1, 0, list));
        assertNotNull(AssetAccountManageRules.validateRename("   ", "支付宝", 1, 0, list));
        assertNotNull(AssetAccountManageRules.validateRename("新\n名称", "支付宝", 1, 0, list));
        assertNotNull(AssetAccountManageRules.validateRename("名称未变化测试", "名称未变化测试", 1, 0, list));
        assertEquals("名称未变化", AssetAccountManageRules.validateRename(" 支付宝 ", "支付宝", 1, 0, list));

        String forty = repeat('卡', AssetAccountManageRules.MAX_NAME_LENGTH);
        assertNull(AssetAccountManageRules.validateRename("  " + forty + "  ", "支付宝", 1, 0, list));
        String fortyOne = forty + "卡";
        assertNotNull(AssetAccountManageRules.validateRename(fortyOne, "支付宝", 1, 0, list));
    }

    @Test
    public void validateRename_rejectsDuplicateSameTypeOnly() {
        List<AssetAccountManageRules.RenameCandidate> list = Arrays.asList(
                new AssetAccountManageRules.RenameCandidate(1, "支付宝", 0),
                new AssetAccountManageRules.RenameCandidate(2, "招商储蓄", 0),
                new AssetAccountManageRules.RenameCandidate(3, "招商储蓄", 1),
                new AssetAccountManageRules.RenameCandidate(4, "BankCard", 0),
                new AssetAccountManageRules.RenameCandidate(5, "花呗", 1)
        );
        // 同类型重名拦截（忽略大小写和首尾空格）
        assertNotNull(AssetAccountManageRules.validateRename(" 招商储蓄 ", "支付宝", 1, 0, list));
        assertNotNull(AssetAccountManageRules.validateRename("bankcard", "支付宝", 1, 0, list));
        assertNotNull(AssetAccountManageRules.validateRename("招商储蓄", "花呗", 5, 1, list));
        // 不同类型同名允许（「花呗」仅在 type=1 存在，type=0 账户可改名为花呗）
        assertNull(AssetAccountManageRules.validateRename("花呗", "支付宝", 1, 0, list));
        assertNull(AssetAccountManageRules.validateRename("招商储蓄", "花呗", 6, 2, list));
        // 自己改成其它类型已有但本类型未占用的名字允许
        assertNull(AssetAccountManageRules.validateRename("新卡名", "支付宝", 1, 0, list));
    }

    @Test
    public void buildDeleteSummary_warnsAboutDefaultWhenApplicable() {
        String normal = AssetAccountManageRules.buildDeleteSummary("零钱", false);
        assertTrue(normal.contains("零钱"));
        assertFalse(normal.contains("自动取消默认"));
        String def = AssetAccountManageRules.buildDeleteSummary("零钱", true);
        assertTrue(def.contains("自动取消默认"));
        assertFalse(AssetAccountManageRules.buildDeleteSummary("", false).isEmpty());
    }

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) sb.append(c);
        return sb.toString();
    }
}
