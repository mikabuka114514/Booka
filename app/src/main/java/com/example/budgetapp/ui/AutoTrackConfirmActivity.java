package com.example.budgetapp.ui;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.budgetapp.miuix.MiuixAutoTrackConfirmEntry;
import com.example.budgetapp.miuix.MiuixAutoTrackController;
import com.google.android.accessibility.selecttospeak.SelectToSpeakService;

/**
 * 透明弹窗 Activity：承载 MIUIX OS4 风格的底部 BottomSheet 自动记账确认卡片。
 * 使用 Activity 承接系统返回手势，确保输入法弹出时第一次返回先收起输入法，
 * 输入法收起后再次返回才最小化到屏幕边缘小把手。
 */
public class AutoTrackConfirmActivity extends AppCompatActivity {

    public static final String EXTRA_FROM_PEEK = "extra_from_peek";

    private final MiuixAutoTrackController controller = new MiuixAutoTrackController();
    private boolean minimizedBySelf = false;
    private boolean dismissedBySelf = false;
    private boolean lockReceiverRegistered = false;
    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) return;
            dismissForScreenOffOrLock();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Android 11+：确认窗使用底部透明浮层，不占用全屏标志位；清理可能残留的全屏 flag，
        // 避免系统按全屏窗口接管状态栏/导航栏与触摸区域。
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && getWindow() != null) {
            try {
                getWindow().clearFlags(
                        android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN
                                | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                );
                getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
                getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
            } catch (Throwable ignored) {
            }
        }

        AutoTrackConfirmState state = AutoTrackConfirmState.getInstance();
        if (!state.active) {
            finish();
            overridePendingTransition(0, 0);
            return;
        }

        boolean fromPeek = getIntent().getBooleanExtra(EXTRA_FROM_PEEK, false);
        if (!fromPeek) {
            SelectToSpeakService.dismissMinimizedHandle();
        }
        SelectToSpeakService.setConfirmActivityVisible(true);

        MiuixAutoTrackConfirmEntry.attach(
                this,
                fromPeek,
                controller,
                () -> {
                    minimizedBySelf = true;
                    SelectToSpeakService.showMinimizedHandle(this);
                    finish();
                    overridePendingTransition(0, 0);
                },
                () -> {
                    dismissedBySelf = true;
                    finish();
                    overridePendingTransition(0, 0);
                }
        );

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                View decor = getWindow() != null ? getWindow().getDecorView() : null;
                WindowInsetsCompat insets = decor != null ? ViewCompat.getRootWindowInsets(decor) : null;
                if (insets != null && insets.isVisible(WindowInsetsCompat.Type.ime())) {
                    if (decor != null) {
                        androidx.core.view.WindowInsetsControllerCompat ic =
                                androidx.core.view.WindowCompat.getInsetsController(getWindow(), decor);
                        if (ic != null) {
                            ic.hide(WindowInsetsCompat.Type.ime());
                            return;
                        }
                    }
                }
                controller.handleBack();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isDeviceLockedOrScreenOff()) {
            dismissForScreenOffOrLock();
            return;
        }
        if (!lockReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(this, screenOffReceiver,
                        new IntentFilter(Intent.ACTION_SCREEN_OFF),
                        ContextCompat.RECEIVER_NOT_EXPORTED);
                lockReceiverRegistered = true;
            } catch (Throwable ignored) {
            }
        }
        if (AutoTrackConfirmState.getInstance().active) {
            SelectToSpeakService.setConfirmActivityVisible(true);
        }
    }

    @Override
    protected void onPause() {
        if (lockReceiverRegistered) {
            try {
                unregisterReceiver(screenOffReceiver);
            } catch (Throwable ignored) {
            }
            lockReceiverRegistered = false;
        }
        // A live draft leaving the foreground (e.g. Home/app switch) is still active and
        // should become resumable/minimizable. A dismissed/saved draft stays marked visible
        // until onDestroy so the next queued Activity cannot overlap this one.
        if (AutoTrackConfirmState.getInstance().active) {
            SelectToSpeakService.setConfirmActivityVisible(false);
        }
        super.onPause();
    }

    /** 息屏或锁屏时立即收起确认弹窗，保留草稿到最小化入口，避免在锁屏界面残留。 */
    private void dismissForScreenOffOrLock() {
        if (isFinishing() || isDestroyed()) return;
        if (AutoTrackConfirmState.getInstance().active) {
            minimizedBySelf = true;
            try {
                SelectToSpeakService.showMinimizedHandle(this);
            } catch (Throwable ignored) {
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }

    private boolean isDeviceLockedOrScreenOff() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) return true;
            KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isKeyguardLocked();
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        SelectToSpeakService.setConfirmActivityVisible(false);
        if (!minimizedBySelf && !dismissedBySelf && AutoTrackConfirmState.getInstance().active) {
            SelectToSpeakService.showMinimizedHandle(this);
        }
    }
}
