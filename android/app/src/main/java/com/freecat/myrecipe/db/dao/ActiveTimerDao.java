package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.ActiveTimer;

@Dao
public interface ActiveTimerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(ActiveTimer timer);

    @Query("SELECT * FROM active_timers WHERE id = 1 LIMIT 1")
    ActiveTimer findTimer();

    @Query("DELETE FROM active_timers WHERE id = 1")
    void clearTimer();
}
