package com.example.budgetapp.xposed;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import com.example.budgetapp.xiaoai.XiaoAiHookConfig;

import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedModule;

/**
 * 系统框架 (android / system_server) Hook（libxposed API 102）：
 * 当用户在设置中开启「三指上滑直接跳截图识账」时，拦截 HyperOS 三指上滑拉起
 * 超级小爱记忆 (com.miui.voiceassist/com.xiaomi.voiceassistant.ReactNativeActivity)
 * 且 URL 含 ai-rn-business-memory-new 的 Intent，重定向到 booka://ai-scan。
 */
public final class SystemFrameworkHook {
    private static final String TAG = "BudgetAppXposed[SYS]";
    private static final String ATMS_CLASS = "com.android.server.wm.ActivityTaskManagerService";
    private static final String TARGET_PKG = XiaoAiHookConfig.TARGET_VOICEASSIST_PKG;
    private static final String TARGET_CLS = "com.xiaomi.voiceassistant.ReactNativeActivity";
    private static final String TARGET_URL_KEYWORD = "ai-rn-business-memory-new";
    private static final String REDIRECT_URI = "booka://ai-scan";
    private static final Uri CONFIG_URI =
            Uri.parse("content://" + XiaoAiHookConfig.CONFIG_PROVIDER_AUTHORITY);

    private static volatile XposedModule sModule = null;

    private SystemFrameworkHook() {}

    public static void init(XposedModule module, ClassLoader classLoader) {
        sModule = module;
        try {
            Class<?> atmsClass = Class.forName(ATMS_CLASS, false, classLoader);
            int count = 0;
            for (Method m : atmsClass.getDeclaredMethods()) {
                if (!"startActivityAsUser".equals(m.getName())) continue;
                module.hook(m).intercept(chain -> {
                    try {
                        List<Object> args = chain.getArgs();
                        if (args != null) {
                            for (int i = 0; i < args.size(); i++) {
                                Object arg = args.get(i);
                                if (!(arg instanceof Intent)) continue;
                                Intent intent = (Intent) arg;
                                if (shouldRedirect(intent)) {
                                    Context ctx = currentApplication();
                                    if (ctx != null && isRedirectEnabled(ctx)) {
                                        Intent redirect = new Intent(Intent.ACTION_VIEW, Uri.parse(REDIRECT_URI));
                                        redirect.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                        if (redirect.resolveActivity(ctx.getPackageManager()) != null) {
                                            Object[] newArgs = args.toArray(new Object[0]);
                                            newArgs[i] = redirect;
                                            log("redirected three-finger memory intent -> " + REDIRECT_URI);
                                            return chain.proceed(newArgs);
                                        } else {
                                            log("redirect URI not resolvable, kept original intent");
                                        }
                                    }
                                }
                                break;
                            }
                        }
                    } catch (Throwable t) {
                        log("startActivityAsUser hook error: " + t.getMessage());
                    }
                    return chain.proceed();
                });
                count++;
            }
            log("hooked ActivityTaskManagerService.startActivityAsUser (" + count + " overload(s))");
        } catch (Throwable t) {
            log("init failed: " + t);
        }
    }

    private static boolean shouldRedirect(Intent intent) {
        if (intent == null) return false;
        ComponentName cmp = intent.getComponent();
        if (cmp == null) return false;
        if (!TARGET_PKG.equals(cmp.getPackageName())
                || !TARGET_CLS.equals(cmp.getClassName())) {
            return false;
        }
        String data = intent.getDataString();
        return data != null && data.contains(TARGET_URL_KEYWORD);
    }

    private static boolean isRedirectEnabled(Context ctx) {
        try {
            Bundle cfg = ctx.getContentResolver().call(
                    CONFIG_URI,
                    XiaoAiHookConfig.CONFIG_METHOD_GET,
                    null,
                    null
            );
            return cfg != null
                    && cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_ENABLED, false)
                    && cfg.getBoolean(XiaoAiHookConfig.CONFIG_KEY_REDIRECT_THREE_FINGER, false);
        } catch (Throwable t) {
            log("queryLiveConfig failed: " + t.getMessage());
            return false;
        }
    }

    private static Context currentApplication() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method m = at.getMethod("currentApplication");
            Object app = m.invoke(null);
            return app instanceof Application ? (Application) app : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void log(String message) {
        XposedModule m = sModule;
        if (m != null) {
            m.log(Log.INFO, TAG, message);
        }
    }
}
