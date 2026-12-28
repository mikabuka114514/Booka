package com.example.budgetapp;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.view.WindowCompat;
import androidx.lifecycle.ViewModelProvider;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.AccelerateInterpolator;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Goal;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.miuix.MiuixDialogHelper;
import com.example.budgetapp.miuix.MiuixMainShellController;
import com.example.budgetapp.miuix.MiuixOs4SystemBars;
import com.example.budgetapp.util.AppIconManager;
import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.RecurringTransactionManager;
import com.example.budgetapp.util.AutoTrackLogManager;
import com.example.budgetapp.util.ThemeConfig;
import com.example.budgetapp.viewmodel.FinanceViewModel;
import com.example.budgetapp.widget.MiuixWidgetEngine;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final String LOG_TAG = "MainActivity";
    private FinanceViewModel financeViewModel;
    private List<AssetAccount> allAssets = new ArrayList<>();
    private int attachedMiuixColorMode = ThemeConfig.MIUIX_COLOR_SYSTEM;
    private int attachedMiuixTopBarStyle = ThemeConfig.MIUIX_TOPBAR_GRADIENT_BLUR;
    private String attachedMiuixColorSig = "";
    private int attachedUiEngine = ThemeConfig.UI_ENGINE_MIUIX;
    private String attachedCouiSig = "";
    private MiuixMainShellController shellController;

    private final ActivityResultLauncher<String> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            AppDatabase db = AppDatabase.getDatabase(getApplicationContext());
                            List<Transaction> fullTransactions = db.transactionDao().getAllTransactionsSync();
                            List<Goal> allGoals = db.goalDao().getAllGoalsSync();
                            BackupManager.exportToZip(MainActivity.this, uri, fullTransactions, allAssets, allGoals);
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "导出成功", Toast.LENGTH_SHORT).show());
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "导出失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }
            }
    );

    private final ActivityResultLauncher<String[]> importLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    new Thread(() -> {
                        try {
                            BackupData data = BackupManager.importFromZip(this, uri);
                            BackupManager.ImportResult result = BackupManager.importBackupDataToDb(this, data, false);
                            runOnUiThread(() -> {
                                if (result.recordCount > 0 || result.assetCount > 0) {
                                    Toast.makeText(this,
                                            String.format("成功导入: %d条账单, %d个资产", result.recordCount, result.assetCount),
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(this, "备份文件中未发现数据", Toast.LENGTH_SHORT).show();
                                }
                            });
                        } catch (Exception e) {
                            e.printStackTrace();
                            runOnUiThread(() -> Toast.makeText(this, "导入失败: " + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }).start();
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 【冷启动埋点】开启「应用运行日志」后记录启动阶段，供桌面小组件点进即退等无日志崩溃定位
        logStartupStage("onCreate 进入" + (savedInstanceState == null ? "（新启动）" : "（重建）")
                + " · intent=" + describeIntent(getIntent()));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            getTheme().applyStyle(AppIconManager.getSplashOverlayRes(this), false);
        }
        SplashScreen splashScreen = SplashScreen.installSplashScreen(this);
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        ThemeConfig.applyNightMode(this);

        super.onCreate(savedInstanceState);

        if (savedInstanceState == null && ValueAnimator.areAnimatorsEnabled()) {
            splashScreen.setOnExitAnimationListener(provider -> {
                View splashView = provider.getView();
                View iconView = null;
                try {
                    // Android 12+ 部分 ROM（如 OnePlus/ColorOS）退出启动页时 platformView.iconView 可能为 null，
                    // core-splashscreen 1.0.1 内部使用非空断言 `!!`（R8 后表现为 Object.getClass() NPE）。
                    iconView = provider.getIconView();
                } catch (RuntimeException ignored) {
                }
                if (splashView == null) {
                    provider.remove();
                    return;
                }
                AccelerateInterpolator interpolator = new AccelerateInterpolator();

                if (iconView != null) {
                    iconView.animate()
                            .scaleX(1.12f)
                            .scaleY(1.12f)
                            .alpha(0f)
                            .setDuration(260L)
                            .setInterpolator(interpolator)
                            .start();
                }

                splashView.animate()
                        .alpha(0f)
                        .setDuration(300L)
                        .setInterpolator(interpolator)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                provider.remove();
                            }

                            @Override
                            public void onAnimationCancel(Animator animation) {
                                provider.remove();
                            }
                        })
                        .start();
            });
        }

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);

        financeViewModel = new ViewModelProvider(this).get(FinanceViewModel.class);

        attachedMiuixColorMode = ThemeConfig.getMiuixColorMode(this);
        attachedMiuixTopBarStyle = ThemeConfig.getMiuixTopBarStyle(this);
        attachedMiuixColorSig = ThemeConfig.getMiuixColorStateSignature(this);
        attachedUiEngine = ThemeConfig.getUiEngine(this);
        attachedCouiSig = ThemeConfig.getCouiThemeSignature(this);

        MiuixOs4SystemBars.apply(this);
        logStartupStage("onCreate: 主题/系统栏已应用");

        financeViewModel.getAllAssets().observe(this, assets -> {
            this.allAssets = assets != null ? assets : new ArrayList<>();
        });

        int defaultPage = prefs.getInt("default_page", 0);
        int targetNavId = R.id.nav_record;
        switch (defaultPage) {
            case 1:
                targetNavId = R.id.nav_details;
                break;
            case 2:
                targetNavId = R.id.nav_budget;
                break;
            case 3:
                targetNavId = R.id.nav_assets;
                break;
            case 4:
                targetNavId = R.id.nav_stats;
                break;
            default:
                targetNavId = R.id.nav_record;
                break;
        }
        if (savedInstanceState != null) {
            targetNavId = savedInstanceState.getInt("current_tab_id", targetNavId);
        } else {
            // 桌面小组件点击（含卡片外留白区域）带来的目标 Tab：优先于默认页设置
            targetNavId = resolveWidgetTargetTab(getIntent(), targetNavId);
        }

        shellController = MiuixMainShellController.attach(this, financeViewModel, targetNavId);
        logStartupStage("onCreate: 主壳层 attach 完成 · tab=" + tabName(targetNavId));

        checkPermissions();
        maybeLaunchOnboarding();
        handleXiaoAiDeepLink(getIntent());
        logStartupStage("onCreate 完成");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        logStartupStage("onNewIntent · intent=" + describeIntent(intent));
        handleXiaoAiDeepLink(intent);
        applyWidgetTargetTab(intent);
        logStartupStage("onNewIntent 完成");
    }

    /** 启动/恢复阶段埋点：仅用户开启「应用运行日志」时写入，任何异常都静默，不影响启动。 */
    private void logStartupStage(String stage) {
        try {
            if (!AutoTrackLogManager.isAppLogEnabled(getApplicationContext())) return;
            AutoTrackLogManager.addAppLog(
                    AutoTrackLogManager.LEVEL_INFO,
                    AutoTrackLogManager.MODULE_OTHER,
                    LOG_TAG,
                    stage);
        } catch (Throwable ignored) {
        }
    }

    private String describeIntent(Intent intent) {
        if (intent == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append(intent.getAction());
        if (intent.getData() != null) sb.append(" · data=").append(intent.getData());
        int tab = intent.getIntExtra(MiuixWidgetEngine.EXTRA_WIDGET_TARGET_TAB, 0);
        if (tab != 0) sb.append(" · widgetTab=").append(tabName(tab));
        return sb.toString();
    }

    private String tabName(int tabId) {
        try {
            return getResources().getResourceEntryName(tabId);
        } catch (Exception e) {
            return String.valueOf(tabId);
        }
    }

    /** 桌面小组件点击传入的目标 Tab（MiuixWidgetEngine.EXTRA_WIDGET_TARGET_TAB），非法值返回 fallback。 */
    private static int resolveWidgetTargetTab(Intent intent, int fallback) {
        if (intent == null) return fallback;
        int tab = intent.getIntExtra(MiuixWidgetEngine.EXTRA_WIDGET_TARGET_TAB, 0);
        return isKnownNavTab(tab) ? tab : fallback;
    }

    private static boolean isKnownNavTab(int tabId) {
        return tabId == R.id.nav_record
                || tabId == R.id.nav_budget
                || tabId == R.id.nav_assets
                || tabId == R.id.nav_details
                || tabId == R.id.nav_stats;
    }

    /** 应用已存在时再次点击小组件：CLEAR_TOP|SINGLE_TOP 复用本实例并走 onNewIntent，直接切到小组件对应 Tab。 */
    private void applyWidgetTargetTab(Intent intent) {
        if (intent == null || shellController == null) return;
        int tab = intent.getIntExtra(MiuixWidgetEngine.EXTRA_WIDGET_TARGET_TAB, 0);
        if (isKnownNavTab(tab)) {
            shellController.selectTab(tab);
        }
    }

    private void handleXiaoAiDeepLink(Intent intent) {
        if (intent == null) return;
        Uri data = intent.getData();
        if (data == null) return;
        if (!"budgetapp".equalsIgnoreCase(data.getScheme())
                || !"xiaoai".equalsIgnoreCase(data.getHost())) {
            return;
        }
        String billId = data.getQueryParameter("bill_id");
        // 消费掉深链，避免旋转屏幕或重建 Activity 重复弹出
        setIntent(new Intent(Intent.ACTION_MAIN));
        if (billId == null || billId.trim().isEmpty()) {
            return;
        }
        final String trimmedBillId = billId.trim();
        new Thread(() -> {
            com.example.budgetapp.util.autotrack.AutoTrackConfirmItem pending =
                    com.example.budgetapp.xiaoai.XiaoAiBillStore
                            .popPendingConfirmItem(getApplicationContext(), trimmedBillId);
            if (pending != null) {
                runOnUiThread(() -> SelectToSpeakService.openConfirmPopup(getApplicationContext(), pending));
            } else {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "未找到该笔待确认的小爱账单", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        // Restore any encrypted pending prompts even when the user has temporarily disabled
        // the AccessibilityService; the user can still review and confirm saved drafts.
        SelectToSpeakService.restorePendingConfirmations(getApplicationContext());
    }

    private void maybeLaunchOnboarding() {
        if (com.example.budgetapp.miuix.MiuixOnboardingActivity.isCompleted(this)) {
            return;
        }
        new Thread(() -> {
            try {
                int count = com.example.budgetapp.database.AppDatabase
                        .getDatabase(getApplicationContext())
                        .transactionDao()
                        .getTotalCountSync();
                if (count > 0) {
                    // 老用户升级已有历史数据，静默标记已完成引导，不打扰
                    com.example.budgetapp.miuix.MiuixOnboardingActivity.markCompleted(getApplicationContext());
                } else {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            com.example.budgetapp.miuix.MiuixOnboardingActivity.start(MainActivity.this, false);
                        }
                    });
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();
    }

    private void checkPermissions() {
        AssistantConfig config = new AssistantConfig(this);
        if (config.isEnabled() && !isAccessibilitySettingsOn()) {
            showPermissionDialog(
                    "开启屏幕同步助手",
                    "为了提取屏幕上的支付金额，请开启‘记账屏幕同步助手’。",
                    Settings.ACTION_ACCESSIBILITY_SETTINGS
            );
        } else if (config.isEnabled() && !Settings.canDrawOverlays(this)) {
            showPermissionDialog(
                    "开启悬浮窗权限",
                    "为了在记账时显示确认弹窗，请授予‘显示在其他应用上层’权限。",
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION
            );
        }
    }

    private void showPermissionDialog(String title, String message, String action) {
        MiuixDialogHelper.showConfirmDialog(
                this,
                title,
                message,
                "去授权",
                "取消",
                false,
                () -> {
                    try {
                        Intent intent = new Intent(action);
                        if (Settings.ACTION_MANAGE_OVERLAY_PERMISSION.equals(action)) {
                            intent.setData(Uri.parse("package:" + getPackageName()));
                        }
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(this, "无法打开设置页，请手动前往设置", Toast.LENGTH_LONG).show();
                    }
                }
        );
    }

    private boolean isAccessibilitySettingsOn() {
        int accessibilityEnabled = 0;
        final String service = getPackageName() + "/" + SelectToSpeakService.class.getCanonicalName();
        try {
            accessibilityEnabled = Settings.Secure.getInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED);
        } catch (Settings.SettingNotFoundException ignored) {
        }

        if (accessibilityEnabled == 1) {
            String settingValue = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (settingValue != null) {
                return settingValue.contains(service);
            }
        }
        return false;
    }

    @Override
    protected void onPause() {
        if (com.example.budgetapp.util.AppLockPrivacyPolicy.shouldShowAfterPause(
                com.example.budgetapp.util.AppLock.isPasswordSet(this),
                com.example.budgetapp.util.AppLock.isPrivacyMaskEnabled(this))) {
            com.example.budgetapp.miuix.AppLockPrivacyState.show();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        logStartupStage("onResume 进入");
        if (com.example.budgetapp.util.AppLockPrivacyPolicy.shouldHideOnResume(
                com.example.budgetapp.util.AppLock.isPasswordSet(this),
                MyApplication.isUnlocked)) {
            com.example.budgetapp.miuix.AppLockPrivacyState.hide();
        }

        // 【资产快照】前台补采节流执行；写入在后台线程，失败不影响首页。
        com.example.budgetapp.assets.AssetSnapshotManager.captureIfDue(getApplicationContext());

        int nowColorMode = ThemeConfig.getMiuixColorMode(this);
        int nowTopBarStyle = ThemeConfig.getMiuixTopBarStyle(this);
        String nowColorSig = ThemeConfig.getMiuixColorStateSignature(this);
        int nowUiEngine = ThemeConfig.getUiEngine(this);
        String nowCouiSig = ThemeConfig.getCouiThemeSignature(this);
        if (nowColorMode != attachedMiuixColorMode
                || nowTopBarStyle != attachedMiuixTopBarStyle
                || !nowColorSig.equals(attachedMiuixColorSig)
                || nowUiEngine != attachedUiEngine
                || !nowCouiSig.equals(attachedCouiSig)) {
            recreate();
            return;
        }

        // 若上次 WebDAV 自动同步因断网或后台被杀未完成，回到前台后自动补传
        BackupManager.flushPendingAutoUploadIfNeeded(getApplicationContext());

        long nowElapsed = android.os.SystemClock.elapsedRealtime();
        long todayDay = System.currentTimeMillis() / 86_400_000L;
        if (!com.example.budgetapp.util.SchedulingGate.shouldThrottleActivationCheck(
                lastActivationCheckElapsedMs, nowElapsed, lastActivationCheckDay, todayDay, false)) {
            lastActivationCheckElapsedMs = nowElapsed;
            lastActivationCheckDay = todayDay;
            final android.content.Context appContext = getApplicationContext();
            com.example.budgetapp.database.AppDatabase.databaseWriteExecutor.execute(() -> {
                try {
                    RecurringTransactionManager.activatePendingTransactions(appContext);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
        }

        if (shellController != null) {
            shellController.refreshFromPrefs(this);
        }
        logStartupStage("onResume 完成");
    }

    private long lastActivationCheckElapsedMs = 0L;
    private long lastActivationCheckDay = -1L;

    public void switchToRecordPage() {
        if (shellController != null) {
            shellController.selectTab(R.id.nav_record);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (shellController != null) {
            outState.putInt("current_tab_id", shellController.getCurrentTabId());
        }
    }
}