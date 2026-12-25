package com.example.budgetapp.transfer;

/**
 * type=2 转账对账户余额的纯计算规则（零 Android / Room 依赖，供 JVM 单测逐条锁定）。
 *
 * <p>与现有 FinanceViewModel.transferAsset、SelectToSpeakService.saveTransferToDatabase、
 * AccountFundLogCalculator 的方向约定完全一致：</p>
 * <ul>
 *   <li>转出账户：负债账户(type=1)转出使欠款/负债额增加(+out)，其余账户余额减少(-out)；</li>
 *   <li>转入账户：负债账户(type=1)收到还款使负债减少(-in)，其余账户余额增加(+in)；</li>
 *   <li>不做 &gt;=0 的 clamp：撤回必须与入账严格互逆，否则超额还款或多币种回退后会丢差值。</li>
 * </ul>
 *
 * <p>金额口径：tx.amount = 转出方实际扣款（源币种，优惠后实扣）；tx.targetAmount = 转入方实际入账（目标币种）。</p>
 */
public final class TransferBalanceRules {

    private TransferBalanceRules() {
    }

    public static double sanitizePositive(double value) {
        return Double.isFinite(value) && value > 0.0 ? value : 0.0;
    }

    /** targetAmount 未显式给出（<=0 或非有限数）时回退使用转出金额。 */
    public static double resolveTargetInAmount(double targetAmount, double fallbackSourceAmount) {
        if (Double.isFinite(targetAmount) && targetAmount > 0.0) return targetAmount;
        return sanitizePositive(fallbackSourceAmount);
    }

    /** 新建真实转账前校验：双边账户必须为正且不同，源扣款金额必须为正有限数。 */
    public static boolean isValidTransferLink(int assetId, int targetAssetId, double sourceOutAmount) {
        return assetId > 0 && targetAssetId > 0 && assetId != targetAssetId
                && sanitizePositive(sourceOutAmount) > 0.0;
    }

    /** 转出账户入账时的余额增量。 */
    public static double sourceApplyDelta(int assetType, double sourceOutAmount) {
        double out = sanitizePositive(sourceOutAmount);
        return assetType == 1 ? out : -out;
    }

    /** 转出账户撤回时的余额增量（与 sourceApplyDelta 精确互逆）。 */
    public static double sourceRevertDelta(int assetType, double sourceOutAmount) {
        return -sourceApplyDelta(assetType, sourceOutAmount);
    }

    /** 转入账户入账时的余额增量。 */
    public static double targetApplyDelta(int assetType, double targetInAmount, double fallbackSourceAmount) {
        double in = resolveTargetInAmount(targetInAmount, fallbackSourceAmount);
        return assetType == 1 ? -in : in;
    }

    /** 转入账户撤回时的余额增量（与 targetApplyDelta 精确互逆）。 */
    public static double targetRevertDelta(int assetType, double targetInAmount, double fallbackSourceAmount) {
        return -targetApplyDelta(assetType, targetInAmount, fallbackSourceAmount);
    }

    /** 清理浮点加减产生的 -0.0 / 1e-14 级零值残差。 */
    public static double cleanZero(double balance) {
        if (!Double.isFinite(balance)) return 0.0;
        return Math.abs(balance) < 1e-9 ? 0.0 : balance;
    }
}
