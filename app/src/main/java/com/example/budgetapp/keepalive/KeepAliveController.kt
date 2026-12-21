package com.example.budgetapp.keepalive

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.budgetapp.service.KeepAliveService

/**
 * 统一协调应用前后台切换时的保活服务与后台隐藏。
 * Activity 计数由 MyApplication 的 ActivityLifecycleCallbacks 维护。
 *
 * 后台隐藏采用「离开应用后结束并移除最近任务」的方式，而不是只改 excludeFromRecents 标志：
 * 后者在部分 Android 版本 / 厂商 Recents 上对当前任务不生效。任务移除后进程由已启动的
 * 前台保活服务承接，所以自动记账、截图识别与周期提醒仍可运行；从桌面图标即可重新进入。
 */
object KeepAliveController {
    private const val TAG = "TallyKeepAliveController"
    private val startedActivities = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<Activity, Boolean>())
    )

    @JvmStatic
    fun onActivityStarted(context: Context, activity: Activity) {
        val first = synchronized(this) {
            startedActivities.add(activity)
            startedActivities.size == 1
        }
        Log.d(TAG, "onActivityStarted ${activity.javaClass.simpleName} -> active=${startedActivities.size}")
        if (!first) return
        try {
            if (KeepAliveSettings.isBackgroundHideRecentsEnabled(context)) {
                setExcludeFromRecents(context, true)
            }
            KeepAliveService.onUiForegroundChanged(context, true)
            if (KeepAliveSettings.isEnabled(context)) {
                // 前台是唯一可以安全调用 startForegroundService() 的时机：
                // 在这里确保保活服务已经启动，离开应用时不再从后台拉起新服务。
                KeepAliveService.startIfEnabled(context)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "onActivityStarted failed", t)
        }
        try {
            // 截图后 AI 识别悬浮窗：应用回到前台时顺带确保监听观察者已注册（已开启开关且已授权时）。
            com.example.budgetapp.capture.ScreenshotBubbleWatcher.startIfEnabled(context)
        } catch (t: Throwable) {
            Log.w(TAG, "ensure screenshot bubble service failed", t)
        }
    }

    @JvmStatic
    fun onActivityStopped(context: Context, activity: Activity) {
        val empty = synchronized(this) {
            startedActivities.remove(activity)
            startedActivities.isEmpty()
        }
        Log.d(TAG, "onActivityStopped ${activity.javaClass.simpleName} -> active=${startedActivities.size}")
        if (!empty) return
        try {
            // 不在这里 startForegroundService()：Activity 已经 stop 时应用处于后台，
            // 部分系统（HyperOS）会立即冻结进程，服务来不及 startForeground() 就会超时崩溃；
            // 保活服务只在前台启动并常驻，这里仅恢复普通通知样式。
            KeepAliveService.onUiForegroundChanged(context, false)
            if (KeepAliveSettings.isBackgroundHideRecentsEnabled(context)) {
                val appContext = context.applicationContext
                // 改用 setExcludeFromRecents(true) 隐藏最近任务卡片，而不是 finishAndRemoveTask() 销毁任务栈，
                // 这样从桌面或「正在导入」通知回到前台时，仍能恢复到后台前的最后一个界面。
                Handler(Looper.getMainLooper()).postDelayed({
                    val stillBackground = synchronized(this) { startedActivities.isEmpty() }
                    val waitingResult = com.example.budgetapp.util.PickerGuard.isActive()
                    if (stillBackground && !waitingResult
                        && KeepAliveSettings.isBackgroundHideRecentsEnabled(appContext)) {
                        setExcludeFromRecents(appContext, true)
                    }
                }, 260L)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "onActivityStopped failed", t)
        }
    }

    private fun setExcludeFromRecents(context: Context, exclude: Boolean) {
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
            for (task in am.appTasks) {
                task.setExcludeFromRecents(exclude)
            }
            Log.d(TAG, "setExcludeFromRecents($exclude) applied")
        } catch (t: Throwable) {
            Log.w(TAG, "setExcludeFromRecents failed", t)
        }
    }
}
