package com.zh.jianji.data.db

import com.zh.jianji.util.Ids

/** 首次建库时写入的默认分类与默认账户（ID 固定，便于以后多端同步保持一致）。 */
object DefaultData {
    fun categories(now: Long): List<CategoryEntity> = listOf(
        category("cat.expense.food", "餐饮", "🍜", "#E06C4F", 1, TxType.EXPENSE, now),
        category("cat.expense.transport", "交通", "🚌", "#4A90D9", 2, TxType.EXPENSE, now),
        category("cat.expense.shopping", "购物", "🛍️", "#D977B8", 3, TxType.EXPENSE, now),
        category("cat.expense.daily", "日用", "🧻", "#7A8B99", 4, TxType.EXPENSE, now),
        category("cat.expense.fun", "娱乐", "🎮", "#8B6FD9", 5, TxType.EXPENSE, now),
        category("cat.expense.medical", "医疗", "💊", "#E05D6F", 6, TxType.EXPENSE, now),
        category("cat.expense.study", "学习", "📚", "#4F8A8B", 7, TxType.EXPENSE, now),
        category("cat.expense.home", "住房", "🏠", "#B8860B", 8, TxType.EXPENSE, now),
        category("cat.expense.gift", "人情", "🎁", "#E09F4F", 9, TxType.EXPENSE, now),
        category("cat.expense.other", "其他", "📦", "#8D8D8D", 10, TxType.EXPENSE, now),
        category("cat.income.salary", "工资", "💰", "#2F8F6B", 1, TxType.INCOME, now),
        category("cat.income.parttime", "兼职", "🧑‍💻", "#4A90D9", 2, TxType.INCOME, now),
        category("cat.income.bonus", "奖金", "🎉", "#E09F4F", 3, TxType.INCOME, now),
        category("cat.income.invest", "理财", "📈", "#2F7D6D", 4, TxType.INCOME, now),
        category("cat.income.redpacket", "红包", "🧧", "#E06C4F", 5, TxType.INCOME, now),
        category("cat.income.other", "其他", "✨", "#8D8D8D", 6, TxType.INCOME, now)
    )

    fun accounts(now: Long): List<AccountEntity> = listOf(
        account("account.wechat", "微信", "💚", 1, now),
        account("account.alipay", "支付宝", "💙", 2, now),
        account("account.bank", "银行卡", "💳", 3, now),
        account("account.cash", "现金", "💵", 4, now)
    )

    private fun category(
        idKey: String,
        name: String,
        emoji: String,
        colorHex: String,
        sortOrder: Int,
        type: TxType,
        now: Long
    ) = CategoryEntity(
        id = Ids.stable(idKey),
        name = name,
        type = type,
        emoji = emoji,
        colorHex = colorHex,
        sortOrder = sortOrder,
        isBuiltIn = true,
        archived = false,
        createdAt = now,
        updatedAt = now,
        deleted = false
    )

    private fun account(idKey: String, name: String, emoji: String, sortOrder: Int, now: Long) =
        AccountEntity(
            id = Ids.stable(idKey),
            name = name,
            emoji = emoji,
            initialBalanceCents = 0,
            sortOrder = sortOrder,
            archived = false,
            createdAt = now,
            updatedAt = now,
            deleted = false
        )
}
