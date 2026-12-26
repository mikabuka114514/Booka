package com.example.budgetapp.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.example.budgetapp.R

/**
 * 动态应用桌面图标管理器。
 *
 * 通过启用/禁用 AndroidManifest 中挂有 MAIN/LAUNCHER 的 activity-alias 实现切换。
 * MainActivity 本身始终保持启用，确保内部跳转、小爱 Deep Link 与外部 Intent 不受影响。
 */
object AppIconManager {

    enum class AppIcon(
        val key: String,
        val displayName: String,
        val aliasClassName: String,
        @DrawableRes val previewRes: Int,
        val isDefault: Boolean = false
    ) {
        DEFAULT(
            key = "default",
            displayName = "默认",
            aliasClassName = "com.example.budgetapp.MainActivityDefault",
            previewRes = R.mipmap.ic_launcher,
            isDefault = true
        ),
        MARCH7_HUNT(
            key = "march7_hunt",
            displayName = "三月七-巡猎",
            aliasClassName = "com.example.budgetapp.MainActivityMarch7Hunt",
            previewRes = R.mipmap.ic_launcher_march7_hunt
        ),
        MARCH7_ALT1(
            key = "march7_alt1",
            displayName = "应用图标 1",
            aliasClassName = "com.example.budgetapp.MainActivityMarch7Alt1",
            previewRes = R.mipmap.ic_launcher_march7_alt1
        ),
        MARCH7_ALT2(
            key = "march7_alt2",
            displayName = "应用图标 2",
            aliasClassName = "com.example.budgetapp.MainActivityMarch7Alt2",
            previewRes = R.mipmap.ic_launcher_march7_alt2
        ),
        MARCH7_ALT3(
            key = "march7_alt3",
            displayName = "应用图标 3",
            aliasClassName = "com.example.budgetapp.MainActivityMarch7Alt3",
            previewRes = R.mipmap.ic_launcher_march7_alt3
        ),
        ALT4(
            key = "alt4",
            displayName = "应用图标 4",
            aliasClassName = "com.example.budgetapp.MainActivityAlt4",
            previewRes = R.mipmap.ic_launcher_alt4
        ),
        ALT5(
            key = "alt5",
            displayName = "应用图标 5",
            aliasClassName = "com.example.budgetapp.MainActivityAlt5",
            previewRes = R.mipmap.ic_launcher_alt5
        );

        companion object {
            fun fromKey(key: String?): AppIcon = entries.firstOrNull { it.key == key } ?: DEFAULT
        }
    }

    /**
     * 以 PackageManager 组件启用状态为准读取当前生效的桌面图标。
     */
    fun getCurrentIcon(context: Context): AppIcon {
        val pm = context.packageManager
        val pkg = context.packageName
        for (icon in AppIcon.entries) {
            val state = pm.getComponentEnabledSetting(ComponentName(pkg, icon.aliasClassName))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return icon
            }
        }
        return AppIcon.DEFAULT
    }

    /**
     * 切换桌面图标：先启用目标别名，再禁用其余别名，避免桌面入口短暂丢失。
     * 返回 true 表示状态有变更，false 表示已经是目标图标。
     */
    fun switchIcon(context: Context, target: AppIcon): Boolean {
        val current = getCurrentIcon(context)
        if (current == target) return false

        val pm = context.packageManager
        val pkg = context.packageName
        val flags = PackageManager.DONT_KILL_APP

        // 先启用目标，确保任何时刻都至少有一个 LAUNCHER 入口可用
        pm.setComponentEnabledSetting(
            ComponentName(pkg, target.aliasClassName),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            flags
        )
        // 再禁用其他别名
        for (icon in AppIcon.entries) {
            if (icon != target) {
                pm.setComponentEnabledSetting(
                    ComponentName(pkg, icon.aliasClassName),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    flags
                )
            }
        }
        return true
    }
}
