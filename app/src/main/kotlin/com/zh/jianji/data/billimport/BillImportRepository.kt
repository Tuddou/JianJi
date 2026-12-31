package com.zh.jianji.data.billimport

import androidx.room.withTransaction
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

/** 账单导入仓储：解析文件、生成预览、确认后单事务写入。 */
class BillImportRepository(private val database: AppDatabase) {

    /** 解析文件并组装导入会话（查重集合、分类与账户快照），返回默认范围下的预览。 */
    suspend fun prepare(bytes: ByteArray): BillImportPrepareResult {
        val parsed = BillImportParser.parse(bytes)
        if (parsed is ParseResult.Failure) return BillImportPrepareResult.Failure(parsed.message)
        val bill = (parsed as ParseResult.Success).bill
        val existingRefs = database.transactionDao().getAllImportRefs().toSet()
        val activeCategories = database.categoryDao().getActiveForBackup()
        val account = database.accountDao().getAnyById(Ids.stable(bill.platform.accountKey))
        val willCreate = account == null || account.deleted
        val session = BillImportSession(
            bill = bill,
            existingRefs = existingRefs,
            activeCategories = activeCategories,
            accountName = if (willCreate) bill.platform.displayName else account.name,
            accountEmoji = if (willCreate) bill.platform.defaultEmoji else account.emoji,
            accountWillCreate = willCreate
        )
        val scope = BillImportPlanner.defaultScope(bill)
        return BillImportPrepareResult.Ready(session, scope, preview(session, scope))
    }

    /** 按指定范围生成预览（纯计算，不访问数据库；切换范围只走这里）。 */
    fun preview(session: BillImportSession, scope: ImportScope): BillImportPreview {
        val plan = BillImportPlanner.plan(session.bill, scope, session.existingRefs)
        val resolved = CategoryResolver.resolve(session.activeCategories)
        val categoryRows = plan.items
            .groupBy { it.type to resolved.getValue(it.slot) }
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
            .sortedWith(compareByDescending<PreviewCategoryRow> { it.cents }.thenBy { it.name })
        val skippedStats = SkipReason.entries.mapNotNull { reason ->
            plan.skipped[reason]?.takeIf { it > 0 }?.let { SkippedStat(reason, it) }
        }
        return BillImportPreview(
            platform = session.bill.platform,
            rangeStart = session.bill.rangeStart,
            rangeEnd = session.bill.rangeEnd,
            scope = scope,
            totalRecords = plan.totalRecords,
            importCount = plan.items.size,
            expenseCount = plan.expenseCount,
            expenseCents = plan.expenseCents,
            incomeCount = plan.incomeCount,
            incomeCents = plan.incomeCents,
            categoryRows = categoryRows,
            skipped = skippedStats,
            account = PreviewAccount(session.accountName, session.accountEmoji, session.accountWillCreate)
        )
    }

    /** 确认写入：单事务内重新读取快照、去重规划后批量插入；重规划后无可导入项时提前返回且不产生副作用。 */
    suspend fun commit(session: BillImportSession, scope: ImportScope): ImportOutcome {
        val now = System.currentTimeMillis()
        return database.withTransaction {
            val txDao = database.transactionDao()
            val categoryDao = database.categoryDao()
            val accountDao = database.accountDao()
            // 重新读取快照，防止预览期间数据变化；分别按会话快照与最新快照重规划
            val existingRefs = txDao.getAllImportRefs().toSet()
            val previewPlan = BillImportPlanner.plan(session.bill, scope, session.existingRefs)
            val plan = BillImportPlanner.plan(session.bill, scope, existingRefs)
            // 预览后新入库而被剔除的条数计入 duplicateCount
            val duplicateCount = previewPlan.items.count { it.importRef in existingRefs }
            val accountId = Ids.stable(session.bill.platform.accountKey)
            // 重规划后无可导入项（如跨月被剔除或并发去重）：不触碰分类/账户表，仅读取现有账户名后提前返回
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
            val resolved = CategoryResolver.resolve(categoryDao.getActiveForBackup())
            // 该类型没有任何可用分类时，用稳定 ID 重建内置「其他」
            resolved.values.filter { it.needCreate }.distinctBy { it.id }.forEach { ref ->
                val type = if (ref.id == Ids.stable(DefaultData.Keys.EXPENSE_OTHER)) TxType.EXPENSE else TxType.INCOME
                categoryDao.insert(DefaultData.otherCategory(type, categoryDao.maxSortOrder(type) + 1, now))
            }
            // 目标账户：存在且未删则必要时恢复启用；不存在或已删则用稳定 ID 重建（保留原有余额/排序/创建时间）
            val existingAccount = accountDao.getAnyById(accountId)
            val accountName: String
            if (existingAccount != null && !existingAccount.deleted) {
                accountName = existingAccount.name
                if (existingAccount.archived) {
                    accountDao.insert(existingAccount.copy(archived = false, updatedAt = now))
                }
            } else {
                accountName = session.bill.platform.displayName
                accountDao.insert(
                    AccountEntity(
                        id = accountId,
                        name = accountName,
                        emoji = session.bill.platform.defaultEmoji,
                        initialBalanceCents = existingAccount?.initialBalanceCents ?: 0L,
                        sortOrder = existingAccount?.sortOrder ?: (accountDao.maxSortOrder() + 1),
                        archived = false,
                        createdAt = existingAccount?.createdAt ?: now,
                        updatedAt = now,
                        deleted = false
                    )
                )
            }
            val entities = plan.items.map { item ->
                TransactionEntity(
                    id = Ids.newId(),
                    type = item.type,
                    amountCents = item.amountCents,
                    categoryId = resolved.getValue(item.slot).id,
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
            if (entities.isNotEmpty()) txDao.insertAll(entities)
            ImportOutcome(
                platform = session.bill.platform,
                accountName = accountName,
                insertedCount = entities.size,
                duplicateCount = duplicateCount
            )
        }
    }
}
