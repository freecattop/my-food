package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import com.freecat.myrecipe.db.entity.Ingredient;

import java.util.List;

@Dao
public interface IngredientDao {
    @Insert
    void insertAll(List<Ingredient> ingredients);

    @Query("SELECT * FROM ingredients WHERE recipeId = :recipeId ORDER BY sortOrder ASC, id ASC")
    List<Ingredient> listByRecipe(long recipeId);

    @Query("DELETE FROM ingredients WHERE recipeId = :recipeId")
    void deleteByRecipe(long recipeId);
}
