package com.example.budgetapp.util;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.example.budgetapp.BackupManager;
import com.example.budgetapp.batch.BulkDeleteResult;
import com.example.budgetapp.batch.BulkTransactionManager;
import com.example.budgetapp.widget.WidgetUtils;

/**
 * 记账成功提醒通知（含超级岛/悬浮通知）上的「撤销」按钮接收器。
 * 复用 {@link BulkTransactionManager#deleteEligible} 在同一事务内校验并回退资产余额。
 */
public class RecordUndoReceiver extends BroadcastReceiver {

    public static final String ACTION_UNDO_RECORD = "com.example.budgetapp.action.UNDO_SAVED_RECORD";
    public static final String EXTRA_TX_ID = "extra_tx_id";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!ACTION_UNDO_RECORD.equals(intent.getAction())) return;

        int txId = intent.getIntExtra(EXTRA_TX_ID, 0);
        final Context appContext = context.getApplicationContext();

        NotificationManager nm = (NotificationManager) appContext.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(SuperIslandNotifier.NOTIFICATION_ID);
        }

        if (txId <= 0) {
            showToast(appContext, "无法撤销：账单无效");
            return;
        }

        final PendingResult pendingResult = goAsync();
        BulkTransactionManager.deleteEligible(appContext, new int[]{txId}, new BulkTransactionManager.Callback<BulkDeleteResult>() {
            @Override
            public void onComplete(BulkDeleteResult result) {
                try {
                    if (result != null && result.deletedCount > 0) {
                        WidgetUtils.updateAllWidgets(appContext);
                        BackupManager.triggerAutoUploadIfEnabled(appContext);
                        showToast(appContext, "已撤销该笔自动记账");
                    } else {
                        String msg = (result != null && result.message != null && !result.message.isEmpty())
                                ? result.message
                                : "该笔账单无法撤销，请在明细中处理";
                        showToast(appContext, msg);
                    }
                } finally {
                    pendingResult.finish();
                }
            }
        });
    }

    private static void showToast(Context appContext, String message) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }
}
