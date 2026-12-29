package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * 应用锁密码的统一读写入口。
 *
 * <ul>
 *   <li>新密码只保存 PBKDF2-HmacSHA256 加盐哈希（格式 {@code pbkdf2$iterations$salt$hash}），不再落明文；</li>
 *   <li>旧版本明文 {@code app_password} 在下次校验通过时自动迁移为哈希并删除明文；</li>
 *   <li>连续输错 {@link #MAX_ATTEMPTS} 次进入 {@link #LOCKOUT_MS} 毫秒冷却期；</li>
 *   <li>备份导出/导入会把含 password 的键全部剔除，因此主密码不会随备份文件流转。</li>
 * </ul>
 */
public final class AppLock {
    private static final String PREFS = "app_prefs";
    private static final String KEY_HASH = "app_password_hash";
    private static final String KEY_LEGACY = "app_password";
    private static final String KEY_FAIL_COUNT = "app_lock_fail_count";
    private static final String KEY_LOCK_UNTIL = "app_lock_lockout_until";
    private static final String KEY_BIOMETRIC = "biometric_enabled";
    private static final String KEY_PRIVACY_MASK = "app_lock_privacy_mask_enabled";

    private static final int ITERATIONS = 100_000;
    private static final int SALT_BYTES = 16;
    private static final int HASH_BITS = 256;
    public static final int MAX_ATTEMPTS = 5;
    public static final long LOCKOUT_MS = 30_000L;

    private AppLock() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isPasswordSet(Context context) {
        if (context == null) return false;
        SharedPreferences p = prefs(context);
        return !isBlank(p.getString(KEY_HASH, "")) || !isBlank(p.getString(KEY_LEGACY, ""));
    }

    /** 应用进入后台或息屏时是否展示隐私遮罩，默认开启。 */
    public static boolean isPrivacyMaskEnabled(Context context) {
        if (context == null) return true;
        return prefs(context).getBoolean(KEY_PRIVACY_MASK, true);
    }

    public static void setPrivacyMaskEnabled(Context context, boolean enabled) {
        if (context == null) return;
        prefs(context).edit().putBoolean(KEY_PRIVACY_MASK, enabled).apply();
    }

    /** 设置或清除应用锁密码（空串/null 表示清除并同时关闭生物识别）。 */
    public static void setPassword(Context context, String password) {
        if (context == null) return;
        SharedPreferences.Editor e = prefs(context).edit();
        e.putInt(KEY_FAIL_COUNT, 0).putLong(KEY_LOCK_UNTIL, 0L);
        if (password == null || password.isEmpty()) {
            e.remove(KEY_HASH).remove(KEY_LEGACY).putBoolean(KEY_BIOMETRIC, false);
        } else {
            e.putString(KEY_HASH, hashPassword(password));
            e.remove(KEY_LEGACY);
        }
        e.apply();
    }

    /**
     * 校验密码。已存哈希时走 PBKDF2 校验；只有旧版明文时才做常量时间比较并在成功后自动迁移。
     */
    public static boolean verifyPassword(Context context, String input) {
        if (context == null || input == null) return false;
        SharedPreferences p = prefs(context);
        String stored = p.getString(KEY_HASH, "");
        if (!isBlank(stored)) {
            return verifyHash(stored, input);
        }
        String legacy = p.getString(KEY_LEGACY, "");
        if (isBlank(legacy)) return false;
        boolean ok = MessageDigest.isEqual(
                legacy.getBytes(StandardCharsets.UTF_8), input.getBytes(StandardCharsets.UTF_8));
        if (ok) {
            p.edit().putString(KEY_HASH, hashPassword(input)).remove(KEY_LEGACY).apply();
        }
        return ok;
    }

    /** 冷却期剩余毫秒数（0 表示当前可以尝试解锁）。 */
    public static long lockoutRemainingMs(Context context) {
        if (context == null) return 0L;
        long until = prefs(context).getLong(KEY_LOCK_UNTIL, 0L);
        return Math.max(0L, until - System.currentTimeMillis());
    }

    /**
     * 记录一次密码错误。达到上限后进入冷却期并清零计数；返回剩余冷却毫秒数（0 表示尚未锁定）。
     */
    public static long recordFailure(Context context) {
        if (context == null) return 0L;
        SharedPreferences p = prefs(context);
        int count = p.getInt(KEY_FAIL_COUNT, 0) + 1;
        if (count >= MAX_ATTEMPTS) {
            p.edit().putInt(KEY_FAIL_COUNT, 0)
                    .putLong(KEY_LOCK_UNTIL, System.currentTimeMillis() + LOCKOUT_MS).apply();
            return LOCKOUT_MS;
        }
        p.edit().putInt(KEY_FAIL_COUNT, count).apply();
        return 0L;
    }

    /** 解锁成功后清空失败计数与冷却时间。 */
    public static void recordSuccess(Context context) {
        if (context == null) return;
        prefs(context).edit().putInt(KEY_FAIL_COUNT, 0).putLong(KEY_LOCK_UNTIL, 0L).apply();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isEmpty();
    }

    private static String hashPassword(String password) {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        byte[] hash = pbkdf2(password, salt, ITERATIONS);
        return "pbkdf2$" + ITERATIONS + "$"
                + Base64.encodeToString(salt, Base64.NO_WRAP) + "$"
                + Base64.encodeToString(hash, Base64.NO_WRAP);
    }

    private static boolean verifyHash(String stored, String input) {
        try {
            String[] parts = stored.split("\\$");
            if (parts.length != 4 || !"pbkdf2".equals(parts[0])) return false;
            int iterations = Integer.parseInt(parts[1]);
            if (iterations <= 0 || iterations > 2_000_000) return false;
            byte[] salt = Base64.decode(parts[2], Base64.NO_WRAP);
            byte[] expected = Base64.decode(parts[3], Base64.NO_WRAP);
            byte[] actual = pbkdf2(input, salt, iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (Throwable t) {
            return false;
        }
    }

    private static byte[] pbkdf2(String password, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS);
            try {
                return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec).getEncoded();
            } finally {
                spec.clearPassword();
            }
        } catch (Exception e) {
            throw new IllegalStateException("PBKDF2 unavailable", e);
        }
    }
}