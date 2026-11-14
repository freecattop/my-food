package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "categories",
        foreignKeys = @ForeignKey(
                entity = Plan.class,
                parentColumns = "id",
                childColumns = "planId",
                onDelete = ForeignKey.CASCADE),
        indices = {@Index(value = {"planId", "name"}, unique = true)})
public class Category {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long planId;
    public String name;
    public boolean system;
    public int sortOrder;
}