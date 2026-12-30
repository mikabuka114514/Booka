package com.example.budgetapp.xposed;

import android.util.Log;

import androidx.annotation.NonNull;

import com.example.budgetapp.hyperai.HyperAiConfig;
import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/**
 * LSPosed / libxposed API 102 模块统一入口
 */
public class XposedEntry extends XposedModule {
    private static final String TAG = "BudgetAppXposed";

    public XposedEntry() {
        super();
    }

    @Override
    public void onPackageReady(@NonNull PackageReadyParam param) {
        String packageName = param.getPackageName();
        ClassLoader classLoader = param.getClassLoader();
        if (packageName == null || classLoader == null) return;

        if (XiaoAiHookConfig.TARGET_BUDGET_PKG.equals(packageName)) {
            hookSelfActivationCheck(classLoader);
            return;
        }

        if (XiaoAiHookConfig.TARGET_VOICEASSIST_PKG.equals(packageName)) {
            VoiceAssistHook.init(this, classLoader);
            return;
        }

        if (XiaoAiHookConfig.TARGET_WALLET_PKG.equals(packageName)) {
            WalletHook.init(this, classLoader);
            return;
        }

        if (HyperAiConfig.TARGET_AICR_PKG.equals(packageName)) {
            AicrHook.init(this, classLoader);
            return;
        }

        if (XiaoAiHookConfig.TARGET_GLEANER_PKG.equals(packageName)) {
            GleanerHook.init(this, classLoader);
            return;
        }

        if (XiaoAiHookConfig.TARGET_ANDROID_PKG.equals(packageName)) {
            SystemFrameworkHook.init(this, classLoader);
        }
    }

    private void hookSelfActivationCheck(ClassLoader classLoader) {
        try {
            Class<?> configCls = Class.forName("com.example.budgetapp.xiaoai.XiaoAiHookConfig", false, classLoader);
            Method method = configCls.getDeclaredMethod("isModuleActive");
            hook(method).intercept(chain -> Boolean.TRUE);
            log(Log.INFO, TAG, "self activation probe hooked");
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "failed to hook self activation probe", t);
        }
    }
}
