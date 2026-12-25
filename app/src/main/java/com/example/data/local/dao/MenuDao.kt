package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemVariantGroupCrossRef
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MenuDao {
    @Query("SELECT * FROM categories WHERE isVisible = 1 ORDER BY sortOrder ASC, id ASC")
    fun observeVisibleCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    fun observeAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllCategoriesOnce(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Update
    suspend fun updateCategories(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategoryById(id: Long)

    @Query("SELECT COUNT(*) FROM menu_items WHERE categoryId = :categoryId")
    suspend fun countItemsInCategory(categoryId: Long): Int

    @Transaction
    @Query("SELECT * FROM menu_items WHERE isHidden = 0 ORDER BY sortOrder ASC, id ASC")
    fun observeVisibleMenuItemsWithVariants(): Flow<List<MenuItemWithVariantGroups>>

    @Transaction
    @Query("SELECT * FROM menu_items ORDER BY sortOrder ASC, id ASC")
    fun observeAllMenuItemsWithVariants(): Flow<List<MenuItemWithVariantGroups>>

    @Transaction
    @Query("SELECT * FROM menu_items ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllMenuItemsWithVariantsOnce(): List<MenuItemWithVariantGroups>

    @Transaction
    @Query("SELECT * FROM menu_items WHERE id = :id")
    suspend fun getMenuItemWithVariants(id: Long): MenuItemWithVariantGroups?

    @Query("SELECT * FROM menu_items ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllMenuItemsOnce(): List<MenuItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMenuItem(item: MenuItemEntity): Long

    @Update
    suspend fun updateMenuItem(item: MenuItemEntity)

    @Update
    suspend fun updateMenuItems(items: List<MenuItemEntity>)

    @Query("DELETE FROM menu_items WHERE id = :id")
    suspend fun deleteMenuItemById(id: Long)

    @Transaction
    @Query("SELECT * FROM variant_groups ORDER BY sortOrder ASC, id ASC")
    fun observeVariantGroupsWithOptions(): Flow<List<VariantGroupWithOptions>>

    @Transaction
    @Query("SELECT * FROM variant_groups ORDER BY sortOrder ASC, id ASC")
    suspend fun getVariantGroupsWithOptionsOnce(): List<VariantGroupWithOptions>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVariantGroup(group: VariantGroupEntity): Long

    @Update
    suspend fun updateVariantGroup(group: VariantGroupEntity)

    @Query("DELETE FROM variant_groups WHERE id = :id")
    suspend fun deleteVariantGroupById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVariantOption(option: VariantOptionEntity): Long

    @Update
    suspend fun updateVariantOption(option: VariantOptionEntity)

    @Query("DELETE FROM variant_options WHERE id = :id")
    suspend fun deleteVariantOptionById(id: Long)

    @Query("UPDATE variant_options SET isDefault = (id = :defaultOptionId) WHERE groupId = :groupId")
    suspend fun setSingleDefaultOption(groupId: Long, defaultOptionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCrossRef(ref: MenuItemVariantGroupCrossRef)

    @Query("DELETE FROM menu_item_variant_groups WHERE menuItemId = :menuItemId")
    suspend fun clearCrossRefsForItem(menuItemId: Long)

    @Query("SELECT * FROM menu_item_variant_groups ORDER BY menuItemId ASC, sortOrder ASC")
    fun observeAllCrossRefs(): Flow<List<MenuItemVariantGroupCrossRef>>

    @Transaction
    suspend fun replaceMenuItemVariantGroups(menuItemId: Long, groupIds: List<Long>) {
        clearCrossRefsForItem(menuItemId)
        groupIds.forEachIndexed { index, groupId ->
            insertCrossRef(
                MenuItemVariantGroupCrossRef(
                    menuItemId = menuItemId,
                    variantGroupId = groupId,
                    sortOrder = index
                )
            )
        }
    }
}
