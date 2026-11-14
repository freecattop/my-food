package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "cooking_sessions")
public class CookingSession {
    @PrimaryKey
    public int id = 1;
    public long recipeId;
    public String checkedIngredientIdsJson;
    public String completedStepIdsJson;
    public long startedAt;
    public String status;
}