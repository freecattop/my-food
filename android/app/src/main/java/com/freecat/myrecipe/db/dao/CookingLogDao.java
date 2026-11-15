package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.CookingLog;

import java.util.List;

@Dao
public interface CookingLogDao {
    @Insert
    long insert(CookingLog log);

    @Query("SELECT * FROM cooking_logs WHERE recipeId = :recipeId ORDER BY cookedAt DESC, id DESC")
    List<CookingLog> listByRecipe(long recipeId);

    @Query("SELECT cooking_logs.id, cooking_logs.recipeId, cooking_logs.cookedAt, cooking_logs.reviewNote, recipes.title AS recipeTitle "
            + "FROM cooking_logs INNER JOIN recipes ON recipes.id = cooking_logs.recipeId "
            + "WHERE recipes.planId = :planId ORDER BY cooking_logs.cookedAt DESC, cooking_logs.id DESC LIMIT :limit")
    List<RecentCookingLog> listRecentByPlan(long planId, int limit);

    class RecentCookingLog {
        public long id;
        public long recipeId;
        public long cookedAt;
        public String reviewNote;
        public String recipeTitle;
    }
}
