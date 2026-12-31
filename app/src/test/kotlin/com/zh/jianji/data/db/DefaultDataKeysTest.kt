package com.zh.jianji.data.db

import com.zh.jianji.util.Ids
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置稳定键与「其他」分类重建逻辑的单元测试。 */
class DefaultDataKeysTest {
    @Test
    fun categoriesAndAccounts_useStableKeys() {
        val categories = DefaultData.categories(1L)
        val food = categories.first { it.id == Ids.stable(DefaultData.Keys.EXPENSE_FOOD) }
        assertEquals("餐饮", food.name)
        assertEquals(TxType.EXPENSE, food.type)
        val incomeOther = categories.first { it.id == Ids.stable(DefaultData.Keys.INCOME_OTHER) }
        assertEquals("其他", incomeOther.name)
        assertEquals(TxType.INCOME, incomeOther.type)

        val accounts = DefaultData.accounts(1L)
        assertEquals("微信", accounts.first { it.id == Ids.stable(DefaultData.Keys.ACCOUNT_WECHAT) }.name)
        assertEquals("支付宝", accounts.first { it.id == Ids.stable(DefaultData.Keys.ACCOUNT_ALIPAY) }.name)
    }

    @Test
    fun contactAccountKey_isNotSeededAndUsesDefaultNameAndEmoji() {
        // 「往来」账户不预置在默认账户里，仅提供稳定键与默认名称/图标（首次导入转账时自动创建）
        assertEquals("account.contact", DefaultData.Keys.ACCOUNT_CONTACT)
        assertEquals("往来", DefaultData.CONTACT_ACCOUNT_NAME)
        assertEquals("🤝", DefaultData.CONTACT_ACCOUNT_EMOJI)
        assertTrue(DefaultData.accounts(1L).none { it.id == Ids.stable(DefaultData.Keys.ACCOUNT_CONTACT) })
    }

    @Test
    fun otherCategory_rebuildsBuiltInOther() {
        val expense = DefaultData.otherCategory(TxType.EXPENSE, 99, 5L)
        assertEquals(Ids.stable(DefaultData.Keys.EXPENSE_OTHER), expense.id)
        assertEquals("其他", expense.name)
        assertEquals("📦", expense.emoji)
        assertEquals("#8D8D8D", expense.colorHex)
        assertEquals(99, expense.sortOrder)
        assertTrue(expense.isBuiltIn)
        assertEquals(TxType.EXPENSE, expense.type)

        val income = DefaultData.otherCategory(TxType.INCOME, 7, 5L)
        assertEquals(Ids.stable(DefaultData.Keys.INCOME_OTHER), income.id)
        assertEquals("✨", income.emoji)
        assertEquals(TxType.INCOME, income.type)
    }
}
