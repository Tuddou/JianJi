package com.zh.jianji.data.billimport

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** zip 解包工具：限制单条目与总解压大小，供 xlsx 读取与压缩包账单解包共用。 */
internal object ZipSupport {
    /** 单个条目解压上限 20 MiB（与账单文件大小上限一致）。 */
    const val MAX_ENTRY_BYTES = 20 * 1024 * 1024

    /** 一次解包总大小上限 40 MiB，防止异常压缩包占用过多内存。 */
    const val MAX_TOTAL_BYTES = 40 * 1024 * 1024

    /** 解出全部非目录条目（路径分隔符统一为 /）；超限或格式错误抛异常。 */
    fun readEntries(bytes: ByteArray): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_ENTRY_BYTES) throw IllegalStateException("zip 条目过大")
                }
                total += out.size()
                if (total > MAX_TOTAL_BYTES) throw IllegalStateException("zip 内容过大")
                result[entry.name.replace('\\', '/')] = out.toByteArray()
            }
        }
        return result
    }
}
