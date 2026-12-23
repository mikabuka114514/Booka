package com.example.budgetapp.database;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface AutoTrackFingerprintDao {
    @Query("SELECT * FROM auto_track_fingerprints " +
            "WHERE fingerprintKey IN (:keys) OR fingerprintKey LIKE :shortPrefix")
    List<AutoTrackFingerprintEntity> findForDuplicateCheck(
            List<String> keys, String shortPrefix);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertAll(List<AutoTrackFingerprintEntity> entries);

    @Query("DELETE FROM auto_track_fingerprints WHERE recordedAtMillis < :cutoff")
    int deleteOlderThan(long cutoff);

    @Query("DELETE FROM auto_track_fingerprints")
    void deleteAll();
}
