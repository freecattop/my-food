package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "recipe_steps",
        foreignKeys = @ForeignKey(entity = Recipe.class, parentColumns = "id", childColumns = "recipeId", onDelete = ForeignKey.CASCADE),
        indices = {@Index("recipeId")})
public class RecipeStep {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long recipeId;
    public int stepNumber;
    public String description;
    public String stepImage;
    public int timerSeconds;
}