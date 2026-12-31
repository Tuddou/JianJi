package com.zh.jianji.data.db

import com.zh.jianji.util.Ids

/** 首次建库时写入的默认分类与默认账户（ID 固定，便于以后多端同步保持一致）。 */
object DefaultData {
    /** 内置分类与账户的稳定键，ID 统一由 Ids.stable(key) 生成。 */
    object Keys {
        const val EXPENSE_FOOD = "cat.expense.food"
        const val EXPENSE_TRANSPORT = "cat.expense.transport"
        const val EXPENSE_SHOPPING = "cat.expense.shopping"
        const val EXPENSE_DAILY = "cat.expense.daily"
        const val EXPENSE_FUN = "cat.expense.fun"
        const val EXPENSE_MEDICAL = "cat.expense.medical"
        const val EXPENSE_STUDY = "cat.expense.study"
        const val EXPENSE_HOME = "cat.expense.home"
        const val EXPENSE_GIFT = "cat.expense.gift"
        const val EXPENSE_OTHER = "cat.expense.other"
        const val INCOME_SALARY = "cat.income.salary"
        const val INCOME_PARTTIME = "cat.income.parttime"
        const val INCOME_BONUS = "cat.income.bonus"
        const val INCOME_INVEST = "cat.income.invest"
        const val INCOME_REDPACKET = "cat.income.redpacket"
        const val INCOME_OTHER = "cat.income.other"
        const val ACCOUNT_WECHAT = "account.wechat"
        const val ACCOUNT_ALIPAY = "account.alipay"
        const val ACCOUNT_BANK = "account.bank"
        const val ACCOUNT_CASH = "account.cash"

        /** 账单导入转账对端账户「往来」的稳定键（不预置，首次导入转账时自动创建）。 */
        const val ACCOUNT_CONTACT = "account.contact"
    }

    /** 转账对端账户「往来」的默认名称。 */
    const val CONTACT_ACCOUNT_NAME = "往来"

    /** 转账对端账户「往来」的默认图标。 */
    const val CONTACT_ACCOUNT_EMOJI = "🤝"

    fun categories(now: Long): List<CategoryEntity> = listOf(
        category(Keys.EXPENSE_FOOD, "餐饮", "🍜", "#E06C4F", 1, TxType.EXPENSE, now),
        category(Keys.EXPENSE_TRANSPORT, "交通", "🚌", "#4A90D9", 2, TxType.EXPENSE, now),
        category(Keys.EXPENSE_SHOPPING, "购物", "🛍️", "#D977B8", 3, TxType.EXPENSE, now),
        category(Keys.EXPENSE_DAILY, "日用", "🧻", "#7A8B99", 4, TxType.EXPENSE, now),
        category(Keys.EXPENSE_FUN, "娱乐", "🎮", "#8B6FD9", 5, TxType.EXPENSE, now),
        category(Keys.EXPENSE_MEDICAL, "医疗", "💊", "#E05D6F", 6, TxType.EXPENSE, now),
        category(Keys.EXPENSE_STUDY, "学习", "📚", "#4F8A8B", 7, TxType.EXPENSE, now),
        category(Keys.EXPENSE_HOME, "住房", "🏠", "#B8860B", 8, TxType.EXPENSE, now),
        category(Keys.EXPENSE_GIFT, "人情", "🎁", "#E09F4F", 9, TxType.EXPENSE, now),
        category(Keys.EXPENSE_OTHER, "其他", "📦", "#8D8D8D", 10, TxType.EXPENSE, now),
        category(Keys.INCOME_SALARY, "工资", "💰", "#2F8F6B", 1, TxType.INCOME, now),
        category(Keys.INCOME_PARTTIME, "兼职", "🧑‍💻", "#4A90D9", 2, TxType.INCOME, now),
        category(Keys.INCOME_BONUS, "奖金", "🎉", "#E09F4F", 3, TxType.INCOME, now),
        category(Keys.INCOME_INVEST, "理财", "📈", "#2F7D6D", 4, TxType.INCOME, now),
        category(Keys.INCOME_REDPACKET, "红包", "🧧", "#E06C4F", 5, TxType.INCOME, now),
        category(Keys.INCOME_OTHER, "其他", "✨", "#8D8D8D", 6, TxType.INCOME, now)
    )

    fun accounts(now: Long): List<AccountEntity> = listOf(
        account(Keys.ACCOUNT_WECHAT, "微信", "💚", 1, now),
        account(Keys.ACCOUNT_ALIPAY, "支付宝", "💙", 2, now),
        account(Keys.ACCOUNT_BANK, "银行卡", "💳", 3, now),
        account(Keys.ACCOUNT_CASH, "现金", "💵", 4, now)
    )

    /** 重建某个收支类型的内置「其他」分类（该类型分类全部被删时的写入兜底）。 */
    fun otherCategory(type: TxType, sortOrder: Int, now: Long): CategoryEntity =
        if (type == TxType.EXPENSE) {
            category(Keys.EXPENSE_OTHER, "其他", "📦", "#8D8D8D", sortOrder, TxType.EXPENSE, now)
        } else {
            category(Keys.INCOME_OTHER, "其他", "✨", "#8D8D8D", sortOrder, TxType.INCOME, now)
        }

    /** 构造内置分类实体（固定 ID + 内置标记）。 */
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

    /** 构造内置账户实体（固定 ID，初始余额为 0）。 */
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
