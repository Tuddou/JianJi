package com.zh.jianji.data.repo

import com.zh.jianji.data.db.CategoryDao
import com.zh.jianji.data.db.CategoryEntity
import com.zh.jianji.data.db.TransactionDao
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.Ids
import kotlinx.coroutines.flow.Flow

/** 收支分类仓储：内置分类只允许编辑/停用，自定义分类未被使用时才可删除。 */
class CategoryRepository(
    private val categoryDao: CategoryDao,
    private val transactionDao: TransactionDao
) {
    fun observeActive(type: TxType): Flow<List<CategoryEntity>> = categoryDao.observeActive(type)

    fun observeAll(type: TxType): Flow<List<CategoryEntity>> = categoryDao.observeAll(type)

    suspend fun add(type: TxType, name: String, emoji: String, colorHex: String): ActionResult {
        if (type == TxType.TRANSFER) return ActionResult(false, "不支持转账分类")
        val clean = name.trim()
        val error = validateName(clean)
        if (error != null) return ActionResult(false, error)
        val now = System.currentTimeMillis()
        categoryDao.insert(
            CategoryEntity(
                id = Ids.newId(),
                name = clean,
                type = type,
                emoji = emoji.ifBlank { "📦" },
                colorHex = colorHex,
                sortOrder = categoryDao.maxSortOrder(type) + 1,
                isBuiltIn = false,
                archived = false,
                createdAt = now,
                updatedAt = now,
                deleted = false
            )
        )
        return ActionResult(true, "已添加分类")
    }

    suspend fun update(category: CategoryEntity, name: String, emoji: String, colorHex: String): ActionResult {
        val clean = name.trim()
        val error = validateName(clean)
        if (error != null) return ActionResult(false, error)
        categoryDao.update(
            category.copy(
                name = clean,
                emoji = emoji.ifBlank { "📦" },
                colorHex = colorHex,
                updatedAt = System.currentTimeMillis()
            )
        )
        return ActionResult(true, "已保存")
    }

    suspend fun setArchived(id: String, archived: Boolean): ActionResult {
        categoryDao.setArchived(id, archived, System.currentTimeMillis())
        return ActionResult(true, if (archived) "已停用" else "已启用")
    }

    suspend fun delete(category: CategoryEntity): ActionResult {
        if (category.isBuiltIn) return ActionResult(false, "内置分类不可删除，可以停用")
        if (transactionDao.countByCategory(category.id) > 0) {
            return ActionResult(false, "该分类已被账单使用，只能停用")
        }
        categoryDao.softDelete(category.id, System.currentTimeMillis())
        return ActionResult(true, "已删除分类")
    }

    private fun validateName(name: String): String? = when {
        name.isEmpty() -> "分类名称不能为空"
        name.length > 8 -> "分类名称最多 8 个字"
        else -> null
    }
}
