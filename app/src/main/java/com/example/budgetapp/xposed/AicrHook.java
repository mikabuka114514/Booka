package com.example.budgetapp.xposed;

import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import com.example.budgetapp.hyperai.HyperAiConfig;
import com.example.budgetapp.hyperai.HyperAiProtocol;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import io.github.libxposed.api.XposedModule;

/**
 * com.xiaomi.aicr（小米澎湃 AI 引擎 / AICR）Hook（libxposed API 102）。
 *
 * <p>目标：让 Tally 的识图记账直接调用系统 {@code AiCrCoreService} 的 OCR 能力，
 * 而无需自带第三方 OCR 权重。实现方式：</p>
 * <ol>
 *   <li>Hook 宿主 Application.onCreate 拿到 Context；</li>
 *   <li>Hook {@code AiCrCoreService} 的 onCreate / onBind，捕获服务实例与 Binder，
 *       并在宿主进程内以自身 UID 主动 bindService（同 UID 调用可绕过签名校验）；</li>
 *   <li>创建私有桥接 Binder，经 Tally 的 {@code HyperAiBridgeProvider} 注册到 Tally 进程；</li>
 *   <li>Tally 发来图片后，在宿主进程内用 {@link AicrInvoker} 反射调用 OCR 方法并回传文本。</li>
 * </ol>
 *
 * <p>所有 Hook 均 try-catch 隔离，任何失败只影响澎湃 AI 识图引擎本身，Tally 会回退到
 * PP-OCRv6 / ML Kit。</p>
 */
public final class AicrHook {
    private static final String TAG = "BudgetAppXposed[AICR]";

    private static volatile XposedModule sModule;
    private static volatile Context sAppContext;
    private static volatile Object sServiceInstance;
    private static volatile IBinder sServiceBinder;
    private static volatile boolean sServiceHooked;
    private static volatile boolean sBindRequested;
    private static volatile String sStatus = "init";
    /** 从服务实例字段里挖出的 Binder / 子系统对象，供 AicrInvoker 一并尝试。 */
    private static final List<Object> sExtraTargets = new CopyOnWriteArrayList<>();
    /** 通过 mPlugInManager.e("ocr") 拿到的 VisionPlugIn 实例（HyperOS 4 实测结构）。 */
    private static volatile Object sVisionPlugin;
    private static final java.util.concurrent.atomic.AtomicBoolean sPluginAcquireStarted =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private static final Object LOCK = new Object();

    private AicrHook() {
    }

    public static void init(XposedModule module, ClassLoader classLoader) {
        sModule = module;
        log("init in " + safePackage());
        hookApplication(module, classLoader);
        hookService(module, classLoader);
        scanStaticInstances(classLoader);
    }

    static Object getServiceInstance() {
        return sServiceInstance;
    }

    static IBinder getServiceBinder() {
        return sServiceBinder;
    }

    static List<Object> getExtraTargets() {
        return sExtraTargets;
    }

    static Object getVisionPlugin() {
        return sVisionPlugin;
    }

    /**
     * HyperOS 4 的 AiCrCoreService 持有 mPlugInManager（混淆类 e88），
     * 调用 e("ocr") 即可拿到 VisionPlugIn（继承 IVisionService.Stub）。
     */
    private static void tryAcquireVisionPlugin(Object service) {
        if (service == null || sVisionPlugin != null) return;
        try {
            Field pmField = findField(service.getClass(), "mPlugInManager");
            if (pmField == null) {
                log("mPlugInManager field not found on " + service.getClass().getName());
                return;
            }
            pmField.setAccessible(true);
            Object pluginManager = pmField.get(service);
            if (pluginManager == null) {
                log("mPlugInManager is null");
                return;
            }
            Method e = null;
            for (Method m : pluginManager.getClass().getDeclaredMethods()) {
                if ("e".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getParameterTypes()[0] == String.class) {
                    e = m;
                    break;
                }
            }
            if (e == null) {
                log("pluginManager.e(String) not found on " + pluginManager.getClass().getName());
                return;
            }
            e.setAccessible(true);
            Object plugin = e.invoke(pluginManager, "ocr");
            if (plugin == null) {
                log("pluginManager.e(\"ocr\") returned null");
                return;
            }
            sVisionPlugin = plugin;
            if (!sExtraTargets.contains(plugin)) sExtraTargets.add(plugin);
            log("acquired VisionPlugIn=" + plugin.getClass().getName());
            registerBridge();
        } catch (Throwable t) {
            log("tryAcquireVisionPlugin failed: " + t);
        }
    }

    private static void scheduleAcquireVisionPlugin(final Object service) {
        if (service == null || sVisionPlugin != null) return;
        if (!sPluginAcquireStarted.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                // 给 onCreate 留出初始化 mPlugInManager 的时间
                Thread.sleep(1500L);
                tryAcquireVisionPlugin(service);
            } catch (Throwable ignored) {
            } finally {
                sPluginAcquireStarted.set(false);
            }
        }, "BudgetApp-AicrPlugin");
        t.setDaemon(true);
        t.start();
    }

    private static Field findField(Class<?> cls, String name) {
        Class<?> cur = cls;
        int guard = 0;
        while (cur != null && guard++ < 8) {
            try {
                return cur.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    /** 扫描服务实例的字段，把其中的 IBinder 或 com.xiaomi.* 子系统对象收为额外调用目标。 */
    private static void collectInstanceTargets(Object instance) {
        if (instance == null) return;
        Class<?> cur = instance.getClass();
        int guard = 0;
        while (cur != null && guard++ < 6) {
            for (Field f : cur.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(instance);
                    if (v == null) continue;
                    boolean useful = v instanceof IBinder
                            || v.getClass().getName().startsWith("com.xiaomi.");
                    if (useful && v != instance && !sExtraTargets.contains(v)) {
                        sExtraTargets.add(v);
                    }
                } catch (Throwable ignored) {
                }
            }
            cur = cur.getSuperclass();
        }
    }

    private static String safePackage() {
        try {
            Context ctx = currentApplication();
            return ctx != null ? ctx.getPackageName() : "unknown";
        } catch (Throwable ignored) {
            return "unknown";
        }
    }

    private static void log(String message) {
        XposedModule m = sModule;
        if (m != null) {
            try {
                m.log(Log.INFO, TAG, message);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 供 AicrInvoker 写诊断日志（同一模块日志通道）。 */
    static void logDiag(String message) {
        log(message);
    }

    private static void hookApplication(XposedModule module, ClassLoader classLoader) {
        try {
            Class<?> appCls = Class.forName("android.app.Application", false, classLoader);
            for (Method m : appCls.getDeclaredMethods()) {
                if (!"onCreate".equals(m.getName()) || m.getParameterCount() != 0) continue;
                module.hook(m).intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        Object self = chain.getThisObject();
                        if (self instanceof Context) {
                            onContextReady((Context) self);
                        }
                    } catch (Throwable t) {
                        log("onCreate post error: " + t);
                    }
                    return result;
                });
                log("hooked Application.onCreate");
                break;
            }
        } catch (Throwable t) {
            log("hookApplication failed: " + t);
        }
    }

    private static void onContextReady(Context context) {
        synchronized (LOCK) {
            if (sAppContext != null) return;
            Context app = context.getApplicationContext();
            sAppContext = app != null ? app : context;
            log("context ready pkg=" + sAppContext.getPackageName());
        }
        registerBridge();
        requestBindService();
    }

    private static void hookService(XposedModule module, ClassLoader classLoader) {
        try {
            Class<?> svc = Class.forName(HyperAiConfig.AICR_SERVICE_CLASS, false, classLoader);
            sServiceHooked = true;
            for (Method m : svc.getDeclaredMethods()) {
                if ("onBind".equals(m.getName()) && m.getParameterCount() == 1) {
                    module.hook(m).intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            sServiceInstance = chain.getThisObject();
                            collectInstanceTargets(sServiceInstance);
                            scheduleAcquireVisionPlugin(sServiceInstance);
                            if (result instanceof IBinder) {
                                sServiceBinder = (IBinder) result;
                                sStatus = "service-bound";
                                log("onBind captured binder=" + result.getClass().getName());
                                registerBridge();
                            }
                        } catch (Throwable t) {
                            log("onBind post error: " + t);
                        }
                        return result;
                    });
                    log("hooked AiCrCoreService.onBind");
                } else if ("onCreate".equals(m.getName()) && m.getParameterCount() == 0) {
                    module.hook(m).intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            Object self = chain.getThisObject();
                            if (self != null) {
                                sServiceInstance = self;
                                collectInstanceTargets(self);
                                scheduleAcquireVisionPlugin(self);
                                sStatus = "service-created";
                                log("onCreate captured service=" + self.getClass().getName());
                            }
                        } catch (Throwable t) {
                            log("onCreate post error: " + t);
                        }
                        return result;
                    });
                    log("hooked AiCrCoreService.onCreate");
                }
            }
        } catch (ClassNotFoundException e) {
            log("AiCrCoreService class not found: " + HyperAiConfig.AICR_SERVICE_CLASS);
        } catch (Throwable t) {
            log("hookService failed: " + t);
        }
    }

    /** 部分版本把服务实例/IBinder 放在静态字段里，直接读取作为兜底。 */
    private static void scanStaticInstances(ClassLoader classLoader) {
        try {
            Class<?> svc = Class.forName(HyperAiConfig.AICR_SERVICE_CLASS, false, classLoader);
            for (Field f : svc.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(null);
                    if (v instanceof IBinder && sServiceBinder == null) {
                        sServiceBinder = (IBinder) v;
                        sStatus = "service-static-binder";
                    } else if (v != null && svc.isInstance(v) && sServiceInstance == null) {
                        sServiceInstance = v;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void requestBindService() {
        synchronized (LOCK) {
            if (sBindRequested) return;
            sBindRequested = true;
        }
        Context ctx = sAppContext;
        if (ctx == null) return;
        try {
            Intent intent = new Intent();
            intent.setClassName(ctx.getPackageName(), HyperAiConfig.AICR_SERVICE_CLASS);
            boolean ok = ctx.bindService(intent, new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    sServiceBinder = service;
                    if (service != null && !sExtraTargets.contains(service)) {
                        sExtraTargets.add(service);
                    }
                    sStatus = "service-connected";
                    log("bindService connected binder=" + (service == null ? "null" : service.getClass().getName()));
                    registerBridge();
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    sStatus = "service-disconnected";
                    log("bindService disconnected");
                }
            }, Context.BIND_AUTO_CREATE);
            log("bindService(" + HyperAiConfig.AICR_SERVICE_CLASS + ") -> " + ok);
        } catch (Throwable t) {
            log("bindService failed: " + t);
        }
    }

    private static String buildStatus() {
        return "pkg=" + safePackage()
                + ",serviceHooked=" + sServiceHooked
                + ",instance=" + (sServiceInstance != null)
                + ",binder=" + (sServiceBinder != null)
                + ",bitmapOcr=true"
                + ",state=" + sStatus;
    }

    private static void registerBridge() {
        Context ctx = sAppContext;
        if (ctx == null) return;
        // 只有拿到 VisionPlugIn 的进程（通常是 :coreService）才向 Tally 注册，
        // 避免 :actionprovider / :agentProvider 等无 OCR 能力的进程覆盖有效桥接。
        if (sVisionPlugin == null) return;
        try {
            Bundle extras = new Bundle();
            extras.putBinder(HyperAiConfig.KEY_BRIDGE_BINDER, new BridgeBinder());
            extras.putString(HyperAiConfig.KEY_STATUS, buildStatus());
            extras.putInt(HyperAiConfig.KEY_PROTOCOL_VERSION, HyperAiConfig.PROTOCOL_VERSION);
            Bundle result = ctx.getContentResolver().call(
                    Uri.parse("content://" + HyperAiConfig.BRIDGE_PROVIDER_AUTHORITY),
                    HyperAiConfig.METHOD_REGISTER_BRIDGE, null, extras);
            boolean ok = result != null && result.getBoolean("ok", false);
            log("registerBridge ok=" + ok + " status=" + buildStatus());
        } catch (Throwable t) {
            log("registerBridge failed: " + t);
        }
    }

    private static String handleOcr(byte[] jpeg, int origW, int origH) {
        if (jpeg == null || jpeg.length == 0) {
            return "{\"ok\":false,\"error\":\"empty image\"}";
        }
        try {
            Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            if (bitmap == null) {
                return "{\"ok\":false,\"error\":\"decode failed\"}";
            }
            if (origW > 0 && origH > 0 && (bitmap.getWidth() != origW || bitmap.getHeight() != origH)) {
                log("JPEG OCR scaled " + origW + "x" + origH + " -> " + bitmap.getWidth() + "x" + bitmap.getHeight()
                        + " (client rescales coords)");
            }
            // 不主动 recycle：系统 OCR 回调可能异步，交由 GC 回收更安全
            return AicrInvoker.recognize(bitmap);
        } catch (Throwable t) {
            log("handleOcr error: " + t);
            return "{\"ok\":false,\"error\":\"" + escape(t.getClass().getSimpleName()) + "\"}";
        }
    }

    private static String handleOcrBitmap(Bitmap bitmap, int origW, int origH) {
        if (bitmap == null || bitmap.isRecycled()) {
            return "{\"ok\":false,\"error\":\"empty bitmap\"}";
        }
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        if (w <= 0 || h <= 0 || Math.max(w, h) > 4096) {
            return "{\"ok\":false,\"error\":\"invalid bitmap size\"}";
        }
        try {
            if (origW > 0 && origH > 0 && (w != origW || h != origH)) {
                log("Bitmap OCR scaled " + origW + "x" + origH + " -> " + w + "x" + h
                        + " (client rescales coords)");
            }
            // 不主动 recycle：系统 OCR 回调可能异步，交由 GC 回收更安全
            return AicrInvoker.recognize(bitmap);
        } catch (Throwable t) {
            log("handleOcrBitmap error: " + t);
            return "{\"ok\":false,\"error\":\"" + escape(t.getClass().getSimpleName()) + "\"}";
        }
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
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

    /** 私有桥接 Binder：运行在 aicr 进程内，由 Tally 主进程 transact 调用。 */
    private static final class BridgeBinder extends Binder {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            try {
                switch (code) {
                    case HyperAiProtocol.TRANSACT_PING:
                        reply.writeString(buildStatus());
                        return true;
                    case HyperAiProtocol.TRANSACT_DIAG:
                        reply.writeString(AicrInvoker.getLastDiag());
                        return true;
                    case HyperAiProtocol.TRANSACT_OCR: {
                        data.enforceInterface(HyperAiProtocol.DESCRIPTOR);
                        int width = data.readInt();
                        int height = data.readInt();
                        byte[] jpeg = data.createByteArray();
                        log("OCR JPEG request " + width + "x" + height + " bytes=" + (jpeg == null ? 0 : jpeg.length));
                        String result = handleOcr(jpeg, width, height);
                        reply.writeString(result);
                        return true;
                    }
                    case HyperAiProtocol.TRANSACT_OCR_BITMAP: {
                        data.enforceInterface(HyperAiProtocol.DESCRIPTOR);
                        int width = data.readInt();
                        int height = data.readInt();
                        Bitmap bitmap = data.readParcelable(Bitmap.class.getClassLoader());
                        log("OCR Bitmap request orig=" + width + "x" + height
                                + " got=" + (bitmap == null ? "null" : (bitmap.getWidth() + "x" + bitmap.getHeight())));
                        String result = handleOcrBitmap(bitmap, width, height);
                        reply.writeString(result);
                        return true;
                    }
                    default:
                        return super.onTransact(code, data, reply, flags);
                }
            } catch (Throwable t) {
                log("BridgeBinder transact error code=" + code + ": " + t);
                try {
                    reply.writeString("{\"ok\":false,\"error\":\"bridge\"}");
                    return true;
                } catch (Throwable ignored) {
                    return false;
                }
            }
        }
    }
}
