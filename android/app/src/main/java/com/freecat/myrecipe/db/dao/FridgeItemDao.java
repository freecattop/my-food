package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.freecat.myrecipe.db.entity.FridgeItem;

import java.util.List;

@Dao
public interface FridgeItemDao {
    @Insert
    long insert(FridgeItem item);

    @Update
    void update(FridgeItem item);

    @Query("DELETE FROM fridge_items WHERE id = :id")
    void deleteById(long id);

    @Query("DELETE FROM fridge_items WHERE id IN (:ids)")
    void deleteByIds(List<Long> ids);

    @Query("SELECT * FROM fridge_items WHERE planId = :planId ORDER BY storageType ASC, updatedAt DESC, id DESC")
    List<FridgeItem> listByPlan(long planId);

    @Query("SELECT * FROM fridge_items WHERE planId = :planId AND name = :name LIMIT 1")
    FridgeItem findByPlanAndName(long planId, String name);

    @Query("SELECT * FROM fridge_items WHERE id = :id LIMIT 1")
    FridgeItem findById(long id);
}
