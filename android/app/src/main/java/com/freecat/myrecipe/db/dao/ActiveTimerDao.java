package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.ActiveTimer;

import java.util.List;

@Dao
public interface ActiveTimerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(ActiveTimer timer);

    @Query("SELECT * FROM active_timers ORDER BY id ASC")
    List<ActiveTimer> listTimers();

    @Query("SELECT * FROM active_timers WHERE id = :id LIMIT 1")
    ActiveTimer findById(int id);

    @Query("SELECT * FROM active_timers ORDER BY id ASC LIMIT 1")
    ActiveTimer findTimer();

    @Query("DELETE FROM active_timers WHERE id = :id")
    void deleteById(int id);

    @Query("DELETE FROM active_timers WHERE recipeId > 0")
    void clearRecipeTimers();

    @Query("DELETE FROM active_timers")
    void clearAll();

    @Query("DELETE FROM active_timers")
    void clearTimer();
}
