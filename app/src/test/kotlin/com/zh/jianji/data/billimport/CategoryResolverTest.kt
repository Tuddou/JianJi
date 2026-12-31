package com.zh.jianji.data.billimport

import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.DefaultData
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.Ids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分类槽位解析回退链测试（spec 第 7.3 节）。 */
class CategoryResolverTest {
    private val now = 1_000L

    @Test
    fun resolve_usesBuiltInCategoryWhenAvailable() {
        val resolved = CategoryResolver.resolve(DefaultData.categories(now))
        val food = resolved.getValue(CategorySlot.FOOD)
        assertEquals(Ids.stable(DefaultData.Keys.EXPENSE_FOOD), food.id)
        assertEquals("餐饮", food.name)
        assertFalse(food.needCreate)
        assertTrue(resolved.keys.containsAll(CategorySlot.entries))
        val redpacket = resolved.getValue(CategorySlot.REDPACKET)
        assertEquals(Ids.stable(DefaultData.Keys.INCOME_REDPACKET), redpacket.id)
    }

    @Test
    fun resolve_fallsBackToOtherThenMinSortOrder() {
        // 餐饮、医疗被归档：回退到同类型「其他」
        val archived = DefaultData.categories(now).map { category ->
            if (category.id == CategorySlot.FOOD.builtInId || category.id == CategorySlot.MEDICAL.builtInId) {
                category.copy(archived = true)
            } else category
        }
        val resolved = CategoryResolver.resolve(archived)
        val otherId = CategorySlot.OTHER_EXPENSE.builtInId
        assertEquals(otherId, resolved.getValue(CategorySlot.FOOD).id)
        assertEquals("其他", resolved.getValue(CategorySlot.MEDICAL).name)

        // 连「其他」也归档：回退到该类型 sortOrder 最小的可用分类（交通，sortOrder=2）
        val withoutOther = archived.map { category ->
            if (category.id == otherId) category.copy(archived = true) else category
        }
        val resolved2 = CategoryResolver.resolve(withoutOther)
        assertEquals(CategorySlot.TRANSPORT.builtInId, resolved2.getValue(CategorySlot.FOOD).id)
    }

    @Test
    fun resolve_rebuildsOtherWhenNoUsableCategoryOfType() {
        // 只剩收入分类：支出槽位全部标记为需要重建内置「其他」
        val incomeOnly = DefaultData.categories(now).filter { it.type == TxType.INCOME }
        val resolved = CategoryResolver.resolve(incomeOnly)
        val food = resolved.getValue(CategorySlot.FOOD)
        assertEquals(CategorySlot.OTHER_EXPENSE.builtInId, food.id)
        assertTrue(food.needCreate)
        assertEquals("其他", food.name)
        assertEquals("📦", food.emoji)
        assertEquals("#8D8D8D", food.colorHex)
        // 收入槽位仍正常命中
        val redpacket = resolved.getValue(CategorySlot.REDPACKET)
        assertFalse(redpacket.needCreate)
        assertEquals("红包", redpacket.name)
    }

    @Test
    fun resolve_ignoresDeletedCategoryInSnapshot() {
        // 即使快照里混入已删除分类（getActiveForBackup 本应过滤），也不应命中
        val withDeleted = DefaultData.categories(now).map { category ->
            if (category.id == CategorySlot.FOOD.builtInId) category.copy(deleted = true) else category
        }
        val resolved = CategoryResolver.resolve(withDeleted)
        assertEquals(CategorySlot.OTHER_EXPENSE.builtInId, resolved.getValue(CategorySlot.FOOD).id)
    }
}
