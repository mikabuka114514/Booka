package com.example.budgetapp.ui;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.example.budgetapp.MyApplication;

import java.util.concurrent.Executor;

public class AuthActivity extends AppCompatActivity {

    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 防止最近任务缩略图与截屏泄露应用锁及财务页面；拦截 Android 16 预测性返回绕过锁屏
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                moveTaskToBack(true);
            }
        });

        // 允许内容延伸到系统栏
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        boolean biometricEnabled = prefs.getBoolean("biometric_enabled", false);
        com.example.budgetapp.miuix.MiuixAuthEntry.attach(this, biometricEnabled,
                new com.example.budgetapp.miuix.MiuixAuthCallbacks() {
                    @Override
                    public boolean onVerifyPassword(String password) {
                        if (checkPasswordWithLockout(password)) {
                            unlockSuccess();
                            return true;
                        }
                        return false;
                    }

                    @Override
                    public void onBiometricClick() {
                        showBiometricPrompt();
                    }
                });
        if (biometricEnabled) {
            showBiometricPrompt();
        }
    }

    /**
     * 统一密码校验入口：PBKDF2 哈希校验（旧明文会在首次成功后自动迁移）+ 连续输错冷却。
     */
    private boolean checkPasswordWithLockout(String password) {
        long remain = com.example.budgetapp.util.AppLock.lockoutRemainingMs(this);
        if (remain > 0) {
            Toast.makeText(this, "密码错误次数过多，请 " + ((remain + 999) / 1000) + " 秒后再试", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (com.example.budgetapp.util.AppLock.verifyPassword(this, password)) {
            return true;
        }
        long lockedMs = com.example.budgetapp.util.AppLock.recordFailure(this);
        if (lockedMs > 0) {
            Toast.makeText(this, "密码错误次数过多，请 " + (lockedMs / 1000) + " 秒后再试", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "密码错误", Toast.LENGTH_SHORT).show();
        }
        return false;
    }

    private void showBiometricPrompt() {
        BiometricManager biometricManager = BiometricManager.from(this);
        if (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                != BiometricManager.BIOMETRIC_SUCCESS) {
            return;
        }

        Executor executor = ContextCompat.getMainExecutor(this);
        BiometricPrompt biometricPrompt = new BiometricPrompt(this, executor, new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                unlockSuccess();
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                Toast.makeText(getApplicationContext(), "验证失败", Toast.LENGTH_SHORT).show();
            }
        });

        BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("解锁应用")
                .setSubtitle("请验证指纹以进入应用")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("使用密码解锁")
                .build();

        biometricPrompt.authenticate(promptInfo);
    }

    private void unlockSuccess() {
        // 清空失败计数后更新全局状态为已解锁
        com.example.budgetapp.util.AppLock.recordSuccess(this);
        MyApplication.isUnlocked = true;
        com.example.budgetapp.miuix.AppLockPrivacyState.hide();
        finish();
        overridePendingTransition(0, 0); // 取消关闭动画，体验更好
    }

    @Override
    public void onBackPressed() {
        // 拦截返回键，按返回键直接退到手机桌面，防止绕过密码页
        moveTaskToBack(true);
    }
}