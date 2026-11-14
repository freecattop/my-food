package com.freecat.myrecipe.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.freecat.myrecipe.db.dao.CategoryDao;
import com.freecat.myrecipe.db.dao.ActiveTimerDao;
import com.freecat.myrecipe.db.dao.CookingSessionDao;
import com.freecat.myrecipe.db.dao.IngredientDao;
import com.freecat.myrecipe.db.dao.PlanDao;
import com.freecat.myrecipe.db.dao.RecipeDao;
import com.freecat.myrecipe.db.dao.RecipeStepDao;
import com.freecat.myrecipe.db.entity.ActiveTimer;
import com.freecat.myrecipe.db.entity.Category;
import com.freecat.myrecipe.db.entity.CookingSession;
import com.freecat.myrecipe.db.entity.Ingredient;
import com.freecat.myrecipe.db.entity.Plan;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.db.entity.RecipeStep;

@Database(
        entities = {Plan.class, Category.class, Recipe.class, Ingredient.class, RecipeStep.class, CookingSession.class, ActiveTimer.class},
        version = 1,
        exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase instance;

    public abstract PlanDao planDao();

    public abstract CategoryDao categoryDao();

    public abstract RecipeDao recipeDao();

    public abstract RecipeStepDao recipeStepDao();

    public abstract IngredientDao ingredientDao();

    public abstract CookingSessionDao cookingSessionDao();

    public abstract ActiveTimerDao activeTimerDao();

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(), AppDatabase.class, "blue_flavor_recipe.db")
                            .build();
                }
            }
        }
        return instance;
    }
}
