package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "recipes",
        foreignKeys = {
                @ForeignKey(entity = Plan.class, parentColumns = "id", childColumns = "planId", onDelete = ForeignKey.CASCADE),
                @ForeignKey(entity = Category.class, parentColumns = "id", childColumns = "categoryId", onDelete = ForeignKey.RESTRICT)
        },
        indices = {@Index("planId"), @Index("categoryId"), @Index("updatedAt")})
public class Recipe {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long planId;
    public long categoryId;
    public String title;
    public String coverImage;
    public Integer cookTime;
    public int difficulty;
    public String notes;
    public long updatedAt;
    public int cookCount;
    public Long lastCookedAt;
}
