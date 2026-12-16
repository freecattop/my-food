package com.freecat.myrecipe.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.migration.Migration;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.freecat.myrecipe.db.dao.CategoryDao;
import com.freecat.myrecipe.db.dao.ActiveTimerDao;
import com.freecat.myrecipe.db.dao.CookingSessionDao;
import com.freecat.myrecipe.db.dao.CookingLogDao;
import com.freecat.myrecipe.db.dao.IngredientDao;
import com.freecat.myrecipe.db.dao.FridgeItemDao;
import com.freecat.myrecipe.db.dao.PlanDao;
import com.freecat.myrecipe.db.dao.RecipeDao;
import com.freecat.myrecipe.db.dao.RecipeStepDao;
import com.freecat.myrecipe.db.entity.ActiveTimer;
import com.freecat.myrecipe.db.entity.Category;
import com.freecat.myrecipe.db.entity.CookingSession;
import com.freecat.myrecipe.db.entity.CookingLog;
import com.freecat.myrecipe.db.entity.Ingredient;
import com.freecat.myrecipe.db.entity.FridgeItem;
import com.freecat.myrecipe.db.entity.Plan;
import com.freecat.myrecipe.db.entity.Recipe;
import com.freecat.myrecipe.db.entity.RecipeStep;

@Database(
        entities = {Plan.class, Category.class, Recipe.class, Ingredient.class, RecipeStep.class, CookingSession.class, ActiveTimer.class, FridgeItem.class, CookingLog.class},
        version = 4,
        exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {
    private static volatile AppDatabase instance;
    private static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `fridge_items` ("
                    + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, "
                    + "`planId` INTEGER NOT NULL, `name` TEXT, `amount` TEXT, "
                    + "`storageType` TEXT, `updatedAt` INTEGER NOT NULL, "
                    + "FOREIGN KEY(`planId`) REFERENCES `plans`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_fridge_items_planId_name` ON `fridge_items` (`planId`, `name`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_fridge_items_planId` ON `fridge_items` (`planId`)");
        }
    };
    private static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE recipes ADD COLUMN cookCount INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE recipes ADD COLUMN lastCookedAt INTEGER");
            database.execSQL("CREATE TABLE IF NOT EXISTS `cooking_logs` ("
                    + "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `recipeId` INTEGER NOT NULL, "
                    + "`cookedAt` INTEGER NOT NULL, `reviewNote` TEXT, "
                    + "FOREIGN KEY(`recipeId`) REFERENCES `recipes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_cooking_logs_recipeId` ON `cooking_logs` (`recipeId`)");
            database.execSQL("CREATE INDEX IF NOT EXISTS `index_cooking_logs_cookedAt` ON `cooking_logs` (`cookedAt`)");
        }
    };

    private static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE active_timers ADD COLUMN durationSeconds INTEGER NOT NULL DEFAULT 0");
        }
    };

    public abstract PlanDao planDao();

    public abstract CategoryDao categoryDao();

    public abstract RecipeDao recipeDao();

    public abstract RecipeStepDao recipeStepDao();

    public abstract IngredientDao ingredientDao();

    public abstract CookingSessionDao cookingSessionDao();

    public abstract CookingLogDao cookingLogDao();

    public abstract ActiveTimerDao activeTimerDao();

    public abstract FridgeItemDao fridgeItemDao();

    public static AppDatabase getInstance(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(), AppDatabase.class, "blue_flavor_recipe.db")
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                            .build();
                }
            }
        }
        return instance;
    }
}
