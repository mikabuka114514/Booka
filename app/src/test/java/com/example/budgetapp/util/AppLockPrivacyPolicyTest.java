package com.example.budgetapp.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppLockPrivacyPolicyTest {

    @Test
    public void showsMaskIndependentlyOfPasswordSetting() {
        assertTrue(AppLockPrivacyPolicy.shouldShowAfterPause(true));
        assertFalse(AppLockPrivacyPolicy.shouldShowAfterPause(false));
        assertTrue(AppLockPrivacyPolicy.shouldShowAfterScreenOff(true));
        assertFalse(AppLockPrivacyPolicy.shouldShowAfterScreenOff(false));
    }

    @Test
    public void hidesMaskOnlyWhenNoPasswordOrUnlocked() {
        assertFalse(AppLockPrivacyPolicy.shouldHideOnResume(true, false));
        assertTrue(AppLockPrivacyPolicy.shouldHideOnResume(true, true));
        assertTrue(AppLockPrivacyPolicy.shouldHideOnResume(false, false));
    }
}
