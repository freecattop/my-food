package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.freecat.myrecipe.db.entity.Plan;

import java.util.List;

@Dao
public interface PlanDao {
    @Insert
    long insert(Plan plan);

    @Update
    void update(Plan plan);

    @Delete
    void delete(Plan plan);

    @Query("SELECT * FROM plans ORDER BY lastOpenedAt DESC, createdAt DESC")
    List<Plan> list();

    @Query("SELECT * FROM plans WHERE id = :id LIMIT 1")
    Plan findById(long id);

    @Query("SELECT * FROM plans WHERE name = :name LIMIT 1")
    Plan findByName(String name);

    @Query("SELECT COUNT(*) FROM plans")
    int count();

    @Query("UPDATE plans SET lastOpenedAt = :openedAt, updatedAt = :openedAt WHERE id = :id")
    void markOpened(long id, long openedAt);
}