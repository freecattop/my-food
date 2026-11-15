package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.freecat.myrecipe.db.entity.Recipe;

import java.util.List;

@Dao
public interface RecipeDao {
    @Insert
    long insert(Recipe recipe);

    @Update
    void update(Recipe recipe);

    @Delete
    void delete(Recipe recipe);

    @Query("SELECT COUNT(*) FROM recipes WHERE planId = :planId")
    int countByPlan(long planId);

    @Query("SELECT COUNT(*) FROM recipes WHERE categoryId = :categoryId")
    int countByCategory(long categoryId);

    @Query("UPDATE recipes SET categoryId = :targetCategoryId, updatedAt = :updatedAt WHERE categoryId = :sourceCategoryId")
    void moveCategoryRecipes(long sourceCategoryId, long targetCategoryId, long updatedAt);

    @Query("SELECT * FROM recipes WHERE planId = :planId ORDER BY updatedAt DESC")
    List<Recipe> listByPlan(long planId);

    @Query("SELECT * FROM recipes WHERE id = :recipeId LIMIT 1")
    Recipe findById(long recipeId);

    @Query("UPDATE recipes SET cookCount = cookCount + 1, lastCookedAt = :cookedAt WHERE id = :recipeId")
    void incrementCookCount(long recipeId, long cookedAt);

    @Query("SELECT DISTINCT recipes.* FROM recipes LEFT JOIN ingredients ON ingredients.recipeId = recipes.id WHERE recipes.planId = :planId AND (:categoryId = 0 OR recipes.categoryId = :categoryId) AND (:keyword = '' OR recipes.title LIKE '%' || :keyword || '%' OR ingredients.name LIKE '%' || :keyword || '%') ORDER BY recipes.updatedAt DESC")
    List<Recipe> searchByPlan(long planId, long categoryId, String keyword);

    @Query("SELECT coverImage FROM recipes WHERE planId = :planId AND coverImage IS NOT NULL AND coverImage != ''")
    List<String> listCoverImageNamesByPlan(long planId);

    @Query("SELECT coverImage FROM recipes WHERE coverImage IS NOT NULL AND coverImage != ''")
    List<String> listAllCoverImageNames();

    @Query("SELECT COUNT(*) FROM recipes WHERE coverImage = :imageFileName")
    int countByCoverImage(String imageFileName);

    @Query("DELETE FROM recipes WHERE planId = :planId")
    void deleteByPlan(long planId);
}
