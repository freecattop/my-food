package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.Recipe;

import java.util.List;

@Dao
public interface RecipeDao {
    @Insert
    long insert(Recipe recipe);

    @Query("SELECT COUNT(*) FROM recipes WHERE planId = :planId")
    int countByPlan(long planId);

    @Query("SELECT COUNT(*) FROM recipes WHERE categoryId = :categoryId")
    int countByCategory(long categoryId);

    @Query("UPDATE recipes SET categoryId = :targetCategoryId, updatedAt = :updatedAt WHERE categoryId = :sourceCategoryId")
    void moveCategoryRecipes(long sourceCategoryId, long targetCategoryId, long updatedAt);

    @Query("SELECT * FROM recipes WHERE planId = :planId ORDER BY updatedAt DESC")
    List<Recipe> listByPlan(long planId);

    @Query("SELECT coverImage FROM recipes WHERE planId = :planId AND coverImage IS NOT NULL AND coverImage != ''")
    List<String> listCoverImageNamesByPlan(long planId);

    @Query("DELETE FROM recipes WHERE planId = :planId")
    void deleteByPlan(long planId);
}
