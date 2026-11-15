package com.freecat.myrecipe.db.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "fridge_items",
        foreignKeys = @ForeignKey(
                entity = Plan.class,
                parentColumns = "id",
                childColumns = "planId",
                onDelete = ForeignKey.CASCADE),
        indices = {@Index(value = {"planId", "name"}, unique = true), @Index("planId")})
public class FridgeItem {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long planId;
    public String name;
    public String amount;
    public String storageType;
    public long updatedAt;
}
