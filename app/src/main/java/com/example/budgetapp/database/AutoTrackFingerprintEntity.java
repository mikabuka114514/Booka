package com.example.budgetapp.database;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Durable idempotency keys committed atomically with the corresponding transaction.
 * Keys are SHA-256 digests (or their kind-prefixed forms), never raw merchant/source text.
 */
@Entity(
        tableName = "auto_track_fingerprints",
        indices = {@Index(value = {"recordedAtMillis"})}
)
public class AutoTrackFingerprintEntity {
    public static final int KIND_EXACT = 1;
    public static final int KIND_SHORT = 2;

    @PrimaryKey
    @NonNull
    public String fingerprintKey = "";

    public int kind;
    public long recordedAtMillis;
    /** elapsedRealtime at commit; -1 means unavailable and falls back to wall clock. */
    public long recordedElapsedMillis = -1L;
    @NonNull
    public String orderId = "";
    @NonNull
    public String counterparty = "";
    /** Transaction row id, or 0 when this fingerprint belongs to a non-standard ledger flow. */
    public int transactionId;

    public AutoTrackFingerprintEntity() {
    }
}
