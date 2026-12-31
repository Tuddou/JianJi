package com.zh.jianji.data.billimport

import com.zh.jianji.data.backup.BackupFile
import com.zh.jianji.data.db.TransactionEntity
import com.zh.jianji.data.db.TxType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 备份 JSON 与新增 importRef 字段的兼容性测试。 */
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
}
