package com.example.ui.kasir

import androidx.compose.runtime.Immutable
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.VariantOptionEntity

@Immutable
data class DuplicateCartLine(
    val menuItem: MenuItemWithVariantGroups,
    val selectedOptionsByGroupId: Map<Long, List<VariantOptionEntity>>,
    val quantity: Int
)

@Immutable
data class DuplicateOrderResult(
    val orderNumber: Int,
    val itemsToAdd: List<DuplicateCartLine>,
    val skippedItemCount: Int,
    val skippedVariantCount: Int
)

/**
 * Pure mapper converting a past OrderWithLines into active cart additions.
 * Intentionally ignores raw discountAmount, freeUnits, and promoNameSnapshot so
 * PromoEngine re-evaluates current promotions freshly.
 */
object DuplicateOrderMapper {

    fun map(
        orderWithLines: OrderWithLines,
        activeMenuItems: List<MenuItemWithVariantGroups>
    ): DuplicateOrderResult {
        val menuById = activeMenuItems
            .filter { !it.item.isHidden }
            .associateBy { it.item.id }

        val itemsToAdd = mutableListOf<DuplicateCartLine>()
        var skippedItems = 0
        var skippedVariants = 0

        for (orderLine in orderWithLines.lines) {
            val menuId = orderLine.line.menuItemId
            val qty = orderLine.line.quantity
            if (qty <= 0) continue

            val activeMenu = menuById[menuId]
            if (activeMenu == null) {
                skippedItems++
                continue
            }

            val optionsByGroup = activeMenu.variantGroups.associate { groupWithOptions ->
                groupWithOptions.group.id to groupWithOptions.options.associateBy { it.id }
            }

            val selectedByGroup = linkedMapOf<Long, MutableList<VariantOptionEntity>>()
            for (savedVar in orderLine.variants) {
                val activeOption = optionsByGroup[savedVar.variantGroupId]?.get(savedVar.variantOptionId)
                if (activeOption == null) {
                    skippedVariants++
                } else {
                    val list = selectedByGroup.getOrPut(savedVar.variantGroupId) { mutableListOf() }
                    if (list.none { it.id == activeOption.id }) {
                        list.add(activeOption)
                    }
                }
            }

            itemsToAdd.add(
                DuplicateCartLine(
                    menuItem = activeMenu,
                    selectedOptionsByGroupId = selectedByGroup.mapValues { it.value.toList() },
                    quantity = qty
                )
            )
        }

        return DuplicateOrderResult(
            orderNumber = orderWithLines.order.orderNumber,
            itemsToAdd = itemsToAdd,
            skippedItemCount = skippedItems,
            skippedVariantCount = skippedVariants
        )
    }
}
