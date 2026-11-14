package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "ingredients",
        foreignKeys = @ForeignKey(entity = Recipe.class, parentColumns = "id", childColumns = "recipeId", onDelete = ForeignKey.CASCADE),
        indices = {@Index("recipeId")})
public class Ingredient {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long recipeId;
    public String name;
    public String amount;
    public int sortOrder;
}