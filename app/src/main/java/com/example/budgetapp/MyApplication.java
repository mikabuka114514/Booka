package com.example.budgetapp;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Bundle;

import com.example.budgetapp.keepalive.PrivilegedKeepAliveHelper;
import com.example.budgetapp.service.AccessibilityGuardWorker;
import com.example.budgetapp.ui.AuthActivity;
import com.example.budgetapp.util.ShizukuManager;

import rikka.shizuku.Shizuku;

public class MyApplication extends Application {

    // 全局静态变量，记录当前是否已经解锁过
    public static boolean isUnlocked = false;

    /**
     * 按当前「后台隐私遮罩」开关设置 Android 13+ 最近任务预览保护，
     * 避免子 Activity 暴露在多任务缩略图中，同时不影响应用内正常截屏。
     */
    public static void applyRecentsPrivacy(Activity activity) {
        if (activity == null || activity instanceof AuthActivity) {
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            boolean maskEnabled = com.example.budgetapp.util.AppLock.isPrivacyMaskEnabled(activity);
            activity.setRecentsScreenshotEnabled(!maskEnabled);
        }
    }

    // 应用是否刚回到前台，用于剪贴板短信只检查一次
    private volatile boolean clipboardSmsCheckPending = true;

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = () -> {
        // Shizuku Binder 连接成功，如果已有权限则立即做一次自愈加固
        // 粘性监听器在 Binder 已就绪时会在调用线程同步回调，内部是 Shizuku shell IPC，必须离开主线程。
        new Thread(() -> {
            if (ShizukuManager.hasShizukuPermission()) {
                boolean hasWriteSettings = PrivilegedKeepAliveHelper.hasWriteSecureSettings(this);
                boolean a11yRunning = ShizukuManager.isAccessibilityRunning(this);
                if (hasWriteSettings && a11yRunning) {
                    return;
                }
                if (hasWriteSettings && PrivilegedKeepAliveHelper.healAccessibilityViaSecureSettings(this)) {
                    return;
                }
                PrivilegedKeepAliveHelper.grantViaShizuku(this);
            }
        }, "shizuku-self-heal").start();
    };

    private final Shizuku.OnRequestPermissionResultListener permissionResultListener = (requestCode, grantResult) -> {
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            new Thread(() -> PrivilegedKeepAliveHelper.grantViaShizuku(this), "shizuku-grant").start();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();

        try {
            com.example.budgetapp.recognition.RecognitionRulePackUpdater.applySavedOverride(this);
        } catch (Throwable ignored) {
        }

        // 清理旧版「待确认账单」队列残留：功能已整体移除，避免升级后仍占用本地存储。
        try {
            getSharedPreferences("pending_auto_track_prefs", MODE_PRIVATE).edit().clear().apply();
        } catch (Throwable ignored) {
        }

        // 0. 启动全局应用日志采集与崩溃捕获（零侵入收集本进程 Logcat 与未捕获异常）
        com.example.budgetapp.util.AutoTrackLogManager.init(this);
        // 本地 MCP 服务：默认关闭，仅当用户已在设置中开启过时随进程启动（失败静默）
        try {
            if (com.example.budgetapp.mcp.McpConfig.isEnabled(this)) {
                com.example.budgetapp.mcp.McpLocalServer.start(this);
            }
        } catch (Throwable ignored) {
        }
        // 统一强制切换至 Miuix 主题（兼容旧版本升级迁移）
        com.example.budgetapp.util.ThemeConfig.ensureMiuixMode(this);
        com.example.budgetapp.util.LocalOnlyModeManager.ensureInit(this);
        com.example.budgetapp.util.PrivacyMaskManager.ensureInit(this);
        // 截图后 AI 识别悬浮窗：无通知观察者随进程启动恢复；旧版常驻通知与渠道删除 IPC 放后台线程避免拖慢 onCreate 主线程。
        try {
            final android.content.Context appCtx = getApplicationContext();
            com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
                try {
                    com.example.budgetapp.capture.ScreenshotBubbleWatcher.cleanupLegacyNotification(appCtx);
                } catch (Throwable ignored) {
                }
            });
            com.example.budgetapp.capture.ScreenshotBubbleWatcher.sync(this);
        } catch (Throwable ignored) {
        }

        // 1. 注册 Shizuku 事件监听
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        Shizuku.addRequestPermissionResultListener(permissionResultListener);

        // 1a. 监听系统锁屏广播（一旦屏幕熄灭，就将状态改为未解锁）
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                    isUnlocked = false;
                    if (com.example.budgetapp.util.AppLockPrivacyPolicy.shouldShowAfterScreenOff(
                            com.example.budgetapp.util.AppLock.isPrivacyMaskEnabled(MyApplication.this))) {
                        com.example.budgetapp.miuix.AppLockPrivacyState.show();
                    }
                }
            }
        }, filter);

        // 1b. 应用整体退到后台（所有 Activity 停止，配置变更除外）时立即复位解锁状态，
        // 避免「切到别的 App 再回来不用验证」；ProcessLifecycleOwner 自带 700ms 防抖并正确处理旋转重建。
        try {
            androidx.lifecycle.ProcessLifecycleOwner.get().getLifecycle().addObserver(
                    (androidx.lifecycle.LifecycleEventObserver) (source, event) -> {
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                            clipboardSmsCheckPending = true;
                        } else if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                            isUnlocked = false;
                            if (com.example.budgetapp.util.AppLockPrivacyPolicy.shouldShowAfterPause(
                                    com.example.budgetapp.util.AppLock.isPrivacyMaskEnabled(MyApplication.this))) {
                                com.example.budgetapp.miuix.AppLockPrivacyState.show();
                            }
                        }
                    });
        } catch (Throwable ignored) {
        }

        // 2. 全局监听所有页面的生命周期，自动拦截未解锁状态
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                applyRecentsPrivacy(activity);
            }

            @Override
            public void onActivityStarted(Activity activity) {
                com.example.budgetapp.keepalive.KeepAliveController.onActivityStarted(MyApplication.this, activity);
            }

            @Override
            public void onActivityResumed(Activity activity) {
                applyRecentsPrivacy(activity);
                // 如果当前进入的页面不是验证页本身，检查是否需要拦截
                if (!(activity instanceof AuthActivity)) {
                    // 密码只以加盐哈希保存（旧版明文密码由 AppLock 在首次校验成功后自动迁移）
                    boolean passwordSet = com.example.budgetapp.util.AppLock.isPasswordSet(MyApplication.this);

                    // 如果用户设置了密码，且当前状态是“未解锁”
                    if (passwordSet && !isUnlocked) {
                        if (com.example.budgetapp.util.AppLock.isPrivacyMaskEnabled(MyApplication.this)) {
                            com.example.budgetapp.miuix.AppLockPrivacyState.show();
                        }
                        Intent intent = new Intent(activity, AuthActivity.class);
                        // 去除跳转动画，让遮挡更自然
                        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION); 
                        activity.startActivity(intent);
                    } else {
                        com.example.budgetapp.miuix.AppLockPrivacyState.hide();
                        if (clipboardSmsCheckPending) {
                            // 剪贴板短信自动识别：应用回到前台且已解锁时检查一次
                            clipboardSmsCheckPending = false;
                            try {
                                com.example.budgetapp.util.autotrack.ClipboardSmsIntake
                                        .checkOnForeground(MyApplication.this);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            }

            @Override
            public void onActivityPaused(Activity activity) {}
            @Override
            public void onActivityStopped(Activity activity) {
                com.example.budgetapp.keepalive.KeepAliveController.onActivityStopped(MyApplication.this, activity);
            }
            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
            @Override
            public void onActivityDestroyed(Activity activity) {}
        });
    
        // 3. 首帧优先策略：将非首帧必需的后台初始化延后到主线程空闲且首帧完成后执行，
        //    缩短冷启动耗时、避免与首屏渲染争抢 CPU/IO
        android.os.Looper.myQueue().addIdleHandler(() -> {
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    this::runDeferredBackgroundInit,
                    1200L
            );
            return false;
        });
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // 内存紧张时立即释放闲置 ONNX Session；退到后台且空闲超过 3 分钟时释放（日常可省 40~70MB）
        if (level == TRIM_MEMORY_RUNNING_CRITICAL
                || level == TRIM_MEMORY_RUNNING_LOW
                || level >= TRIM_MEMORY_MODERATE) {
            com.example.budgetapp.vector.BgeEmbedder.releaseIfLoadedAsync(0L);
        } else if (level >= TRIM_MEMORY_UI_HIDDEN) {
            com.example.budgetapp.vector.BgeEmbedder.releaseIfLoadedAsync(180_000L);
        }
    }

    private void runDeferredBackgroundInit() {
        // 启动守护 Worker 与周期任务排期（WorkManager 内部写库/Binder 均放后台线程执行，不占主线程）
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                AccessibilityGuardWorker.startPeriodicWork(this);
            } catch (Throwable ignored) {
            }
            scheduleRecurringTransactionWorker();
            scheduleAssetReminderWorker();
        });

        // 【向量分类】模型预热 + 消费上次遗留的学习队列（失败静默，放后台线程避免占用主线程）
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                if (com.example.budgetapp.vector.VectorConfig.isEnabled(this)) {
                    com.example.budgetapp.vector.BgeEmbedder.get(this).warmUpAsync();
                    com.example.budgetapp.vector.VectorLearningQueue.get(this).resumePending();
                }
            } catch (Throwable ignored) {
            }
        });

        // 保活自愈：进程重启后若无障碍服务缺失且已有 Shizuku/Root 授权，后台静默补拉，不弹任何授权框
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                if (!ShizukuManager.isAccessibilityRunning(this)
                        && com.example.budgetapp.keepalive.KeepAliveSettings
                        .isAutoHealAccessibilityEnabled(this)) {
                    PrivilegedKeepAliveHelper.selfHealAccessibilityIfNeeded(
                            this,
                            com.example.budgetapp.keepalive.KeepAliveSettings
                                    .isRootKeepAliveEnabled(this)
                    );
                }
            } catch (Throwable ignored) {
            }
        });

        // 预热自动记账的资产账户匹配快照，避免冷启动首笔账单匹配不到账户
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                com.example.budgetapp.util.AutoAssetManager.warmUpAssetSnapshot(this);
            } catch (Throwable ignored) {
            }
        });

        // 检查是否有活期理财资产，自动安排每日计息闹钟
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                java.util.List<com.example.budgetapp.database.AssetAccount> deposits =
                        com.example.budgetapp.database.AppDatabase.getDatabase(this).assetAccountDao().getCurrentDepositAssetsSync();
                if (deposits != null && !deposits.isEmpty()) {
                    for (com.example.budgetapp.database.AssetAccount a : deposits) {
                        if (a.interestRate > 0) {
                            com.example.budgetapp.service.DailyInterestService.scheduleAlarm(this);
                            break;
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        });

    }

    private static final String WORKER_SCHEDULE_SP = "worker_schedule_prefs";
    private static final String KEY_WORKER_POLICY_V2_DONE = "keepalive_worker_policy_v2_done";

    /**
     * 供周期规则创建/启用/停用/删除后调用：立即按业务存在性在后台刷新周期 Worker 门控，无需重启生效。
     */
    public static void refreshRecurringTransactionWorker(Context context) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
            scheduleRecurringTransactionWorkerInternal(app);
        });
    }

    private void scheduleRecurringTransactionWorker() {
        scheduleRecurringTransactionWorkerInternal(getApplicationContext());
    }

    private void scheduleAssetReminderWorker() {
        scheduleAssetReminderWorkerInternal(getApplicationContext());
    }

    private static void scheduleRecurringTransactionWorkerInternal(Context app) {
        try {
            android.content.SharedPreferences sp = app.getSharedPreferences(WORKER_SCHEDULE_SP, Context.MODE_PRIVATE);
            boolean migrationDone = sp.getBoolean(KEY_WORKER_POLICY_V2_DONE, false);
            boolean policyUpdate = com.example.budgetapp.util.SchedulingGate.shouldUseUpdatePolicy(migrationDone);

            com.example.budgetapp.database.AppDatabase db =
                    com.example.budgetapp.database.AppDatabase.getDatabase(app);
            java.util.List<com.example.budgetapp.database.RecurringRule> enabledRules =
                    db.recurringRuleDao().getEnabledRulesSync();
            java.util.List<com.example.budgetapp.database.Transaction> pendingTxs =
                    db.transactionDao().getPendingActivationTransactionsSync(System.currentTimeMillis());
            boolean hasEnabledRules = enabledRules != null && !enabledRules.isEmpty();
            boolean hasPendingBills = pendingTxs != null && !pendingTxs.isEmpty();

            androidx.work.WorkManager wm = androidx.work.WorkManager.getInstance(app);
            androidx.work.Constraints constraints = new androidx.work.Constraints.Builder()
                    .setRequiresBatteryNotLow(false)
                    .build();

            if (com.example.budgetapp.util.SchedulingGate.shouldKeepRecurringWorker(hasEnabledRules, hasPendingBills)) {
                androidx.work.PeriodicWorkRequest workRequest =
                        new androidx.work.PeriodicWorkRequest.Builder(
                                com.example.budgetapp.service.RecurringTransactionWorker.class,
                                1, java.util.concurrent.TimeUnit.HOURS)
                                .setConstraints(constraints)
                                .build();
                wm.enqueueUniquePeriodicWork(
                        "RecurringTransactionWorker",
                        policyUpdate ? androidx.work.ExistingPeriodicWorkPolicy.UPDATE
                                : androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                        workRequest);
            } else {
                wm.cancelUniqueWork("RecurringTransactionWorker");
            }
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    private void scheduleAssetReminderWorkerInternal(Context app) {
        try {
            android.content.SharedPreferences sp = app.getSharedPreferences(WORKER_SCHEDULE_SP, Context.MODE_PRIVATE);
            boolean migrationDone = sp.getBoolean(KEY_WORKER_POLICY_V2_DONE, false);
            boolean policyUpdate = com.example.budgetapp.util.SchedulingGate.shouldUseUpdatePolicy(migrationDone);

            androidx.work.Constraints constraints = new androidx.work.Constraints.Builder()
                    .setRequiresBatteryNotLow(false)
                    .build();
            androidx.work.PeriodicWorkRequest workRequest =
                    new androidx.work.PeriodicWorkRequest.Builder(
                            com.example.budgetapp.service.AssetReminderWorker.class,
                            1, java.util.concurrent.TimeUnit.DAYS)
                            .setConstraints(constraints)
                            .build();

            androidx.work.WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                    com.example.budgetapp.service.AssetReminderWorker.UNIQUE_WORK_NAME,
                    policyUpdate ? androidx.work.ExistingPeriodicWorkPolicy.UPDATE
                            : androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                    workRequest);
            sp.edit().putBoolean(KEY_WORKER_POLICY_V2_DONE, true).apply();
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

}
