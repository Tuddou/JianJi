package com.zh.jianji.data.billimport

import androidx.room.withTransaction
import com.zh.jianji.data.db.AccountDao
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.AppDatabase
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.DefaultData
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.Ids

/** 分类槽位解析结果：预览与写入共用的分类快照项；needCreate 表示需重建内置「其他」。 */
internal data class ResolvedCategory(
    val id: String,
    val name: String,
    val emoji: String,
    val colorHex: String,
    val needCreate: Boolean = false
)

/** 分类槽位 → 可用分类解析（spec 第 7.3 节）：命中内置 → 同类型「其他」→ 最小 sortOrder → 重建内置「其他」。 */
internal object CategoryResolver {
    /** activeCategories 为未删除分类（可含归档），内部过滤归档、已删除与类型。 */
    fun resolve(activeCategories: List<CategoryEntity>): Map<CategorySlot, ResolvedCategory> {
        val usable = activeCategories.filter { !it.archived && !it.deleted }
        val byId = usable.associateBy { it.id }
        fun fallback(type: TxType): ResolvedCategory {
            val otherKey = if (type == TxType.EXPENSE) DefaultData.Keys.EXPENSE_OTHER else DefaultData.Keys.INCOME_OTHER
            val otherId = Ids.stable(otherKey)
            byId[otherId]?.takeIf { it.type == type }?.let { return it.toResolved() }
            usable.filter { it.type == type }.minByOrNull { it.sortOrder }?.let { return it.toResolved() }
            return if (type == TxType.EXPENSE) {
                ResolvedCategory(otherId, "其他", "📦", "#8D8D8D", needCreate = true)
            } else {
                ResolvedCategory(otherId, "其他", "✨", "#8D8D8D", needCreate = true)
            }
        }
        return CategorySlot.entries.associateWith { slot ->
            byId[slot.builtInId]?.takeIf { it.type == slot.type }?.toResolved() ?: fallback(slot.type)
        }
    }

    private fun CategoryEntity.toResolved() = ResolvedCategory(id, name, emoji, colorHex)
}

/** 预览中转账行的固定展示信息（不落库，仅用于界面展示）。 */
private const val TRANSFER_ROW_ID = "transfer"
private const val TRANSFER_ROW_NAME = "转账"
private const val TRANSFER_ROW_EMOJI = "🔁"
private const val TRANSFER_COLOR_HEX = "#4A90D9"

/** 转账对端账户「往来」的稳定 ID。 */
private val CONTACT_ACCOUNT_ID = Ids.stable(DefaultData.Keys.ACCOUNT_CONTACT)

/** 账单导入仓储：解析文件、生成预览、确认后单事务写入。 */
class BillImportRepository(
    private val database: AppDatabase,
    private val onDataChanged: () -> Unit = {}
) {

    /** 解析文件并组装导入会话（查重集合、分类、平台账户与「往来」账户快照），返回预览。 */
    suspend fun prepare(bytes: ByteArray): BillImportPrepareResult {
        val parsed = BillImportParser.parse(bytes)
        if (parsed is ParseResult.Failure) return BillImportPrepareResult.Failure(parsed.message)
        val bill = (parsed as ParseResult.Success).bill
        val existingRefs = database.transactionDao().getAllImportRefs().toSet()
        val activeCategories = database.categoryDao().getActiveForBackup()
        val account = database.accountDao().getAnyById(Ids.stable(bill.platform.accountKey))
        val willCreate = account == null || account.deleted
        val contact = database.accountDao().getAnyById(CONTACT_ACCOUNT_ID)
        val contactWillCreate = contact == null || contact.deleted
        val session = BillImportSession(
            bill = bill,
            existingRefs = existingRefs,
            activeCategories = activeCategories,
            accountName = if (willCreate) bill.platform.displayName else account.name,
            accountEmoji = if (willCreate) bill.platform.defaultEmoji else account.emoji,
            accountWillCreate = willCreate,
            contactAccountName = if (contactWillCreate) DefaultData.CONTACT_ACCOUNT_NAME else contact.name,
            contactAccountEmoji = if (contactWillCreate) DefaultData.CONTACT_ACCOUNT_EMOJI else contact.emoji,
            contactAccountWillCreate = contactWillCreate
        )
        return BillImportPrepareResult.Ready(session, preview(session))
    }

    /** 生成预览（纯计算，不访问数据库）。 */
    fun preview(session: BillImportSession): BillImportPreview {
        val plan = BillImportPlanner.plan(session.bill, session.existingRefs)
        val resolved = CategoryResolver.resolve(session.activeCategories)
        val categoryRows = plan.items
            .filter { it.slot != null }
            .groupBy { it.type to resolved.getValue(it.slot!!) }
            .map { (key, items) ->
                PreviewCategoryRow(
                    categoryId = key.second.id,
                    name = key.second.name,
                    emoji = key.second.emoji,
                    colorHex = key.second.colorHex,
                    type = key.first,
                    count = items.size,
                    cents = items.sumOf { it.amountCents }
                )
            }
            .toMutableList()
        // 转账不归属收支分类，单独作为一行「转账」展示
        if (plan.transferCount > 0) {
            categoryRows.add(
                PreviewCategoryRow(
                    categoryId = TRANSFER_ROW_ID,
                    name = TRANSFER_ROW_NAME,
                    emoji = TRANSFER_ROW_EMOJI,
                    colorHex = TRANSFER_COLOR_HEX,
                    type = TxType.TRANSFER,
                    count = plan.transferCount,
                    cents = plan.transferCents
                )
            )
        }
        categoryRows.sortWith(compareByDescending<PreviewCategoryRow> { it.cents }.thenBy { it.name })
        val skippedStats = SkipReason.entries.mapNotNull { reason ->
            plan.skipped[reason]?.takeIf { it > 0 }?.let { SkippedStat(reason, it) }
        }
        // 预览范围取记录中最早与最晚的交易时间（忽略无效时间的记录），不依赖文件头
        val validTimes = session.bill.records.filter { it.direction != BillDirection.INVALID }.map { it.occurredAt }
        return BillImportPreview(
            platform = session.bill.platform,
            rangeStart = validTimes.minOrNull(),
            rangeEnd = validTimes.maxOrNull(),
            totalRecords = plan.totalRecords,
            importCount = plan.items.size,
            expenseCount = plan.expenseCount,
            expenseCents = plan.expenseCents,
            incomeCount = plan.incomeCount,
            incomeCents = plan.incomeCents,
            transferCount = plan.transferCount,
            transferCents = plan.transferCents,
            categoryRows = categoryRows,
            skipped = skippedStats,
            account = PreviewAccount(session.accountName, session.accountEmoji, session.accountWillCreate),
            contactAccount = PreviewAccount(session.contactAccountName, session.contactAccountEmoji, session.contactAccountWillCreate)
        )
    }

    /** 确认写入：单事务内重新读取快照、去重规划后批量插入；重规划后无可导入项时提前返回且不产生副作用。 */
    suspend fun commit(session: BillImportSession): ImportOutcome {
        val now = System.currentTimeMillis()
        val outcome = database.withTransaction {
            val txDao = database.transactionDao()
            val categoryDao = database.categoryDao()
            val accountDao = database.accountDao()
            // 重新读取快照，防止预览期间数据变化；分别按会话快照与最新快照重规划
            val existingRefs = txDao.getAllImportRefs().toSet()
            val previewPlan = BillImportPlanner.plan(session.bill, session.existingRefs)
            val plan = BillImportPlanner.plan(session.bill, existingRefs)
            // 预览后新入库而被剔除的条数计入 duplicateCount
            val duplicateCount = previewPlan.items.count { it.importRef in existingRefs }
            val accountId = Ids.stable(session.bill.platform.accountKey)
            // 重规划后无可导入项（如并发去重）：不触碰分类/账户表，仅读取现有账户名后提前返回
            if (plan.items.isEmpty()) {
                val currentAccount = accountDao.getAnyById(accountId)
                val accountName = if (currentAccount != null && !currentAccount.deleted) {
                    currentAccount.name
                } else {
                    session.bill.platform.displayName
                }
                return@withTransaction ImportOutcome(
                    platform = session.bill.platform,
                    accountName = accountName,
                    insertedCount = 0,
                    duplicateCount = duplicateCount
                )
            }
            // 仅当存在非转账记录时才解析分类；该类型没有任何可用分类时，用稳定 ID 重建内置「其他」
            val resolved = if (plan.items.any { it.slot != null }) {
                CategoryResolver.resolve(categoryDao.getActiveForBackup())
            } else {
                emptyMap()
            }
            resolved.values.filter { it.needCreate }.distinctBy { it.id }.forEach { ref ->
                val type = if (ref.id == Ids.stable(DefaultData.Keys.EXPENSE_OTHER)) TxType.EXPENSE else TxType.INCOME
                categoryDao.insert(DefaultData.otherCategory(type, categoryDao.maxSortOrder(type) + 1, now))
            }
            // 平台账户：存在未删沿用（归档则恢复启用），否则用稳定 ID 重建（保留原有余额/排序/创建时间）
            val accountName = ensureAccount(
                accountDao, accountId, session.bill.platform.displayName, session.bill.platform.defaultEmoji, now
            )
            // 转账对端账户「往来」：仅当本次含转账记录时才确保其存在（首次自动创建）
            val hasTransfer = plan.items.any { it.type == TxType.TRANSFER }
            if (hasTransfer) {
                ensureAccount(accountDao, CONTACT_ACCOUNT_ID, DefaultData.CONTACT_ACCOUNT_NAME, DefaultData.CONTACT_ACCOUNT_EMOJI, now)
            }
            val entities = plan.items.map { item ->
                val slot = item.slot
                if (slot == null) {
                    // 转账：发出（支出方向）= 平台账户 → 往来，收到（收入方向）= 往来 → 平台账户
                    val outgoing = item.direction == BillDirection.EXPENSE
                    TransactionEntity(
                        id = Ids.newId(),
                        type = TxType.TRANSFER,
                        amountCents = item.amountCents,
                        categoryId = null,
                        accountId = if (outgoing) accountId else CONTACT_ACCOUNT_ID,
                        toAccountId = if (outgoing) CONTACT_ACCOUNT_ID else accountId,
                        note = item.note,
                        occurredAt = item.occurredAt,
                        createdAt = now,
                        updatedAt = now,
                        deleted = false,
                        importRef = item.importRef
                    )
                } else {
                    TransactionEntity(
                        id = Ids.newId(),
                        type = item.type,
                        amountCents = item.amountCents,
                        categoryId = resolved.getValue(slot).id,
                        accountId = accountId,
                        toAccountId = null,
                        note = item.note,
                        occurredAt = item.occurredAt,
                        createdAt = now,
                        updatedAt = now,
                        deleted = false,
                        importRef = item.importRef
                    )
                }
            }
            if (entities.isNotEmpty()) txDao.insertAll(entities)
            ImportOutcome(
                platform = session.bill.platform,
                accountName = accountName,
                insertedCount = entities.size,
                duplicateCount = duplicateCount
            )
        }
        if (outcome.insertedCount > 0) onDataChanged()
        return outcome
    }
}

/**
 * 确保导入目标账户存在且可用，返回账户名：
 * 存在且未删 → 归档时恢复启用并沿用原名/图标；不存在或已删 → 用稳定 ID 重建（保留原有余额/排序/创建时间）。
 */
private suspend fun ensureAccount(
    accountDao: AccountDao,
    id: String,
    defaultName: String,
    defaultEmoji: String,
    now: Long
): String {
    val existing = accountDao.getAnyById(id)
    if (existing != null && !existing.deleted) {
        if (existing.archived) {
            accountDao.insert(existing.copy(archived = false, updatedAt = now))
        }
        return existing.name
    }
    accountDao.insert(
        AccountEntity(
            id = id,
            name = defaultName,
            emoji = defaultEmoji,
            initialBalanceCents = existing?.initialBalanceCents ?: 0L,
            sortOrder = existing?.sortOrder ?: (accountDao.maxSortOrder() + 1),
            archived = false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            deleted = false
        )
    )
    return defaultName
}
