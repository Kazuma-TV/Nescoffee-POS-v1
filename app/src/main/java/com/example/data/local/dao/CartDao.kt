package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.entity.CartLineEntity
import com.example.data.local.entity.CartLineVariantEntity
import com.example.data.local.entity.CartLineWithVariants
import kotlinx.coroutines.flow.Flow

@Dao
interface CartDao {

    @Transaction
    @Query("SELECT * FROM cart_lines ORDER BY createdAtMillis ASC, id ASC")
    fun observeCartLines(): Flow<List<CartLineWithVariants>>

    @Transaction
    @Query("SELECT * FROM cart_lines ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getCartLinesOnce(): List<CartLineWithVariants>

    @Query("SELECT * FROM cart_lines WHERE menuItemId = :menuItemId AND variantSignature = :signature LIMIT 1")
    suspend fun findBySignature(menuItemId: Long, signature: String): CartLineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCartLine(line: CartLineEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCartLineVariants(variants: List<CartLineVariantEntity>)

    @Query("UPDATE cart_lines SET quantity = :quantity WHERE id = :cartLineId")
    suspend fun updateQuantity(cartLineId: Long, quantity: Int)

    @Query("UPDATE cart_lines SET variantSignature = :signature WHERE id = :cartLineId")
    suspend fun updateVariantSignature(cartLineId: Long, signature: String)

    @Query("DELETE FROM cart_line_variants WHERE cartLineId = :cartLineId")
    suspend fun clearVariantsForLine(cartLineId: Long)

    @Query("DELETE FROM cart_lines WHERE id = :cartLineId")
    suspend fun deleteCartLine(cartLineId: Long)

    @Query("DELETE FROM cart_lines")
    suspend fun clearCart()

    @Transaction
    suspend fun addOrIncrementLine(
        menuItemId: Long,
        itemName: String,
        basePrice: Long,
        quantity: Int,
        variantSignature: String,
        variants: List<CartLineVariantEntity>
    ) {
        val existing = findBySignature(menuItemId, variantSignature)
        if (existing != null) {
            updateQuantity(existing.id, existing.quantity + quantity)
        } else {
            val newId = insertCartLine(
                CartLineEntity(
                    menuItemId = menuItemId,
                    itemName = itemName,
                    basePrice = basePrice,
                    quantity = quantity,
                    variantSignature = variantSignature
                )
            )
            if (variants.isNotEmpty()) {
                insertCartLineVariants(variants.map { it.copy(id = 0, cartLineId = newId) })
            }
        }
    }

    @Transaction
    suspend fun replaceVariantsOrMerge(
        cartLineId: Long,
        menuItemId: Long,
        newSignature: String,
        newVariants: List<CartLineVariantEntity>
    ) {
        val currentLines = getCartLinesOnce()
        val current = currentLines.find { it.line.id == cartLineId } ?: return
        val duplicate = currentLines.find {
            it.line.id != cartLineId &&
                it.line.menuItemId == menuItemId &&
                it.line.variantSignature == newSignature
        }
        if (duplicate != null) {
            updateQuantity(duplicate.line.id, duplicate.line.quantity + current.line.quantity)
            deleteCartLine(cartLineId)
        } else {
            updateVariantSignature(cartLineId, newSignature)
            clearVariantsForLine(cartLineId)
            if (newVariants.isNotEmpty()) {
                insertCartLineVariants(newVariants.map { it.copy(id = 0, cartLineId = cartLineId) })
            }
        }
    }

    @Transaction
    suspend fun restoreCartLine(line: CartLineEntity, variants: List<CartLineVariantEntity>) {
        addOrIncrementLine(
            menuItemId = line.menuItemId,
            itemName = line.itemName,
            basePrice = line.basePrice,
            quantity = line.quantity,
            variantSignature = line.variantSignature,
            variants = variants
        )
    }
}
