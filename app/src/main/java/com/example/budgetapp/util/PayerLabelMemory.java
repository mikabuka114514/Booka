package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 「付款人/角色」按账本记忆：新建账单时自动预填该账本上次保存的 payerLabel。
 *
 * <p>开关保存在 app_prefs（默认开启），记忆值也按 ledgerId 单独存盘；
 * 只在新建账单时预填，编辑既有账单不会覆盖原有付款人。</p>
 */
public final class PayerLabelMemory {

    private static final String PREF_NAME = "app_prefs";
    private static final String KEY_ENABLED = "bookkeeping_remember_last_payer";
    private static final String KEY_PREFIX = "bookkeeping_last_payer_ledger_";

    private PayerLabelMemory() {
    }

    public static boolean isEnabled(Context context) {
        if (context == null) return false;
        try {
            return prefs(context).getBoolean(KEY_ENABLED, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) return;
        try {
            prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
        } catch (Throwable ignored) {
        }
    }

    /** 读取指定账本上次保存的付款人/角色；未记录返回空串。 */
    public static String getLastPayer(Context context, long ledgerId) {
        if (context == null) return "";
        try {
            String value = prefs(context).getString(keyOf(ledgerId), "");
            return value == null ? "" : value.trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 记住指定账本本次填写的付款人/角色；传空串表示用户主动清空，同时移除上次记忆。 */
    public static void remember(Context context, long ledgerId, String payerLabel) {
        if (context == null) return;
        String value = payerLabel == null ? "" : payerLabel.trim();
        try {
            SharedPreferences.Editor editor = prefs(context).edit();
            if (value.isEmpty()) {
                editor.remove(keyOf(ledgerId));
            } else {
                editor.putString(keyOf(ledgerId), value);
            }
            editor.apply();
        } catch (Throwable ignored) {
        }
    }

    private static String keyOf(long ledgerId) {
        return KEY_PREFIX + ledgerId;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }
}
