package com.example.budgetapp;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * 校验备份导入偏好过滤规则，防止不可信备份覆写 AI 接口地址、WebDAV 配置、应用锁或令牌。
 */
public class BackupSensitivePrefKeyTest {

    @Test
    public void blocksSensitiveAndRedirectableKeys() {
        assertTrue(BackupManager.isSensitivePrefKey(null));
        assertTrue(BackupManager.isSensitivePrefKey(""));
        assertTrue(BackupManager.isSensitivePrefKey("ai_base_url"));
        assertTrue(BackupManager.isSensitivePrefKey("ai_text_base_url"));
        assertTrue(BackupManager.isSensitivePrefKey("ai_vision_base_url"));
        assertTrue(BackupManager.isSensitivePrefKey("ai_audio_base_url"));
        assertTrue(BackupManager.isSensitivePrefKey("ai_api_key"));
        assertTrue(BackupManager.isSensitivePrefKey("ai_accounting_enabled"));
        assertTrue(BackupManager.isSensitivePrefKey("webdav_url"));
        assertTrue(BackupManager.isSensitivePrefKey("webdav_username"));
        assertTrue(BackupManager.isSensitivePrefKey("webdav_password"));
        assertTrue(BackupManager.isSensitivePrefKey("webdav_auto_sync"));
        assertTrue(BackupManager.isSensitivePrefKey("app_lock_password_hash"));
        assertTrue(BackupManager.isSensitivePrefKey("biometric_enabled"));
        assertTrue(BackupManager.isSensitivePrefKey("mcp_token"));
        assertTrue(BackupManager.isSensitivePrefKey("room_secret"));
    }

    @Test
    public void allowsNormalDisplayPreferences() {
        assertFalse(BackupManager.isSensitivePrefKey("monthly_budget"));
        assertFalse(BackupManager.isSensitivePrefKey("is_budget_enabled"));
        assertFalse(BackupManager.isSensitivePrefKey("default_currency_symbol"));
        assertFalse(BackupManager.isSensitivePrefKey("miuix_color_mode"));
        assertFalse(BackupManager.isSensitivePrefKey("active_ledger_id"));
    }
}
