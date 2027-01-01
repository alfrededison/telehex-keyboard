package com.telehex.keyboard.data

import android.content.Context
import com.telehex.typing.ContactMemory
import java.io.File

/**
 * File lưu số điện thoại và email hay nhập ([ContactMemory]), trong bộ nhớ riêng của app. Không lên bản sao lưu đám mây
 * của Android (backup_rules.xml); sao lưu thủ công thì có.
 */
class ContactStore(context: Context) {
    private val file = File(context.filesDir, FILE)
    private val tmp = File(context.filesDir, "$FILE.tmp")
    val memory = ContactMemory(runCatching { file.readText() }.getOrDefault(""))

    /** Ghi qua file tạm để không mất dữ liệu cũ nếu bị ngắt giữa chừng. */
    fun save() {
        runCatching {
            tmp.writeText(memory.serialize())
            tmp.renameTo(file)
        }
        tmp.delete()
    }

    fun clear() {
        memory.clear()
        file.delete()
        tmp.delete()
    }

    companion object { const val FILE = "contacts.tsv" }
}
