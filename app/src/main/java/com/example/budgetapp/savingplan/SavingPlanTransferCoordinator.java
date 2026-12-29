package com.example.budgetapp.savingplan;

import android.content.Context;

import androidx.annotation.Nullable;

import com.example.budgetapp.database.AssetAccount;

/**
 * 存钱计划页面与 {@link SavingPlanManager} 之间的协调层：
 * 统一组装存取确认参数、校验页面输入与真实转账账户条件，并复用同一套交易备注模板。
 */
public final class SavingPlanTransferCoordinator {

    public static final String ERROR_INVALID_AMOUNT = "请输入大于 0 且最多两位小数的金额";
    public static final String ERROR_NO_PENDING_PERIOD = "当前计划没有待存入的固定期数";
    public static final String ERROR_WITHDRAW_EXCEEDS_SAVED = "取出金额不能超过计划已存金额";
    public static final String ERROR_TRANSFER_NOT_READY = "账户不满足真实转账条件";

    public static final class ConfirmRequest {
        public final int planId;
        public final int periodIndex;
        public final long amountCents;
        public final int direction;
        public final long occurredAt;
        public final boolean useTransfer;
        public final long ledgerId;
        public final String note;

        ConfirmRequest(int planId, int periodIndex, long amountCents, int direction,
                       long occurredAt, boolean useTransfer, long ledgerId, String note) {
            this.planId = planId;
            this.periodIndex = periodIndex;
            this.amountCents = amountCents;
            this.direction = direction;
            this.occurredAt = occurredAt;
            this.useTransfer = useTransfer;
            this.ledgerId = ledgerId;
            this.note = note == null ? "" : note;
        }
    }

    public static final class Validation {
        @Nullable
        public final String error;
        @Nullable
        public final ConfirmRequest request;

        private Validation(@Nullable String error, @Nullable ConfirmRequest request) {
            this.error = error;
            this.request = request;
        }

        public boolean isValid() {
            return error == null && request != null;
        }
    }

    private SavingPlanTransferCoordinator() {
    }

    public static boolean isEligibleTransferType(int type) {
        return type == 0 || type == 3;
    }

    /**
     * 仅校验转账账户的类型、互斥与币种，和保存前的快速提示保持一致。
     */
    @Nullable
    public static String transferAccountIssue(@Nullable AssetAccount source, @Nullable AssetAccount target) {
        if (source == null || target == null) {
            return "该计划未设置有效的转账账户";
        }
        if (!isEligibleTransferType(source.type) || !isEligibleTransferType(target.type)) {
            return "真实转账仅支持资产或理财账户";
        }
        if (source.id == target.id) {
            return "转出账户和转入账户必须不同";
        }
        if (!normalizeCurrencySymbol(source.currencySymbol)
                .equals(normalizeCurrencySymbol(target.currencySymbol))) {
            return "两个账户的币种不同";
        }
        return null;
    }

    /**
     * 存取交易备注模板，供真实转账流水与测试共用。
     */
    public static String composeTransferNote(@Nullable String planName, @Nullable String fromName,
                                             @Nullable String toName, int direction,
                                             @Nullable String note) {
        StringBuilder text = new StringBuilder("存钱计划「")
                .append(safeTrim(planName))
                .append("」：")
                .append(safeTrim(fromName))
                .append(" → ")
                .append(safeTrim(toName));
        if (direction == -1) {
            text.append("（取出）");
        }
        String trimmedNote = safeTrim(note);
        if (!trimmedNote.isEmpty()) {
            text.append("；").append(trimmedNote);
        }
        return text.toString();
    }

    /**
     * 校验页面输入的存取草稿，顺序与页面原有提示保持一致。
     */
    @Nullable
    public static String validateConfirm(int direction, long amountCents, boolean flexible,
                                         int nextPeriodIndex, boolean hasPendingPeriod,
                                         long savedCents, boolean useTransfer,
                                         @Nullable String transferIssue) {
        if (amountCents <= 0L) {
            return ERROR_INVALID_AMOUNT;
        }
        if (direction == 1 && !flexible && !hasPendingPeriod) {
            return ERROR_NO_PENDING_PERIOD;
        }
        if (direction == -1 && amountCents > savedCents) {
            return ERROR_WITHDRAW_EXCEEDS_SAVED;
        }
        if (useTransfer && transferIssue != null) {
            return transferIssue;
        }
        return null;
    }

    /**
     * 生成可直接交给 {@link SavingPlanManager#confirmEntry} 的请求参数。
     */
    public static Validation prepareConfirm(int planId, int direction, long amountCents,
                                            boolean flexible, int nextPeriodIndex,
                                            boolean hasPendingPeriod, long savedCents,
                                            boolean useTransfer, long occurredAt, long ledgerId,
                                            @Nullable String note, @Nullable String transferIssue) {
        String error = validateConfirm(direction, amountCents, flexible, nextPeriodIndex,
                hasPendingPeriod, savedCents, useTransfer, transferIssue);
        if (error != null) {
            return new Validation(error, null);
        }
        int periodIndex = direction == 1 && !flexible ? nextPeriodIndex : 0;
        ConfirmRequest request = new ConfirmRequest(planId, periodIndex, amountCents, direction,
                occurredAt, useTransfer, ledgerId, safeTrim(note));
        return new Validation(null, request);
    }

    public static void confirm(Context context, ConfirmRequest request,
                               @Nullable SavingPlanManager.Callback callback) {
        SavingPlanManager.getInstance(context).confirmEntry(
                request.planId,
                request.periodIndex,
                request.amountCents,
                request.direction,
                request.occurredAt,
                request.useTransfer,
                request.ledgerId,
                request.note,
                callback
        );
    }

    private static String normalizeCurrencySymbol(@Nullable String symbol) {
        String trimmed = safeTrim(symbol);
        return trimmed.isEmpty() ? SavingPlanCalculator.DEFAULT_CURRENCY : trimmed;
    }

    private static String safeTrim(@Nullable String value) {
        return value == null ? "" : value.trim();
    }
}
