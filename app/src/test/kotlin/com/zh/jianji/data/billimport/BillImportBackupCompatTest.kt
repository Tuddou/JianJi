package com.zh.jianji.data.billimport

import com.zh.jianji.data.backup.BackupFile
import com.zh.jianji.data.backup.BackupValidator
import com.zh.jianji.data.db.AccountEntity
import com.zh.jianji.data.db.DefaultData
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import com.zh.jianji.util.Ids
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 备份 JSON 与新增 importRef 字段、转账+「往来」账户的兼容性测试。 */
class BillImportBackupCompatTest {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Test
    fun oldBackupWithoutImportRef_decodesToNull() {
        val raw = """{"schemaVersion":1,"exportedAt":1,"appVersion":"1.0.0","transactions":[{"id":"t1","type":"EXPENSE","amountCents":100,"categoryId":"c1","accountId":"a1","note":"","occurredAt":1,"createdAt":1,"updatedAt":1,"deleted":false}],"categories":[],"accounts":[],"budgets":[]}"""
        val file = json.decodeFromString(BackupFile.serializer(), raw)
        val tx = file.transactions.single()
        assertNull(tx.importRef)
        assertEquals("t1", tx.id)
    }

    @Test
    fun backupRoundTrip_keepsImportRef() {
        val tx = TransactionEntity(
            id = "t1",
            type = TxType.EXPENSE,
            amountCents = 1200L,
            categoryId = "c1",
            accountId = "a1",
            note = "美团 · 饭",
            occurredAt = 100L,
            createdAt = 100L,
            updatedAt = 100L,
            importRef = "wechat:4200001"
        )
        val file = BackupFile(
            schemaVersion = 1,
            exportedAt = 1L,
            transactions = listOf(tx)
        )
        val raw = json.encodeToString(BackupFile.serializer(), file)
        assertTrue(raw.contains("\"importRef\": \"wechat:4200001\""))
        val back = json.decodeFromString(BackupFile.serializer(), raw)
        assertEquals("wechat:4200001", back.transactions.single().importRef)
        assertEquals(1, back.schemaVersion)
    }

    @Test
    fun transferWithContactAccount_roundTripsAndPassesValidation() {
        // 导入的转账记录（平台账户 ↔ 往来账户）可正常备份、通过校验并还原
        val wechatId = Ids.stable(DefaultData.Keys.ACCOUNT_WECHAT)
        val contactId = Ids.stable(DefaultData.Keys.ACCOUNT_CONTACT)
        val wechat = AccountEntity(id = wechatId, name = "微信", emoji = "💚", sortOrder = 1, createdAt = 1L, updatedAt = 1L)
        val contact = AccountEntity(
            id = contactId,
            name = DefaultData.CONTACT_ACCOUNT_NAME,
            emoji = DefaultData.CONTACT_ACCOUNT_EMOJI,
            sortOrder = 5,
            createdAt = 1L,
            updatedAt = 1L
        )
        val tx = TransactionEntity(
            id = "t2",
            type = TxType.TRANSFER,
            amountCents = 2000L,
            categoryId = null,
            accountId = wechatId,
            toAccountId = contactId,
            note = "李文彬 · 转账",
            occurredAt = 100L,
            createdAt = 100L,
            updatedAt = 100L,
            importRef = "wechat:4200002"
        )
        val file = BackupFile(
            schemaVersion = 1,
            exportedAt = 1L,
            transactions = listOf(tx),
            accounts = listOf(wechat, contact)
        )
        val raw = json.encodeToString(BackupFile.serializer(), file)
        val back = json.decodeFromString(BackupFile.serializer(), raw)
        assertNull(BackupValidator.validate(back))
        val restored = back.transactions.single()
        assertEquals(TxType.TRANSFER, restored.type)
        assertEquals(wechatId, restored.accountId)
        assertEquals(contactId, restored.toAccountId)
        assertNull(restored.categoryId)
        assertEquals("wechat:4200002", restored.importRef)
    }
}
