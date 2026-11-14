package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.CookingSession;

@Dao
public interface CookingSessionDao {
    @Query("SELECT * FROM cooking_sessions WHERE status = 'active' LIMIT 1")
    CookingSession findActiveSession();

    @Query("SELECT EXISTS(SELECT 1 FROM cooking_sessions WHERE recipeId = :recipeId AND status = 'active')")
    boolean isRecipeInActiveSession(long recipeId);
}
