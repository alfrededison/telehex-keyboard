package com.telehex.typing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMemoryTest {
    private val memory = ContactMemory("")
    private var text = ""
    private var now = 0L

    private fun type(keys: String) = keys.forEach { text += it; memory.observe(text, false, ++now) }
    private fun backspace(times: Int = 1) = repeat(times) { text = text.dropLast(1); memory.observe(text, true, ++now) }
    /** App gửi tin nhắn rồi xoá trắng ô nhập, hoặc sang ô mới. */
    private fun cleared() { text = "" }
    private fun leave() { memory.finish(++now); text = "" }
    private fun learnTwice(contact: String) = repeat(2) { type(contact); leave() }
    private fun uses(contact: String): Int =
        memory.serialize().lines().firstOrNull { it.endsWith("\t$contact") }?.substringBefore('\t')?.toInt() ?: 0
    private fun suggest(before: String, field: ContactField = ContactField.TEXT, after: String = "") =
        memory.suggest(before, after, field).map { it.text }

    @Test
    fun suggestsOnlyAfterTheSecondUse() {
        type("an@gmail.com"); leave()
        assertEquals(emptyList<String>(), suggest("", ContactField.EMAIL))
        assertFalse(memory.hasSuggestions)
        type("an@gmail.com"); leave()
        assertEquals(listOf("an@gmail.com"), suggest("", ContactField.EMAIL))
        assertTrue(memory.hasSuggestions)
    }

    @Test
    fun remembersTheFinishedFormNotTheStepsBeforeIt() {
        type("a@b.co"); type("m"); type(" ok")
        assertEquals("1\t9\ta@b.com\n", memory.serialize())
        cleared(); type("x@vn.com.vn."); leave()
        assertEquals(0, uses("x@vn.com")); assertEquals(1, uses("x@vn.com.vn"))
    }

    @Test
    fun remembersAMessageSentByTheAppsOwnButton() {
        type("sdt 0912345678"); cleared(); type("o")
        assertEquals(1, uses("0912345678"))
    }

    @Test
    fun deletedOrMistypedContactsAreNotRemembered() {
        type("0912345678"); backspace(3); leave()
        type("09123456789"); leave()
        type("a@b.com"); type("@"); leave()
        assertTrue(memory.isEmpty)
        type("09123456789"); backspace(); leave()
        assertEquals(1, uses("0912345678"))
    }

    @Test
    fun oneContactInOneFieldCountsOnce() {
        type("0912345678 a"); backspace(2); type(" b"); leave()
        assertEquals(1, uses("0912345678"))
    }

    @Test
    fun contactsAlreadyInTheFieldAreNotCounted() {
        text = "0912345678"; type(" goi nhe"); leave()
        text = "a@b.com"; type(". "); leave()
        text = "goi 0912345678 nhe"; backspace(4); leave()
        text = "0912345678 "; backspace(); type(" a"); leave()
        assertTrue(memory.isEmpty)
    }

    @Test
    fun pastedContactsAreNotCountedEvenAfterEditing() {
        type("so cua anh la "); text += "0912345678 "; backspace(); leave()
        type("so cua anh la "); text += "0912345678"; type(" nhe"); leave()
        type("so la "); text += "091234567"; type("8 "); leave()
        text = "a@b.co"; type("m"); leave()
        // Cả ô bị thay bằng nội dung dán: app vừa gửi tin nhắn, hoặc chọn hết rồi dán; phím tiếp theo là cách, ↵ hay ⌫
        for (before in listOf("alo anh oi toi den roi", "alo", "a", "12345678", "hen gap lai nhe")) {
            for (pasted in listOf("0912345678", "hieu@gmail.com", "a@b.vn")) {
                type(before); text = pasted; type(" "); leave()
                type(before); text = pasted; memory.observe(text, false, ++now); leave()
                type(before); text = "$pasted "; backspace(); leave()
                type(before); text = "${pasted}x"; backspace(); leave()
            }
        }
        assertEquals("", memory.serialize())
        // Dán chữ khác rồi tự gõ số thì vẫn nhớ
        text = "noi dung dan vao tu cho khac "; type("0912345678"); leave()
        assertEquals(1, uses("0912345678"))
    }

    @Test
    fun remembersNumbersRegroupedByTheField() {
        for (shown in listOf("0", "09", "091", "0912", "0912 3", "091 234", "091 234 5", "091 234 56", "091 234 567", "091 234 56 78")) {
            text = shown; memory.observe(text, false, ++now)
        }
        leave()
        assertEquals(1, uses("0912345678"))
    }

    @Test
    fun remembersInLongTextAndWhenTelexKeysAreRestored() {
        type("chu ".repeat(60) + "0912345678"); backspace(2); type("78 nhe"); leave()
        assertEquals(1, uses("0912345678"))
        // VI: "info" đang hiện "ìno", chạm cách hay ↵ mới trả lại phím đã gõ
        for (end in listOf(" ", "")) {
            type("an@x.ìno"); text = "an@x.info$end"; memory.observe(text, false, ++now); leave()
        }
        assertEquals(2, uses("an@x.info"))
    }

    @Test
    fun acceptsVietnameseAndInternationalNumbersWithSeparators() {
        for (typed in listOf("0912 345 678", "0912.345.678", "091-234-5678")) { type(typed); leave() }
        assertEquals(3, uses("0912345678"))
        type("+84 912 345 678"); leave(); assertEquals(1, uses("+84912345678"))
        type("+44 20 7946 0958 nhe"); leave(); assertEquals(1, uses("+442079460958")); assertEquals(0, uses("+44207946"))
        type("02838221234"); leave(); assertEquals(1, uses("02838221234"))
        type("0912345678 0987654321 "); leave()
        assertEquals(4, uses("0912345678")); assertEquals(1, uses("0987654321"))
    }

    @Test
    fun ignoresCodesAccountsDatesAndLookalikes() {
        for (typed in listOf("123456", "001099012345", "0011001234567", "4111111111111111", "05.02.2026 08", "1900123456",
            "x0912345678", "https://x.vn/0912345678", "đa@b.vn", "a@b", "a..b@c.vn", "@b.com", "a@-b.com")) { type(typed); leave() }
        assertEquals("", memory.serialize())
    }

    @Test
    fun matchesWhatIsTypedAndSaysWhatToReplace() {
        learnTwice("hieu.ng@gmail.com"); learnTwice("0912345678")
        assertEquals(emptyList<String>(), suggest("hieu"))
        assertEquals(listOf("hieu.ng@gmail.com"), suggest("gửi Hieu."))
        assertEquals(listOf("hieu.ng@gmail.com"), suggest("h", ContactField.EMAIL))
        assertEquals("Hieu.", memory.suggest("gửi Hieu.", "", ContactField.TEXT).single().typed)
        assertEquals("0912 3", memory.suggest("số 5 0912 3", "", ContactField.TEXT).single().typed)
        assertEquals(emptyList<String>(), suggest("09"))
        assertEquals(listOf("0912345678"), suggest("09", ContactField.PHONE))
        assertEquals(listOf("0912345678"), suggest("", ContactField.PHONE))
        assertEquals(emptyList<String>(), suggest("", ContactField.NUMBER))
        // Đã gõ đủ, con trỏ giữa chữ, hay ô không dùng
        assertEquals(emptyList<String>(), suggest("0912345678"))
        assertEquals(emptyList<String>(), suggest("0912345678 ", ContactField.PHONE))
        assertEquals(emptyList<String>(), suggest("0912", after = "345"))
        assertEquals(emptyList<String>(), suggest("0912", ContactField.NONE))
    }

    @Test
    fun mostUsedComesFirstAndPickingCounts() {
        learnTwice("a@x.vn"); learnTwice("b@x.vn")
        assertEquals(listOf("b@x.vn", "a@x.vn"), suggest("", ContactField.EMAIL))
        memory.picked("a@x.vn", ++now)
        assertEquals(listOf("a@x.vn", "b@x.vn"), suggest("", ContactField.EMAIL))
        // Gõ dấu cách ngay sau gợi ý vừa chọn không đếm thêm
        text = "a@x.vn"; type(" "); leave()
        assertEquals(3, uses("a@x.vn"))
        memory.forget("a@x.vn")
        assertEquals(listOf("b@x.vn"), suggest("", ContactField.EMAIL))
    }

    @Test
    fun savedFormRoundTripsAndSkipsBrokenLines() {
        learnTwice("a@x.vn"); learnTwice("0912345678")
        val saved = memory.serialize()
        assertEquals(saved, ContactMemory(saved).serialize())
        assertEquals(saved, ContactMemory("rác\n5\t1\tkhông phải\n-1\t1\ta@b.vn\n\n$saved").serialize())
    }

    @Test
    fun dropsOneOffContactsFirstWhenFull() {
        learnTwice("giu@x.vn")
        repeat(ContactMemory.MAX_ENTRIES + 5) { type("a$it@x.vn"); leave() }
        assertEquals(ContactMemory.MAX_ENTRIES, memory.serialize().trim().lines().size)
        assertEquals(2, uses("giu@x.vn")); assertEquals(0, uses("a0@x.vn"))
    }

    @Test
    fun stillLearnsWhenFullOfFrequentContacts() {
        repeat(ContactMemory.MAX_ENTRIES) { learnTwice("a$it@x.vn") }
        learnTwice("moi@x.vn")
        assertEquals(2, uses("moi@x.vn")); assertEquals(0, uses("a0@x.vn")); assertEquals(2, uses("a1@x.vn"))
    }
}
