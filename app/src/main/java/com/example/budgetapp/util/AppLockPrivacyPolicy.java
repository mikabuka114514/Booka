package com.example.budgetapp.util;

/**
 * 应用锁隐私遮罩的纯判定逻辑，便于单元测试覆盖。
 */
public final class AppLockPrivacyPolicy {

    private AppLockPrivacyPolicy() {
    }

    /** 页面进入后台（onPause/ON_STOP/息屏）且开启隐私遮罩时展示遮罩（独立于应用锁密码）。 */
    public static boolean shouldShowAfterPause(boolean privacyMaskEnabled) {
        return privacyMaskEnabled;
    }

    /** 回到前台时，仅当未设置应用锁或本次会话已解锁才撤下遮罩。 */
    public static boolean shouldHideOnResume(boolean passwordSet, boolean unlocked) {
        return !passwordSet || unlocked;
    }

    /** 息屏时开启隐私遮罩即展示遮罩（独立于应用锁密码）。 */
    public static boolean shouldShowAfterScreenOff(boolean privacyMaskEnabled) {
        return privacyMaskEnabled;
    }
}
