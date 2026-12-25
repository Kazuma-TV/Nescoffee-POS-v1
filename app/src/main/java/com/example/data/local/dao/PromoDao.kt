package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.local.entity.OrderPromoEntity
import com.example.data.local.entity.PromoEntity
import com.example.data.local.entity.PromoGroupEntity
import com.example.data.local.entity.PromoGroupItemEntity
import com.example.data.local.entity.PromoGroupWithItems
import kotlinx.coroutines.flow.Flow

@Dao
interface PromoDao {

    @Transaction
    @Query("SELECT * FROM promo_groups ORDER BY name ASC, id ASC")
    fun observePromoGroupsWithItems(): Flow<List<PromoGroupWithItems>>

    @Transaction
    @Query("SELECT * FROM promo_groups ORDER BY name ASC, id ASC")
    suspend fun getPromoGroupsWithItemsOnce(): List<PromoGroupWithItems>

    @Query("SELECT * FROM promo_groups ORDER BY name ASC, id ASC")
    suspend fun getAllPromoGroupsOnce(): List<PromoGroupEntity>

    @Query("SELECT * FROM promo_group_items ORDER BY promoGroupId ASC, menuItemId ASC")
    suspend fun getAllPromoGroupItemsOnce(): List<PromoGroupItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPromoGroup(group: PromoGroupEntity): Long

    @Update
    suspend fun updatePromoGroup(group: PromoGroupEntity)

    @Query("DELETE FROM promo_groups WHERE id = :groupId")
    suspend fun deletePromoGroupById(groupId: Long)

    @Query("DELETE FROM promo_group_items WHERE promoGroupId = :groupId")
    suspend fun clearItemsForGroup(groupId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPromoGroupItems(items: List<PromoGroupItemEntity>)

    @Transaction
    suspend fun savePromoGroupWithItems(group: PromoGroupEntity, menuItemIds: Set<Long>): Long {
        val groupId = if (group.id == 0L) {
            insertPromoGroup(group)
        } else {
            updatePromoGroup(group)
            group.id
        }
        clearItemsForGroup(groupId)
        if (menuItemIds.isNotEmpty()) {
            insertPromoGroupItems(menuItemIds.map { PromoGroupItemEntity(groupId, it) })
        }
        return groupId
    }

    @Query("SELECT COUNT(*) FROM promos WHERE buyGroupId = :groupId OR freeGroupId = :groupId")
    suspend fun countPromosUsingGroup(groupId: Long): Int

    @Query("SELECT * FROM promos ORDER BY priority DESC, id ASC")
    fun observeAllPromos(): Flow<List<PromoEntity>>

    @Query("SELECT * FROM promos ORDER BY priority DESC, id ASC")
    suspend fun getAllPromosOnce(): List<PromoEntity>

    @Query("SELECT * FROM promos WHERE active = 1 ORDER BY priority DESC, id ASC")
    fun observeActivePromos(): Flow<List<PromoEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPromo(promo: PromoEntity): Long

    @Update
    suspend fun updatePromo(promo: PromoEntity)

    @Query("DELETE FROM promos WHERE id = :promoId")
    suspend fun deletePromoById(promoId: Long)

    @Query("UPDATE promos SET active = :active WHERE id = :promoId")
    suspend fun setPromoActive(promoId: Long, active: Boolean)

    @Query("SELECT * FROM order_promos WHERE orderId = :orderId ORDER BY id ASC")
    suspend fun getOrderPromosForOrderOnce(orderId: Long): List<OrderPromoEntity>

    @Query("SELECT * FROM order_promos ORDER BY id ASC")
    suspend fun getAllOrderPromosOnce(): List<OrderPromoEntity>

    @Query("SELECT * FROM order_promos WHERE orderId IN (SELECT id FROM orders WHERE businessDayKey = :businessDayKey) ORDER BY id ASC")
    suspend fun getOrderPromosForDayOnce(businessDayKey: String): List<OrderPromoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrderPromos(promos: List<OrderPromoEntity>)

    @Query("DELETE FROM order_promos WHERE orderId = :orderId")
    suspend fun deleteOrderPromosForOrder(orderId: Long)
}
