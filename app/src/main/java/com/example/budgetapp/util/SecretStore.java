package com.example.budgetapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 敏感配置（AI API Key、WebDAV 密码、MCP 令牌等）的本地加密存储。
 *
 * <p>使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密后，以 {@code enc:v1:<base64(iv||cipher)>}
 * 形式存回原 SharedPreferences 键。读取旧版明文值时自动透明升级为密文；设备 Keystore 不可用时
 * 退化为原样保存（保证功能可用，敏感键仍会被备份导出过滤掉）。</p>
 */
public final class SecretStore {
    private static final String TAG = "BookaSecretStore";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "booka_secret_store_v1";
    private static final String PREFIX = "enc:v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_BITS = 128;
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BYTES = 16;

    private SecretStore() {
    }

    private static SecretKey cachedKey;

    private static synchronized SecretKey getOrCreateKey() throws Exception {
        if (cachedKey != null) return cachedKey;
        KeyStore ks = KeyStore.getInstance(KEYSTORE);
        ks.load(null);
        KeyStore.Entry entry = ks.getEntry(ALIAS, null);
        if (entry instanceof KeyStore.SecretKeyEntry) {
            cachedKey = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            return cachedKey;
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();
        generator.init(spec);
        cachedKey = generator.generateKey();
        return cachedKey;
    }

    private static String decryptRaw(String stored) throws Exception {
        byte[] combined = Base64.decode(stored.substring(PREFIX.length()), Base64.NO_WRAP);
        if (combined.length < GCM_IV_BYTES + GCM_TAG_BYTES) {
            throw new IllegalArgumentException("invalid encrypted payload");
        }
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, combined, 0, GCM_IV_BYTES));
        byte[] plain = cipher.doFinal(combined, GCM_IV_BYTES, combined.length - GCM_IV_BYTES);
        return new String(plain, StandardCharsets.UTF_8);
    }

    /** 加密明文；空串返回空串；Keystore 不可用或加解密往返校验失败时返回空串，拒绝明文落盘。 */
    public static String encrypt(Context context, String plainText) {
        if (plainText == null || plainText.isEmpty()) return "";
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] iv = cipher.getIV();
            if (iv == null || iv.length != GCM_IV_BYTES) {
                Log.e(TAG, "unexpected GCM IV length, refusing plaintext fallback");
                return "";
            }
            byte[] ciphertext = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            String encrypted = PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP);
            if (!plainText.equals(decryptRaw(encrypted))) {
                Log.e(TAG, "keystore round-trip mismatch, refusing plaintext fallback");
                return "";
            }
            return encrypted;
        } catch (Throwable t) {
            Log.e(TAG, "encrypt failed, refusing plaintext fallback", t);
            cachedKey = null;
            return "";
        }
    }

    /** 解密存储值；非密文（旧版明文/空串）原样返回；密文损坏时返回空串按“未配置”处理。 */
    public static String decrypt(Context context, String stored) {
        if (stored == null || stored.isEmpty()) return "";
        if (!stored.startsWith(PREFIX)) return stored;
        try {
            return decryptRaw(stored);
        } catch (Throwable t) {
            Log.w(TAG, "decrypt failed", t);
            cachedKey = null;
            return "";
        }
    }

    /** 读取敏感偏好：密文自动解密；旧版明文透明升级为密文后返回原值。 */
    public static String getSecret(Context context, String prefsName, String key) {
        if (context == null) return "";
        SharedPreferences p = context.getApplicationContext().getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        String stored = p.getString(key, "");
        if (stored == null || stored.isEmpty()) return "";
        if (stored.startsWith(PREFIX)) return decrypt(context, stored);
        String encrypted = encrypt(context, stored);
        if (encrypted.startsWith(PREFIX) && !encrypted.equals(stored)) {
            p.edit().putString(key, encrypted).apply();
        }
        return stored;
    }

    /** 写入敏感偏好（加密后保存）；空值表示删除该键。 */
    public static void putSecret(Context context, String prefsName, String key, String value) {
        if (context == null) return;
        SharedPreferences p = context.getApplicationContext().getSharedPreferences(prefsName, Context.MODE_PRIVATE);
        if (value == null || value.isEmpty()) {
            p.edit().remove(key).apply();
        } else {
            p.edit().putString(key, encrypt(context, value)).apply();
        }
    }
}