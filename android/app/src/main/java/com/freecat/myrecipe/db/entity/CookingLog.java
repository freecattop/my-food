package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "cooking_logs",
        foreignKeys = @ForeignKey(
                entity = Recipe.class,
                parentColumns = "id",
                childColumns = "recipeId",
                onDelete = ForeignKey.CASCADE),
        indices = {@Index("recipeId"), @Index("cookedAt")})
public class CookingLog {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long recipeId;
    public long cookedAt;
    public String reviewNote;
}
