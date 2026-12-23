package com.example.budgetapp.util.autotrack;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import com.example.budgetapp.ui.AutoTrackConfirmState;
import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypted, bounded crash-recovery snapshot for live confirmation prompts.
 *
 * <p>The Android Keystore AES-GCM key never leaves the device. Raw notification/page text,
 * OCR text, image paths and photo URIs are deliberately excluded from recovery snapshots.
 * The restored prompt keeps the normalized transaction fields and asks the user to review
 * them again before saving.</p>
 */
public final class AutoTrackConfirmRecoveryStore {
    private static final String TAG = "AutoTrackRecovery";
    private static final String PREFS_NAME = "auto_track_confirm_recovery";
    private static final String PREF_ENCRYPTED = "snapshot_v1";
    private static final String KEY_ALIAS = "io.github.poorka.booka.autotrack.confirm.recovery.v1";
    private static final int SNAPSHOT_VERSION = 1;
    private static final long PENDING_TTL_MS = 24L * 60L * 60L * 1000L;
    private static final long ACTIVE_TTL_MS = 48L * 60L * 60L * 1000L;
    private static final int GCM_TAG_BITS = 128;
    private static final int MAX_SNAPSHOT_BYTES = 1024 * 1024;
    private static final int MAX_FIELD_CHARS = 512;
    private static final Gson GSON = new Gson();

    private AutoTrackConfirmRecoveryStore() {
    }

    public static final class RestoredSnapshot {
        public String activeKey = "";
        public AutoTrackConfirmItem activeItem;
        public RecoveryDraft activeDraft;
        public final List<AutoTrackConfirmQueue.Entry> pending =
                new ArrayList<>();
    }

    @androidx.annotation.Keep
    private static final class Snapshot {
        int version = SNAPSHOT_VERSION;
        long savedAt;
        String activeKey = "";
        RecoveryItem activeItem;
        RecoveryDraft activeDraft;
        List<RecoveryEntry> pending = new ArrayList<>();
    }

    @androidx.annotation.Keep
    private static final class RecoveryEntry {
        String key = "";
        long queuedAt;
        RecoveryItem item;
    }

    /** Whitelisted prompt fields only. No raw source text, screenshot path or photo URI. */
    @androidx.annotation.Keep
    private static final class RecoveryItem {
        String packageName = "";
        String appName = "";
        double amount;
        int type;
        String category = "";
        String subCategory = "";
        String note = "";
        String merchant = "";
        String summary = "";
        String remark = "";
        int assetId = -1;
        String currencySymbol = "¥";
        long transactionTime;
        double confidence;
        String decisionSource = "";
        String confirmReason = "";
        boolean requiresAmountReview;
        String amountReviewWarning = "";
        boolean affectsAssets = true;
        boolean aiUsed;
        String sourceKind = "";
        long ledgerId;
        String matchedRuleKeyword = "";
        boolean disableFingerprint;
        int batchIndex = -1;
        String fingerprintExact = "";
        String fingerprintShort = "";
        String fingerprintOrderId = "";
        String fingerprintTransactionId = "";
        String fingerprintCounterparty = "";
        int fingerprintTimePrecision;
        boolean excludeFromStats;
        boolean excludeFromBudget;
        boolean refundInflow;

        static RecoveryItem from(AutoTrackConfirmItem item) {
            if (item == null) return null;
            RecoveryItem out = new RecoveryItem();
            out.packageName = safe(item.packageName);
            out.appName = safe(item.appName);
            out.amount = item.amount;
            out.type = item.type;
            out.category = safe(item.category);
            out.subCategory = safe(item.subCategory);
            out.note = safe(item.note);
            out.merchant = safe(item.merchant);
            out.summary = safe(item.summary);
            out.remark = safe(item.remark);
            out.assetId = item.assetId;
            out.currencySymbol = safeOr(item.currencySymbol, "¥");
            out.transactionTime = item.transactionTime;
            out.confidence = item.confidence;
            out.decisionSource = safe(item.decisionSource);
            out.confirmReason = safe(item.confirmReason);
            out.requiresAmountReview = item.requiresAmountReview;
            out.amountReviewWarning = safe(item.amountReviewWarning);
            out.affectsAssets = item.affectsAssets;
            out.aiUsed = item.aiUsed;
            out.sourceKind = safe(item.sourceKind);
            out.ledgerId = item.ledgerId;
            out.matchedRuleKeyword = safe(item.matchedRuleKeyword);
            out.disableFingerprint = item.disableFingerprint;
            out.batchIndex = item.batchIndex;
            out.fingerprintExact = safe(item.fingerprintExact);
            out.fingerprintShort = safe(item.fingerprintShort);
            out.fingerprintOrderId = safe(item.fingerprintOrderId);
            out.fingerprintTransactionId = safe(item.fingerprintTransactionId);
            out.fingerprintCounterparty = safe(item.fingerprintCounterparty);
            out.fingerprintTimePrecision = item.fingerprintTimePrecision;
            out.excludeFromStats = item.excludeFromStats;
            out.excludeFromBudget = item.excludeFromBudget;
            out.refundInflow = item.refundInflow;
            return out;
        }

        static RecoveryItem fromDraft(RecoveryDraft draft) {
            if (draft == null) return null;
            RecoveryItem out = new RecoveryItem();
            if (draft.amountText != null && !draft.amountText.trim().isEmpty()) {
                try {
                    out.amount = Double.parseDouble(draft.amountText.trim());
                } catch (NumberFormatException ignored) {
                    out.amount = 0d;
                }
            }
            out.type = draft.type;
            out.category = safe(draft.category);
            out.subCategory = safe(draft.subCategory);
            out.note = safe(draft.note);
            out.remark = safe(draft.remark);
            out.assetId = draft.selectedAssetId >= 0 ? draft.selectedAssetId : draft.matchedAssetId;
            out.currencySymbol = safeOr(draft.currencySymbol, "¥");
            out.transactionTime = draft.transactionTime;
            out.amountReviewWarning = safe(draft.confirmationReviewWarning);
            out.requiresAmountReview = !out.amountReviewWarning.isEmpty();
            out.ledgerId = draft.ledgerId;
            out.disableFingerprint = draft.disableFingerprint;
            out.batchIndex = draft.batchIndex;
            out.fingerprintExact = safe(draft.fingerprintExact);
            out.fingerprintShort = safe(draft.fingerprintShort);
            out.fingerprintOrderId = safe(draft.fingerprintOrderId);
            out.fingerprintTransactionId = safe(draft.fingerprintTransactionId);
            out.fingerprintCounterparty = safe(draft.fingerprintCounterparty);
            out.fingerprintTimePrecision = draft.fingerprintTimePrecision;
            out.excludeFromStats = draft.excludeFromStats;
            out.excludeFromBudget = draft.excludeFromBudget;
            out.refundInflow = draft.refundInflow;
            return out;
        }

        AutoTrackConfirmItem toItem() {
            AutoTrackConfirmItem out = new AutoTrackConfirmItem();
            out.packageName = safe(packageName);
            out.appName = safe(appName);
            out.amount = amount;
            out.type = type;
            out.category = safe(category);
            out.subCategory = safe(subCategory);
            out.note = safe(note);
            out.merchant = safe(merchant);
            out.summary = safe(summary);
            out.remark = safe(remark);
            out.assetId = assetId;
            out.currencySymbol = safeOr(currencySymbol, "¥");
            out.transactionTime = transactionTime;
            out.confidence = confidence;
            out.decisionSource = safe(decisionSource);
            out.confirmReason = safe(confirmReason);
            out.requiresAmountReview = requiresAmountReview;
            out.amountReviewWarning = safe(amountReviewWarning);
            out.affectsAssets = affectsAssets;
            out.aiUsed = aiUsed;
            out.sourceKind = safe(sourceKind);
            out.ledgerId = ledgerId;
            out.matchedRuleKeyword = safe(matchedRuleKeyword);
            out.disableFingerprint = disableFingerprint;
            out.batchIndex = batchIndex;
            out.fingerprintExact = safe(fingerprintExact);
            out.fingerprintShort = safe(fingerprintShort);
            out.fingerprintOrderId = safe(fingerprintOrderId);
            out.fingerprintTransactionId = safe(fingerprintTransactionId);
            out.fingerprintCounterparty = safe(fingerprintCounterparty);
            out.fingerprintTimePrecision = fingerprintTimePrecision;
            out.excludeFromStats = excludeFromStats;
            out.excludeFromBudget = excludeFromBudget;
            out.refundInflow = refundInflow;
            // Deliberately not restored: sourceText, photoPath and candidates.
            out.sourceText = "";
            out.photoPath = "";
            return out;
        }
    }

    /** Editable confirmation fields, encrypted together with the active prompt. */
    @androidx.annotation.Keep
    public static final class RecoveryDraft {
        public String amountText = "";
        public String confirmationReviewWarning = "";
        public boolean disableFingerprint;
        public int batchIndex = -1;
        public int type;
        public String category = "";
        public String subCategory;
        public String customCategory = "";
        public String note = "";
        public String remark = "";
        public String targetObject = "";
        public int matchedAssetId;
        public int selectedAssetId = -1;
        public int transferToAssetId = -1;
        public String currencySymbol = "¥";
        public long transactionTime;
        public boolean excludeFromBudget;
        public boolean excludeFromStats;
        public boolean refundInflow;
        public boolean isReimbursable;
        public String tags = "";
        public long ledgerId;
        public String suggestedCategory = "";
        public String suggestedSubCategory = "";
        public boolean suggestedModelAssisted;
        public String accuracySource = "";
        public String fingerprintExact = "";
        public String fingerprintShort = "";
        public String fingerprintOrderId = "";
        public String fingerprintTransactionId = "";
        public String fingerprintCounterparty = "";
        public int fingerprintTimePrecision;
        public long fingerprintReservedAt;

        static RecoveryDraft from(AutoTrackConfirmState state) {
            if (state == null || !state.active) return null;
            RecoveryDraft out = new RecoveryDraft();
            out.amountText = safe(state.amountText);
            out.confirmationReviewWarning = safe(state.confirmationReviewWarning);
            out.disableFingerprint = state.disableFingerprint;
            out.batchIndex = state.batchIndex;
            out.type = state.type;
            out.category = safe(state.category);
            out.subCategory = state.subCategory == null ? null : safe(state.subCategory);
            out.customCategory = safe(state.customCategory);
            out.note = safe(state.note);
            out.remark = safe(state.remark);
            out.targetObject = safe(state.targetObject);
            out.matchedAssetId = state.matchedAssetId;
            out.selectedAssetId = state.selectedAssetId;
            out.transferToAssetId = state.transferToAssetId;
            out.currencySymbol = safeOr(state.currencySymbol, "¥");
            out.transactionTime = state.transactionTime;
            out.excludeFromBudget = state.excludeFromBudget;
            out.excludeFromStats = state.excludeFromStats;
            out.refundInflow = state.refundInflow;
            out.isReimbursable = state.isReimbursable;
            out.tags = safe(state.tags);
            out.ledgerId = state.ledgerId;
            out.suggestedCategory = safe(state.suggestedCategory);
            out.suggestedSubCategory = safe(state.suggestedSubCategory);
            out.suggestedModelAssisted = state.suggestedModelAssisted;
            out.accuracySource = safe(state.accuracySource);
            out.fingerprintExact = safe(state.fingerprintExact);
            out.fingerprintShort = safe(state.fingerprintShort);
            out.fingerprintOrderId = safe(state.fingerprintOrderId);
            out.fingerprintTransactionId = safe(state.fingerprintTransactionId);
            out.fingerprintCounterparty = safe(state.fingerprintCounterparty);
            out.fingerprintTimePrecision = state.fingerprintTimePrecision;
            out.fingerprintReservedAt = state.fingerprintReservedAt;
            return out;
        }

        static RecoveryItem fromDraft(RecoveryDraft draft) {
            if (draft == null) return null;
            RecoveryItem out = new RecoveryItem();
            try {
                String amount = safe(draft.amountText).replace(",", "").trim();
                out.amount = amount.isEmpty() ? 0d : Double.parseDouble(amount);
                if (Double.isNaN(out.amount) || Double.isInfinite(out.amount) || out.amount < 0d) {
                    out.amount = 0d;
                }
            } catch (RuntimeException ignored) {
                out.amount = 0d;
            }
            out.type = draft.type;
            out.category = safe(draft.category);
            out.subCategory = safe(draft.subCategory);
            out.note = safe(draft.note);
            out.remark = safe(draft.remark);
            out.assetId = draft.matchedAssetId;
            out.currencySymbol = safeOr(draft.currencySymbol, "¥");
            out.transactionTime = draft.transactionTime;
            out.ledgerId = draft.ledgerId;
            out.requiresAmountReview = true;
            String savedWarning = safe(draft.confirmationReviewWarning);
            out.amountReviewWarning = savedWarning.isEmpty()
                    ? "已从恢复草稿重建确认项，请重新核对金额和交易状态。"
                    : savedWarning;
            out.disableFingerprint = draft.disableFingerprint;
            out.batchIndex = draft.batchIndex;
            out.excludeFromBudget = draft.excludeFromBudget;
            out.excludeFromStats = draft.excludeFromStats;
            out.refundInflow = draft.refundInflow;
            out.fingerprintExact = safe(draft.fingerprintExact);
            out.fingerprintShort = safe(draft.fingerprintShort);
            out.fingerprintOrderId = safe(draft.fingerprintOrderId);
            out.fingerprintTransactionId = safe(draft.fingerprintTransactionId);
            out.fingerprintCounterparty = safe(draft.fingerprintCounterparty);
            out.fingerprintTimePrecision = draft.fingerprintTimePrecision;
            out.affectsAssets = true;
            return out;
        }

        public void apply(AutoTrackConfirmState state) {
            if (state == null) return;
            state.active = true;
            state.sessionVersion++;
            state.aiRecognizing = false;
            state.amountText = safe(amountText);
            state.confirmationReviewWarning = safe(confirmationReviewWarning);
            state.disableFingerprint = disableFingerprint;
            state.batchIndex = batchIndex;
            state.type = type;
            state.category = safe(category);
            state.subCategory = subCategory == null ? null : safe(subCategory);
            state.customCategory = safe(customCategory);
            state.note = safe(note);
            state.remark = safe(remark);
            state.targetObject = safe(targetObject);
            state.matchedAssetId = matchedAssetId;
            state.selectedAssetId = selectedAssetId;
            state.transferToAssetId = transferToAssetId;
            state.currencySymbol = safeOr(currencySymbol, "¥");
            state.photoPath = null;
            state.transactionTime = transactionTime;
            state.excludeFromBudget = excludeFromBudget;
            state.excludeFromStats = excludeFromStats;
            state.refundInflow = refundInflow;
            state.isReimbursable = isReimbursable;
            state.tags = safe(tags);
            state.ledgerId = ledgerId;
            state.suggestedCategory = safe(suggestedCategory);
            state.suggestedSubCategory = safe(suggestedSubCategory);
            state.suggestedModelAssisted = suggestedModelAssisted;
            state.accuracySource = safe(accuracySource);
            state.fingerprintExact = safe(fingerprintExact);
            state.fingerprintShort = safe(fingerprintShort);
            state.fingerprintOrderId = safe(fingerprintOrderId);
            state.fingerprintTransactionId = safe(fingerprintTransactionId);
            state.fingerprintCounterparty = safe(fingerprintCounterparty);
            state.fingerprintTimePrecision = fingerprintTimePrecision;
            state.fingerprintReservedAt = fingerprintReservedAt;
            // Sensitive raw page/notification context is never persisted.
            state.sourceText = "";
            state.sourcePackage = "";
            state.sourceApp = "";
        }
    }

    public static synchronized boolean save(
            Context context,
            String activeKey,
            AutoTrackConfirmItem activeItem,
            AutoTrackConfirmState activeState,
            List<AutoTrackConfirmQueue.Entry> pending) {
        if (context == null) return false;
        try {
            Snapshot snapshot = new Snapshot();
            snapshot.savedAt = System.currentTimeMillis();
            snapshot.activeKey = safe(activeKey);
            snapshot.activeItem = RecoveryItem.from(activeItem);
            snapshot.activeDraft = RecoveryDraft.from(activeState);
            if (snapshot.activeItem == null && snapshot.activeDraft != null) {
                snapshot.activeItem = RecoveryItem.fromDraft(snapshot.activeDraft);
            }
            if (pending != null) {
                for (AutoTrackConfirmQueue.Entry entry : pending) {
                    if (entry == null || entry.item == null || entry.key == null) continue;
                    RecoveryEntry stored = new RecoveryEntry();
                    stored.key = safe(entry.key);
                    stored.queuedAt = entry.enqueuedAt > 0L
                            ? entry.enqueuedAt : snapshot.savedAt;
                    stored.item = RecoveryItem.from(entry.item);
                    snapshot.pending.add(stored);
                    if (snapshot.pending.size() >= AutoTrackConfirmQueue.DEFAULT_MAX_ITEMS) break;
                }
            }

            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            if (snapshot.activeItem == null && snapshot.activeDraft == null && snapshot.pending.isEmpty()) {
                return prefs.edit().remove(PREF_ENCRYPTED).commit();
            }
            String json = GSON.toJson(snapshot);
            if (json.getBytes(StandardCharsets.UTF_8).length > MAX_SNAPSHOT_BYTES) {
                throw new IllegalStateException("confirmation recovery snapshot exceeds the size limit");
            }
            String encrypted = encrypt(json);
            return prefs.edit().putString(PREF_ENCRYPTED, encrypted).commit();
        } catch (Throwable error) {
            Log.w(TAG, "Unable to persist encrypted confirmation recovery snapshot", error);
            return false;
        }
    }

    public static synchronized RestoredSnapshot load(Context context) {
        RestoredSnapshot restored = new RestoredSnapshot();
        if (context == null) return restored;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String encrypted = prefs.getString(PREF_ENCRYPTED, "");
        if (encrypted == null || encrypted.isEmpty()) return restored;

        try {
            Snapshot snapshot = GSON.fromJson(decrypt(encrypted), Snapshot.class);
            if (snapshot == null || snapshot.version != SNAPSHOT_VERSION) {
                prefs.edit().remove(PREF_ENCRYPTED).commit();
                return restored;
            }
            long now = System.currentTimeMillis();
            boolean hasSavedAt = snapshot.savedAt > 0L;
            boolean activeFresh = snapshot.activeItem != null && hasSavedAt
                    && ageWithin(snapshot.savedAt, now, ACTIVE_TTL_MS);
            if (activeFresh) {
                restored.activeKey = safe(snapshot.activeKey);
                restored.activeItem = snapshot.activeItem.toItem();
                restored.activeDraft = snapshot.activeDraft != null
                        ? snapshot.activeDraft
                        : new RecoveryDraft();
            }
            if (snapshot.pending != null) {
                for (RecoveryEntry entry : snapshot.pending) {
                    if (entry == null || entry.item == null || entry.key == null
                            || entry.key.trim().isEmpty()) continue;
                    if (!ageWithin(entry.queuedAt, now, PENDING_TTL_MS)) continue;
                    restored.pending.add(AutoTrackConfirmQueue.Entry.of(
                            entry.key, entry.item.toItem(), entry.queuedAt));
                    if (restored.pending.size() >= AutoTrackConfirmQueue.DEFAULT_MAX_ITEMS) break;
                }
            }
            if (restored.activeItem == null && restored.pending.isEmpty()) {
                // Remove expired/empty snapshots so repeated app resumes do not decrypt stale data.
                prefs.edit().remove(PREF_ENCRYPTED).commit();
            }
            return restored;
        } catch (Throwable error) {
            // Keystore reset / corrupted ciphertext: discard only the recovery snapshot.
            Log.w(TAG, "Unable to decrypt confirmation recovery snapshot; discarding it", error);
            prefs.edit().remove(PREF_ENCRYPTED).commit();
            return restored;
        }
    }

    public static synchronized void clear(Context context) {
        if (context == null) return;
        context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(PREF_ENCRYPTED).commit();
    }

    private static boolean ageWithin(long savedAt, long now, long ttl) {
        if (savedAt <= 0L || now <= 0L) return false;
        long age = now - savedAt;
        return age >= 0L && age <= ttl;
    }

    private static String encrypt(String plainText) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(iv, Base64.NO_WRAP) + "."
                + Base64.encodeToString(encrypted, Base64.NO_WRAP);
    }

    private static String decrypt(String encoded) throws Exception {
        int separator = encoded.indexOf('.');
        if (separator <= 0 || separator >= encoded.length() - 1) {
            throw new IllegalArgumentException("Invalid recovery ciphertext");
        }
        byte[] iv = Base64.decode(encoded.substring(0, separator), Base64.NO_WRAP);
        byte[] encrypted = Base64.decode(encoded.substring(separator + 1), Base64.NO_WRAP);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
        }
        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }

    private static String safe(String value) {
        if (value == null || value.isEmpty()) return "";
        return value.length() <= MAX_FIELD_CHARS
                ? value : value.substring(0, MAX_FIELD_CHARS);
    }

    private static String safeOr(String value, String fallback) {
        return value == null || value.isEmpty() ? safe(fallback) : safe(value);
    }
}
