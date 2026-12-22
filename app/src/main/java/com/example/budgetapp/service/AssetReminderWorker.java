package com.example.budgetapp.service;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.util.AssetReminderManager;

import java.time.LocalDate;
import java.util.List;

/**
 * 资产提醒后台任务：每天检查资产余额不足与定期存款到期，按设置发送通知。
 */
public class AssetReminderWorker extends Worker {
    private static final String TAG = "AssetReminderWorker";
    public static final String UNIQUE_WORK_NAME = "AssetReminderWorker";

    public AssetReminderWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        try {
            Context app = getApplicationContext();
            if (!AssetReminderManager.hasAnyEnabled(app)) {
                return Result.success();
            }
            List<com.example.budgetapp.database.AssetAccount> accounts =
                    AppDatabase.getDatabase(app).assetAccountDao().getAllAssetsSync();
            AssetReminderManager.CheckResult result =
                    AssetReminderManager.runCheck(app, accounts, LocalDate.now());
            Log.d(TAG, "资产提醒检查完成: balanceAlerts=" + result.balanceAlerts
                    + ", expiryAlerts=" + result.expiryAlerts
                    + ", skippedNoPermission=" + result.skippedNoPermission);
            return Result.success();
        } catch (Exception e) {
            Log.e(TAG, "资产提醒检查失败", e);
            return Result.retry();
        }
    }
}