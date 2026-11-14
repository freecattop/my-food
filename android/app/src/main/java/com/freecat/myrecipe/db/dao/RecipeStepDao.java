package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Query;

import java.util.List;

@Dao
public interface RecipeStepDao {
    @Query("SELECT stepImage FROM recipe_steps WHERE recipeId IN (SELECT id FROM recipes WHERE planId = :planId) AND stepImage IS NOT NULL AND stepImage != ''")
    List<String> listStepImageNamesByPlan(long planId);
}
