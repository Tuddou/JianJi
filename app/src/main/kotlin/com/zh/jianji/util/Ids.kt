package com.zh.jianji.util

import java.util.UUID

/** 主键生成：业务数据用随机 UUID，内置数据用稳定 UUID 以便后续多端同步时保持同一 ID。 */
object Ids {
    fun newId(): String = UUID.randomUUID().toString()

    fun stable(key: String): String =
        UUID.nameUUIDFromBytes("com.zh.jianji.$key".toByteArray(Charsets.UTF_8)).toString()
}
