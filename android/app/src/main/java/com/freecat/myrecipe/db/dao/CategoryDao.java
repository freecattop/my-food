package com.freecat.myrecipe.db.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.freecat.myrecipe.db.entity.Category;

import java.util.List;

@Dao
public interface CategoryDao {
    @Insert
    long insert(Category category);

    @Update
    void update(Category category);

    @Delete
    void delete(Category category);

    @Query("SELECT * FROM categories WHERE planId = :planId ORDER BY system DESC, sortOrder ASC, id ASC")
    List<Category> listByPlan(long planId);

    @Query("SELECT * FROM categories WHERE planId = :planId AND name = :name LIMIT 1")
    Category findByName(long planId, String name);

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    Category findById(long id);

    @Query("SELECT * FROM categories WHERE planId = :planId AND system = 1 LIMIT 1")
    Category findSystemCategory(long planId);

    @Query("SELECT COUNT(*) FROM categories WHERE planId = :planId")
    int countByPlan(long planId);
}