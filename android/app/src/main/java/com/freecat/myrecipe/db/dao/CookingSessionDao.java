package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.CookingSession;

@Dao
public interface CookingSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(CookingSession session);

    @Query("SELECT * FROM cooking_sessions WHERE id = 1 LIMIT 1")
    CookingSession findSession();

    @Query("SELECT * FROM cooking_sessions WHERE status = 'active' LIMIT 1")
    CookingSession findActiveSession();

    @Query("SELECT EXISTS(SELECT 1 FROM cooking_sessions WHERE recipeId = :recipeId AND status = 'active')")
    boolean isRecipeInActiveSession(long recipeId);

    @Query("SELECT EXISTS(SELECT 1 FROM cooking_sessions INNER JOIN recipes ON recipes.id = cooking_sessions.recipeId WHERE cooking_sessions.status = 'active' AND recipes.planId = :planId)")
    boolean hasActiveSessionInPlan(long planId);

    @Query("DELETE FROM cooking_sessions WHERE id = 1")
    void clearSession();
}
