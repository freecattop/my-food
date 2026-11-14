package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.RecipeStep;

import java.util.List;

@Dao
public interface RecipeStepDao {
    @Insert
    void insertAll(List<RecipeStep> steps);

    @Query("SELECT * FROM recipe_steps WHERE recipeId = :recipeId ORDER BY stepNumber ASC, id ASC")
    List<RecipeStep> listByRecipe(long recipeId);

    @Query("DELETE FROM recipe_steps WHERE recipeId = :recipeId")
    void deleteByRecipe(long recipeId);

    @Query("SELECT stepImage FROM recipe_steps WHERE recipeId IN (SELECT id FROM recipes WHERE planId = :planId) AND stepImage IS NOT NULL AND stepImage != ''")
    List<String> listStepImageNamesByPlan(long planId);

    @Query("SELECT stepImage FROM recipe_steps WHERE recipeId = :recipeId AND stepImage IS NOT NULL AND stepImage != ''")
    List<String> listStepImageNamesByRecipe(long recipeId);

    @Query("SELECT stepImage FROM recipe_steps WHERE stepImage IS NOT NULL AND stepImage != ''")
    List<String> listAllStepImageNames();

    @Query("SELECT COUNT(*) FROM recipe_steps WHERE stepImage = :imageFileName")
    int countByStepImage(String imageFileName);
}
