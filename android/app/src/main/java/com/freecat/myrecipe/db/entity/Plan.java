package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "plans", indices = {@Index(value = {"name"}, unique = true)})
public class Plan {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String name;
    public long lastOpenedAt;
    public long createdAt;
    public long updatedAt;
}