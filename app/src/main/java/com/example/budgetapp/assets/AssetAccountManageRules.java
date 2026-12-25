package com.example.budgetapp.assets;

import java.util.ArrayList;
import java.util.List;

/**
 * 资产页账户管理动作规则（重命名 / 选择卡面 / 编辑详情 / 默认支付项 / 删除）。
 * 纯 JVM 实现，不引用 Android 类，便于本地单元测试直接验证。
 */
public final class AssetAccountManageRules {
    private AssetAccountManageRules() {
    }

    public static final int MAX_NAME_LENGTH = 40;

    public static final int ACTION_RENAME = 1;
    public static final int ACTION_CARD_FACE = 2;
    public static final int ACTION_EDIT = 3;
    public static final int ACTION_TOGGLE_DEFAULT = 4;
    public static final int ACTION_DELETE = 5;

    public static boolean canSetDefaultPayment(int accountType) {
        return accountType == 0 || accountType == 1;
    }

    /**
     * 传给 MiuixDialogHelper.showActionMenuDialog 的菜单标签（不包含「取消」，弹窗自带取消按钮）。
     */
    public static String[] buildActionLabels(int accountType, boolean isDefault) {
        List<String> labels = new ArrayList<>();
        labels.add("重命名");
        labels.add("选择卡面");
        labels.add("编辑账户详情");
        if (canSetDefaultPayment(accountType)) {
            labels.add(isDefault ? "取消默认支付项" : "设为默认支付项");
        }
        labels.add("删除账户");
        return labels.toArray(new String[0]);
    }

    /**
     * 与 {@link #buildActionLabels(int, boolean)} 下标一一对应的动作编码。
     */
    public static int[] buildActionCodes(int accountType) {
        List<Integer> codes = new ArrayList<>();
        codes.add(ACTION_RENAME);
        codes.add(ACTION_CARD_FACE);
        codes.add(ACTION_EDIT);
        if (canSetDefaultPayment(accountType)) {
            codes.add(ACTION_TOGGLE_DEFAULT);
        }
        codes.add(ACTION_DELETE);
        int[] result = new int[codes.size()];
        for (int i = 0; i < codes.size(); i++) {
            result[i] = codes.get(i);
        }
        return result;
    }

    public static int resolveAction(int[] codes, int dialogIndex) {
        if (codes == null || dialogIndex < 0 || dialogIndex >= codes.length) {
            return -1;
        }
        return codes[dialogIndex];
    }

    public static final class RenameCandidate {
        public final int id;
        public final String name;
        public final int type;

        public RenameCandidate(int id, String name, int type) {
            this.id = id;
            this.name = name;
            this.type = type;
        }
    }

    /**
     * 校验重命名输入：返回 null 表示可保存，否则返回用户可读的错误提示。
     * 与现有资产编辑器一致只更新 asset_accounts.name，不批量改写历史账单备注，避免误改普通消费备注。
     */
    public static String validateRename(String rawInput, String currentName, int accountId, int accountType,
                                        List<RenameCandidate> existingAccounts) {
        if (rawInput == null) {
            return "名称不能为空";
        }
        String trimmed = rawInput.trim();
        if (trimmed.isEmpty()) {
            return "名称不能为空";
        }
        if (trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0) {
            return "名称不能包含换行";
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            return "名称最长 " + MAX_NAME_LENGTH + " 个字符";
        }
        String old = currentName == null ? "" : currentName.trim();
        if (trimmed.equals(old)) {
            return "名称未变化";
        }
        if (existingAccounts != null) {
            for (RenameCandidate c : existingAccounts) {
                if (c == null || c.id == accountId || c.type != accountType) {
                    continue;
                }
                String other = c.name == null ? "" : c.name.trim();
                if (other.equalsIgnoreCase(trimmed)) {
                    return "同类型下已存在同名账户「" + trimmed + "」";
                }
            }
        }
        return null;
    }

    public static String buildDeleteSummary(String accountName, boolean isDefaultPayment) {
        String name = accountName == null || accountName.trim().isEmpty() ? "该账户" : accountName.trim();
        String base = "确定删除「" + name + "」？相关账单可能无法正确显示关联账户，且账户数据删除后无法恢复。";
        if (isDefaultPayment) {
            base += "\n该账户当前是默认支付项，删除后将自动取消默认。";
        }
        return base;
    }
}
