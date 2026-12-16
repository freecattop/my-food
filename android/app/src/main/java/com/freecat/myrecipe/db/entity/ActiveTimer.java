package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "active_timers")
public class ActiveTimer {
    @PrimaryKey
    public int id = 1;
    public long recipeId;
    public Long stepId;
    public String label;
    public long durationSeconds;
    public long endsAt;
    public long remainingWhenPaused;
    public String status;
}