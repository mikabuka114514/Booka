package com.example.budgetapp.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;

import java.util.Locale;

/**
 * 统一的记账 Toast 通知工具，统一使用系统 Toast。
 */
public final class BookkeepingToastHelper {
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private static Toast sLastToast;

    private BookkeepingToastHelper() {}

    public static void show(Context context, String sourceLabel, int txType, double amount,
                            String category, String subCategory, String remark) {
        if (context == null) return;
        String typeText = formatType(txType);
        String catLabel = formatCategory(category, subCategory);
        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(sourceLabel)) {
            sb.append(sourceLabel).append("：");
        }
        sb.append(typeText).append(" ").append(String.format(Locale.CHINA, "¥%.2f", amount));
        if (!TextUtils.isEmpty(catLabel)) {
            sb.append(" [").append(catLabel).append("]");
        }
        if (!TextUtils.isEmpty(remark)) {
            String trimmed = remark.trim();
            if (trimmed.length() > 16) {
                trimmed = trimmed.substring(0, 16) + "…";
            }
            sb.append(" ").append(trimmed);
        }
        showMessage(context, sb.toString());
    }

    /**
     * 展示进行态提示（优先上超级岛胶囊，否则回退 Toast）。
     */
    public static void showProgress(Context context, String shortLabel, String content, String fallbackMessage) {
        if (context == null) return;
        if (SuperIslandNotifier.showProgress(context, shortLabel, content)) {
            return;
        }
        showMessage(context, fallbackMessage);
    }

    /**
     * 展示防重复拦截结果（优先无缝替换超级岛胶囊，否则回退 Toast）。
     */
    public static void showDedupBlocked(
            Context context,
            String sourceTag,
            double amount,
            boolean mergedFields,
            String fallbackMessage
    ) {
        if (context == null) return;
        if (SuperIslandNotifier.showDedupBlocked(context, sourceTag, amount, mergedFields)) {
            return;
        }
        showMessage(context, fallbackMessage);
    }

    public static void dismissProgress(Context context) {
        SuperIslandNotifier.dismiss(context);
    }

    public static void showMessage(Context context, String message) {
        if (context == null || TextUtils.isEmpty(message)) return;
        final Context appCtx = context.getApplicationContext();
        MAIN_HANDLER.post(() -> showSystemToast(appCtx, message));
    }

    private static void showSystemToast(Context appCtx, String message) {
        try {
            if (sLastToast != null) {
                sLastToast.cancel();
            }
            sLastToast = Toast.makeText(appCtx, message, Toast.LENGTH_SHORT);
            sLastToast.show();
        } catch (Throwable ignored) {}
    }

    private static String formatType(int txType) {
        switch (txType) {
            case 1:
                return "收入";
            case 2:
                return "转账";
            case 3:
                return "借入";
            case 4:
                return "借出";
            default:
                return "支出";
        }
    }

    private static String formatCategory(String category, String subCategory) {
        String c = category != null ? category.trim() : "";
        String s = subCategory != null ? subCategory.trim() : "";
        if (!c.isEmpty() && !s.isEmpty() && !c.equals(s)) {
            return c + "·" + s;
        }
        return !c.isEmpty() ? c : s;
    }
}
