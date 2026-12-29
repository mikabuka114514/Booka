package com.example.budgetapp.validation;

import androidx.annotation.Nullable;

import com.example.budgetapp.database.Transaction;

/**
 * 记账草稿、类型转换与负债/借出待结清项的集中校验策略。
 * 各入口只负责收集表单值，错误文案与判定顺序统一在这里维护。
 */
public final class OpenItemValidationPolicy {

    public static final String ERROR_TRANSFER_CONVERT =
            "转账记录不支持在此改为收支，请先删除原转账（将自动退回双边余额）后再记一笔";
    public static final String ERROR_INVALID_AMOUNT = "请输入有效金额";
    public static final String ERROR_CUSTOM_CATEGORY = "请输入自定义分类";
    public static final String ERROR_TARGET_OBJECT = "请输入负债/借出对象";
    public static final String ERROR_AA_LEDGER = "AA 账本仅支持记录支出";
    public static final String ERROR_UNSUPPORTED_TYPE = "不支持的账单类型";
    public static final String ERROR_NO_SETTLEMENT_ASSET = "请先添加普通资产账户";

    private OpenItemValidationPolicy() {
    }

    /**
     * 校验既有账单能否被转换为目标类型。targetType 传 -1 表示只做类型排除校验。
     */
    @Nullable
    public static String validateConvertibleFromTransaction(@Nullable Transaction existing, int targetType) {
        if (existing != null && existing.type == 2) {
            return ERROR_TRANSFER_CONVERT;
        }
        if (targetType != -1 && !isSupportedType(targetType)) {
            return ERROR_UNSUPPORTED_TYPE;
        }
        return null;
    }

    /**
     * 新建/编辑草稿保存前的统一校验：金额、自定义分类、负债借出对象，最后是 AA 账本类型限制。
     */
    @Nullable
    public static String validateDraftForSave(int txType, @Nullable Double amount,
                                              @Nullable String selectedCategory,
                                              @Nullable String customCategoryText,
                                              @Nullable String targetObjectText,
                                              boolean isAaTargetLedger) {
        if (amount == null || amount <= 0.0) {
            return ERROR_INVALID_AMOUNT;
        }
        if (!isSupportedType(txType)) {
            return ERROR_UNSUPPORTED_TYPE;
        }
        if (txType != 3 && txType != 4 && "自定义".equals(selectedCategory)) {
            if (safeTrim(customCategoryText).isEmpty()) {
                return ERROR_CUSTOM_CATEGORY;
            }
        }
        if (txType == 3 || txType == 4) {
            if (safeTrim(targetObjectText).isEmpty()) {
                return ERROR_TARGET_OBJECT;
            }
        }
        if (isAaTargetLedger && txType != 0) {
            return ERROR_AA_LEDGER;
        }
        return null;
    }

    /**
     * 目标账本为 AA 账本时只允许记录支出。
     */
    @Nullable
    public static String validateTargetLedger(int txType, boolean isAaTargetLedger) {
        if (isAaTargetLedger && txType != 0) {
            return ERROR_AA_LEDGER;
        }
        return null;
    }

    /**
     * 负债/借出待结清项结清时的统一校验：必须先有可用的结算账户，且金额有效。
     */
    @Nullable
    public static String validateSettlement(boolean hasSettlementAsset, @Nullable Double amount) {
        if (!hasSettlementAsset) {
            return ERROR_NO_SETTLEMENT_ASSET;
        }
        if (amount == null || amount <= 0.0) {
            return ERROR_INVALID_AMOUNT;
        }
        return null;
    }

    private static boolean isSupportedType(int txType) {
        return txType == 0 || txType == 1 || txType == 3 || txType == 4;
    }

    private static String safeTrim(@Nullable String value) {
        return value == null ? "" : value.trim();
    }
}
