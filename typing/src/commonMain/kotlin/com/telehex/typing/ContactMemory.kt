package com.telehex.typing

/** Loại ô nhập đối với việc nhớ số điện thoại và email; mỗi app tự phân loại ô của hệ điều hành mình. */
enum class ContactField {
    /** Không nhớ, không gợi ý: mật khẩu, địa chỉ web, ngày giờ, ô cấm gợi ý… */
    NONE,
    TEXT,
    NUMBER,
    PHONE,
    EMAIL,
}

/** Gợi ý [text] thay cho [typed], phần đã gõ ngay trước con trỏ (rỗng khi chưa gõ gì). */
class ContactSuggestion(val typed: String, val text: String)

/**
 * Nhớ số điện thoại và email người dùng tự gõ, để gợi ý lại khi đã gõ từ [MIN_USES] lần; dùng chung cho hai app. App gọi
 * [observe] sau mỗi phím, [finish] khi rời ô nhập hay bấm ↵, và ghi [serialize] khi các hàm đó trả về true.
 *
 * Chỉ nhận số Việt Nam đủ độ dài (di động, cố định) và số quốc tế có dấu `+`, để mã OTP, số tài khoản, số thẻ, số căn
 * cước không bị nhớ nhầm, kể cả ở ô số điện thoại (nhiều app dùng loại ô này cho mã số).
 */
class ContactMemory(saved: String) {
    private class Entry(val text: String, var uses: Int, var lastMs: Long)

    /** Số hay email đọc được: [raw] đúng như trong ô nhập, [key] dạng chuẩn để lưu, [span] = số ký tự từ đầu nó tới con trỏ, tính như [typed]. */
    private class Found(val raw: String, val key: String, val span: Int)

    private val entries = LinkedHashMap<String, Entry>()

    /** Số/email vừa gõ xong nhưng chưa chắc đã hết ("a@b.co" còn có thể thành "a@b.com"). */
    private var draft: Found? = null

    /** Số/email đã tính ở ô này và còn nằm trong ô: xoá dấu cách rồi gõ lại thì không đếm thêm lần nữa. */
    private var counted: Found? = null

    /**
     * Văn bản trước con trỏ ở phím trước, và số ký tự cuối của nó do người dùng gõ (không phải dán hay có sẵn). Cả hai không kể
     * dấu ngăn cách ([withoutSeparators]), vì ô số điện thoại hay tự chia lại nhóm số: "0912 3" → "091 23".
     */
    private var previous: String? = null
    private var typed = 0

    init {
        for (line in saved.lineSequence()) {
            val parts = line.split('\t')
            val uses = parts.getOrNull(0)?.toIntOrNull() ?: continue
            val last = parts.getOrNull(1)?.toLongOrNull() ?: continue
            val text = parts.getOrNull(2) ?: continue
            if (uses > 0 && contactAtEnd(text)?.key == text) entries[text] = Entry(text, uses, last)
        }
        trim(keep = null)
    }

    val isEmpty: Boolean get() = entries.isEmpty()

    /** Có gì để gợi ý không; chưa có thì app khỏi đọc ô nhập. */
    val hasSuggestions: Boolean get() = entries.values.any { it.uses >= MIN_USES }

    fun serialize(): String = entries.values.joinToString("") { "${it.uses}\t${it.lastMs}\t${it.text}\n" }

    /**
     * Sau một phím người dùng gõ: [before] là văn bản trước con trỏ, [deleted] khi phím đó xoá chữ.
     * @return true nếu vừa nhớ thêm (cần ghi lại).
     */
    fun observe(before: String, deleted: Boolean, nowMs: Long): Boolean {
        trackTyped(withoutSeparators(before.takeLast(CONTEXT)), deleted)
        counted?.let { if (it.raw !in before) counted = null }
        // Chỉ nhớ khi cả số/email là do gõ: dán rồi sửa, hay gõ tiếp sau số có sẵn trong ô thì không tính
        val found = contactAtEnd(before)?.takeIf { it.span <= typed }
        val old = draft
        // Con trỏ còn ở đúng số/email đó, hay gõ tiếp cho dài thêm
        if (old != null && found != null && found.raw.startsWith(old.raw)) {
            draft = if (found.key == old.key) old else found
            return false
        }
        val learned = old != null && !deleted && leftBehind(old, before) && count(old, nowMs)
        draft = found?.takeIf { it.key != counted?.key }
        return learned
    }

    /** Rời ô nhập hoặc bấm ↵: số/email đang gõ dở là bản cuối. @return true nếu vừa nhớ thêm. */
    fun finish(nowMs: Long): Boolean {
        val last = draft
        discardDraft()
        return last != null && count(last, nowMs)
    }

    /** Bỏ số/email đang gõ mà không nhớ (ẩn danh, cắt, hoàn tác). */
    fun discardDraft() {
        draft = null
        previous = null
        typed = 0
    }

    /** Chọn một gợi ý cũng là một lần dùng. */
    fun picked(text: String, nowMs: Long) {
        discardDraft()
        count(Found(text, text, text.length), nowMs)
    }

    fun forget(text: String) {
        entries.remove(text)
        discardDraft()
    }

    fun clear() {
        entries.clear()
        discardDraft()
        counted = null
    }

    /**
     * Gợi ý cho chữ ngay trước con trỏ, hay dùng nhất trước. Ô email/điện thoại gợi ý cả khi chưa gõ gì. Ô khác thì số điện
     * thoại cần ba chữ số, email cần một ký tự không phải chữ cái ("hieu@", "hieu.n"), để không chen vào gợi ý từ.
     */
    fun suggest(before: String, after: String, field: ContactField): List<ContactSuggestion> {
        if (field == ContactField.NONE || after.firstOrNull()?.let { it.isLetterOrDigit() || it in "@_+" } == true) return emptyList()
        val ready = entries.values.filter { it.uses >= MIN_USES }
            .sortedWith(compareByDescending<Entry> { it.uses }.thenByDescending { it.lastMs })
        if (ready.isEmpty()) return emptyList()
        val emails = emailPrefix(before, field)
        val phones = phonePrefixes(before, field)
            .firstOrNull { raw -> ready.any { isPhone(it.text) && it.text.startsWith(canonicalPhone(raw)) } }
        return ready.mapNotNull { entry ->
            val typed = if (isPhone(entry.text)) phones else emails
            val prefix = typed?.let { if (isPhone(entry.text)) canonicalPhone(it) else it.lowercase() } ?: return@mapNotNull null
            if (entry.text != prefix && entry.text.startsWith(prefix)) ContactSuggestion(typed, entry.text) else null
        }.take(MAX_SUGGESTIONS)
    }

    private fun count(contact: Found, nowMs: Long): Boolean {
        counted = contact
        val entry = entries.getOrPut(contact.key) { Entry(contact.key, 0, nowMs) }
        entry.uses++
        entry.lastMs = nowMs
        trim(keep = entry)
        return true
    }

    /**
     * Cập nhật [typed] bằng cách so [text] với lần trước. Một phím chỉ thêm hay xoá ở cuối, hoặc viết lại các chữ cái cuối
     * (Telex đổi dấu, trả lại phím đã gõ). Khác đi thì văn bản đã đổi từ bên ngoài (dán, dời con trỏ, app xoá ô): chỉ phím
     * vừa gõ là của người dùng.
     */
    private fun trackTyped(text: String, deleted: Boolean) {
        val last = previous
        previous = text
        typed = last?.let { typedAfter(it, text, deleted) } ?: if (deleted) 0 else 1
    }

    private fun typedAfter(last: String, text: String, deleted: Boolean): Int? {
        fun sameStart(removed: Int, added: Int) =
            added <= text.length && last.dropLast(removed).takeLast(ALIGN) == text.dropLast(added).takeLast(ALIGN)
        if (sameStart(0, 0)) return typed // phím chỉ thêm hay xoá dấu ngăn cách
        if (deleted) (1..last.length).firstOrNull { sameStart(it, 0) }?.let { return maxOf(0, typed - it) }
        else if (sameStart(0, 1)) return typed + 1
        for (removed in 1..minOf(MAX_WORD, last.takeLastWhile { it.isLetter() }.length)) {
            for (added in 1..removed + MAX_STEP) {
                val rewritten = text.takeLast(added).dropLast(if (deleted) 0 else 1)
                if (rewritten.all { it.isLetter() } && sameStart(removed, added)) return maxOf(0, typed - removed) + added
            }
        }
        return null
    }

    /** Quá [MAX_ENTRIES] thì bỏ mục mới gõ một lần trước, rồi tới mục lâu không dùng nhất; không bỏ [keep], mục vừa nhớ. */
    private fun trim(keep: Entry?) {
        while (entries.size > MAX_ENTRIES) {
            val oldest = entries.values.filter { it !== keep }.minWith(compareBy<Entry> { it.uses >= MIN_USES }.thenBy { it.lastMs })
            entries.remove(oldest.text)
        }
    }

    /**
     * Người dùng đã gõ xong [old] và đi tiếp: sau nó là khoảng trắng hay dấu câu, hoặc nó không còn trước con trỏ dù không ai
     * xoá (app đã gửi tin nhắn, con trỏ sang chỗ khác). Dính thêm chữ số thì là gõ sai, không nhớ.
     */
    private fun leftBehind(old: Found, before: String): Boolean {
        val at = before.lastIndexOf(old.raw)
        if (at < 0) return true
        return before.substring(at + old.raw.length).takeWhile { !it.isWhitespace() }.none { it.isLetterOrDigit() || it == '@' }
    }

    companion object {
        /** Gõ đủ chừng này lần mới gợi ý: số gõ một lần hay gõ sai không hiện ra. */
        const val MIN_USES = 2
        const val MAX_ENTRIES = 200
        const val MAX_SUGGESTIONS = 6

        /** App cần đưa ít nhất chừng này ký tự trước con trỏ. */
        const val CONTEXT = 160

        /** Viết lại các chữ cái cuối làm văn bản dài thêm tối đa chừng này (trả lại các phím dấu Telex, cộng phím vừa gõ). */
        private const val MAX_STEP = 4
        private const val MAX_WORD = 32
        private const val ALIGN = 20
        private const val MAX_EMAIL = 80
        private const val MAX_PHONE_RUN = 32
        private const val MIN_PHONE_PREFIX = 3
        private const val PHONE_SEPARATORS = " .-"
        private const val CLOSING = ".,;:!?…)]}>\"'”’"

        private val EMAIL = Regex("[a-z0-9_%+-]+(?:\\.[a-z0-9_%+-]+)*@(?:[a-z0-9]+(?:-+[a-z0-9]+)*\\.)+[a-z]{2,24}")
        // Nhóm đầu từ ba chữ số, để ngày giờ "05.02.2026 08" không thành số điện thoại
        private val PHONE = Regex("(?:\\+[0-9]+|0[0-9]{2,})(?:[ .-][0-9]+)*")

        private fun isDigit(c: Char) = c in '0'..'9'
        private fun isEmailChar(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || isDigit(c) || c in "._%+-@"
        private fun isPhone(text: String) = '@' !in text

        private fun withoutSeparators(text: String) = text.filterNot { it in " .-()\u00A0" }

        /** "+84 912.345.678" → "+84912345678". */
        private fun canonicalPhone(raw: String) = raw.filterNot { it in PHONE_SEPARATORS }

        private fun contactAtEnd(before: String): Found? {
            // Dấu cách chưa chắc là hết: số quốc tế hay gõ rời ("+44 20 7946 0958")
            val text = before.trimEnd { it in CLOSING || it == ' ' }
            val email = text.takeLastWhile(::isEmailChar)
            if (email.length <= MAX_EMAIL && standsAlone(text, email) && EMAIL.matches(email.lowercase())) {
                return Found(email, email.lowercase(), withoutSeparators(before.substring(text.length - email.length)).length)
            }
            return phoneStarts(text).firstOrNull { PHONE.matches(it) && validPhone(canonicalPhone(it)) }
                ?.let { Found(it, canonicalPhone(it), withoutSeparators(before.substring(text.length - it.length)).length) }
        }

        private fun validPhone(number: String): Boolean = when {
            number.startsWith("+84") -> validPhone("0" + number.drop(3))
            number.startsWith("+") -> number[1] != '0' && number.length in 9..16
            number.startsWith("02") -> number.length == 11
            else -> number.length == 10 && number[1] in "35789"
        }

        /** Các đoạn cuối [text] có thể là một số gõ rời, dài nhất trước: "5 0912 345" → "5 0912 345", "0912 345", "345". */
        private fun phoneStarts(text: String): List<String> {
            val run = text.takeLastWhile { isDigit(it) || it == '+' || it in PHONE_SEPARATORS }
            return run.indices.filter { i ->
                run.length - i <= MAX_PHONE_RUN && run[i] !in PHONE_SEPARATORS &&
                    (if (i == 0) standsAlone(text, run) && text.getOrNull(text.length - run.length - 1) != '/' else run[i - 1] in PHONE_SEPARATORS)
            }.map { run.substring(it) }
        }

        /** [tail] ở cuối [text] không dính vào chữ phía trước ("đa@b.vn" không phải email "a@b.vn"). */
        private fun standsAlone(text: String, tail: String): Boolean =
            text.getOrNull(text.length - tail.length - 1)?.let { it.isLetterOrDigit() || it in "@_" } != true

        private fun emailPrefix(before: String, field: ContactField): String? {
            if (field != ContactField.EMAIL && field != ContactField.TEXT) return null
            val token = before.takeLastWhile(::isEmailChar)
            val enough = field == ContactField.EMAIL || (token.length >= 2 && token.any { !it.isLetter() })
            return token.takeIf { enough && standsAlone(before, it) }
        }

        private fun phonePrefixes(before: String, field: ContactField): List<String> {
            if (field == ContactField.PHONE && (before.isEmpty() || before.last() == '\n')) return listOf("")
            val min = if (field == ContactField.PHONE) 1 else MIN_PHONE_PREFIX
            return phoneStarts(before).filter { raw -> raw.count(::isDigit) >= min || (min == 1 && raw == "+") }
        }
    }
}
