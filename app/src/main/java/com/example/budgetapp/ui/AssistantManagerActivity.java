package com.example.budgetapp.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.view.WindowCompat;

import com.example.budgetapp.util.AssistantConfig;
import com.example.budgetapp.util.ShizukuManager;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

import rikka.shizuku.Shizuku;

/**
 * 助手管理入口。界面由 Miuix Compose 实现，本类只负责 Shizuku 授权回调与后台保活激活。
 */
public class AssistantManagerActivity extends AppCompatActivity {

    private AssistantConfig config;

    // 以下视图仅旧 XML 页面使用；Miuix 模式下保持为 null，用于状态回调中的空值保护
    private SwitchCompat switchAutoTrack;
    private SwitchCompat switchShizukuKeepAlive;
    private TextView tvShizukuStatus;
    private SharedPreferences sp;

    private static final int REQUEST_CODE_SHIZUKU = 1001;
    private static final String PREF_NAME = "assistant_settings";
    private static final String KEY_SHIZUKU_ENABLED = "shizuku_keep_alive_enabled";

    // 监听 Shizuku 权限申请结果
    private final Shizuku.OnRequestPermissionResultListener permissionListener = (requestCode, grantResult) -> {
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            runOnUiThread(() -> {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this, "Shizuku 授权成功", Toast.LENGTH_SHORT).show();
                    enableKeepAliveAndAccessibility();
                } else {
                    if (switchShizukuKeepAlive != null) {
                        switchShizukuKeepAlive.setChecked(false);
                    }
                    sp.edit().putBoolean(KEY_SHIZUKU_ENABLED, false).apply();
                    updateShizukuStatusDisplay();
                    showShizukuPermissionDeniedDialog();
                }
            });
        }
    };

    // 监听 Shizuku 服务绑定成功
    private final Shizuku.OnBinderReceivedListener binderReceivedListener =
            () -> runOnUiThread(this::updateShizukuStatusDisplay);

    // 监听 Shizuku 服务断开
    private final Shizuku.OnBinderDeadListener binderDeadListener =
            () -> runOnUiThread(this::updateShizukuStatusDisplay);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        config = new AssistantConfig(this);
        sp = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        registerShizukuListeners();

        com.example.budgetapp.miuix.MiuixAssistantManagerEntry.attach(this, isChecked -> {
            if (isChecked) {
                if (ShizukuManager.hasShizukuPermission()) {
                    enableKeepAliveAndAccessibility();
                } else if (ShizukuManager.isShizukuAvailable()) {
                    Shizuku.requestPermission(REQUEST_CODE_SHIZUKU);
                } else {
                    Toast.makeText(this, "请先启动 Shizuku 服务", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void registerShizukuListeners() {
        // 使用 Sticky 监听，即使在页面打开前 Binder 就已经连上了也能收到回调
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
        Shizuku.addBinderDeadListener(binderDeadListener);
        Shizuku.addRequestPermissionResultListener(permissionListener);
    }

    private void updateShizukuStatusDisplay() {
        if (tvShizukuStatus == null) return;

        boolean isServiceAvailable = ShizukuManager.isShizukuAvailable();
        boolean hasPermission = ShizukuManager.hasShizukuPermission();
        boolean isAccessRunning = isAccessibilitySettingsOn();

        // 同步无障碍开关显示
        if (switchAutoTrack != null) {
            switchAutoTrack.setChecked(isAccessRunning);
        }

        if (!isServiceAvailable) {
            tvShizukuStatus.setText("Shizuku 未运行 (点击开关查看引导)");
            tvShizukuStatus.setTextColor(0xFFE53935);
            if (switchShizukuKeepAlive != null) {
                switchShizukuKeepAlive.setChecked(false);
            }
            return;
        }

        if (!hasPermission) {
            tvShizukuStatus.setText("Shizuku 运行中，尚未授予应用权限");
            tvShizukuStatus.setTextColor(0xFFFB8C00);
            if (switchShizukuKeepAlive != null) {
                switchShizukuKeepAlive.setChecked(false);
            }
            return;
        }

        if (isAccessRunning) {
            tvShizukuStatus.setText("保护已激活：后台豁免生效，无障碍运行正常");
            tvShizukuStatus.setTextColor(0xFF43A047);
        } else {
            tvShizukuStatus.setText("已获得 Shizuku 权限，无障碍待激活");
            tvShizukuStatus.setTextColor(0xFFFB8C00);
        }
    }

    private void enableKeepAliveAndAccessibility() {
        new Thread(() -> {
            com.example.budgetapp.keepalive.PrivilegedKeepAliveHelper.ActionResult result =
                    com.example.budgetapp.keepalive.PrivilegedKeepAliveHelper.grantViaShizuku(this);
            boolean success = result.getOk();

            runOnUiThread(() -> {
                if (success) {
                    sp.edit().putBoolean(KEY_SHIZUKU_ENABLED, true).apply();
                    if (switchShizukuKeepAlive != null) {
                        switchShizukuKeepAlive.setChecked(true);
                    }
                    if (switchAutoTrack != null) {
                        switchAutoTrack.setChecked(true);
                    }
                    config.setEnabled(true);
                    Toast.makeText(this, "后台保护与无障碍权限已静默激活！", Toast.LENGTH_SHORT).show();
                } else {
                    String message = result.getMessage();
                    Toast.makeText(this,
                            message != null && !message.isEmpty() ? message : "激活失败，请检查 Shizuku 权限及 ADB 权限",
                            Toast.LENGTH_SHORT).show();
                    if (switchShizukuKeepAlive != null) {
                        switchShizukuKeepAlive.setChecked(false);
                    }
                }
                updateShizukuStatusDisplay();
            });
        }).start();
    }

    private void showShizukuNotRunningDialog() {
        com.example.budgetapp.miuix.MiuixDialogHelper.showConfirmDialog(
                this,
                "Shizuku 未运行",
                "Shizuku 能通过无线调试或 Root 赋予应用系统权限。\n开启后可免跳转自动激活无障碍，并保持后台存活。\n\n1. 安装并打开 Shizuku\n2. 用「无线调试」或 Root 启动服务\n3. 回到本页重新打开右侧开关",
                "打开 Shizuku",
                "稍后再说",
                false,
                this::openShizukuOrDownload
        );
    }

    /** 打开 Shizuku，未安装则跳应用市场，再兜底跳官网 */
    private void openShizukuOrDownload() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (intent != null) {
                startActivity(intent);
            } else {
                Intent marketIntent = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=moe.shizuku.privileged.api"));
                startActivity(marketIntent);
            }
        } catch (Exception e) {
            Intent webIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"));
            startActivity(webIntent);
        }
    }

    /** Shizuku 授权被拒绝时的引导弹窗 */
    private void showShizukuPermissionDeniedDialog() {
        com.example.budgetapp.miuix.MiuixDialogHelper.showConfirmDialog(
                this,
                "未获得 Shizuku 授权",
                "需要 Shizuku 授权，才能免跳转激活无障碍服务并保持后台存活。\n\n如果之前误点了「拒绝」，请打开 Shizuku → 授权管理 → 找到 布卡记账 → 允许；\n也可以直接点下方「重新申请」。",
                "重新申请",
                "取消",
                false,
                () -> ShizukuManager.requestPermission(REQUEST_CODE_SHIZUKU)
        );
    }

    private boolean isAccessibilitySettingsOn() {
        int accessibilityEnabled = 0;
        final String service = getPackageName() + "/" + SelectToSpeakService.class.getCanonicalName();
        try {
            accessibilityEnabled = Settings.Secure.getInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED);
        } catch (Settings.SettingNotFoundException e) { }

        if (accessibilityEnabled == 1) {
            String settingValue = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (settingValue != null) {
                return settingValue.contains(service);
            }
        }
        return false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // ===== 注销 Shizuku 监听，防止内存泄露 =====
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener);
            Shizuku.removeBinderDeadListener(binderDeadListener);
            Shizuku.removeRequestPermissionResultListener(permissionListener);
        } catch (Exception ignored) {}
    }
}