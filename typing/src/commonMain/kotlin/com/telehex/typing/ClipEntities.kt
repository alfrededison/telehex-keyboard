package com.telehex.typing

/** Loại ô nhập đang dùng, quyết định mục nào từ clipboard đáng gợi ý và chèn ở dạng nào. */
enum class ClipField { TEXT, EMAIL, PHONE, NUMBER }

/** Một email hay số tìm thấy trong văn bản đã chép; [text] giữ cách viết gốc ("0912 345 678"). */
class ClipEntity(val text: String, val isEmail: Boolean) {
    /** Chữ chèn vào ô loại [field]: ô số/điện thoại bỏ dấu ngăn cách; null nếu mục không hợp với ô đó. */
    fun insertion(field: ClipField): String? = when (field) {
        ClipField.TEXT -> text
        ClipField.EMAIL -> text.takeIf { isEmail }
        ClipField.PHONE -> if (isEmail) null else (if ('+' in text) "+" else "") + digits
        ClipField.NUMBER -> if (isEmail) null else digits
    }

    /** Chỉ chữ số; "500k" là 500000, số 0 trong "+84 (0)912…" không quay khi đã có mã nước. */
    private val digits: String
        get() = (if (text.startsWith("(0)")) text else text.replace("(0)", "")).filter { it in '0'..'9' } +
            if (text.endsWith('k', ignoreCase = true)) "000" else ""
}

/**
 * Tách email và số (điện thoại, OTP, số tài khoản/thẻ, số tiền) từ văn bản đã chép để gợi ý dán riêng từng mục như Gboard.
 * Bỏ qua ngày giờ, năm, số thập phân, địa chỉ web và số dính trong mã có chữ.
 */
object ClipEntities {
    /** Văn bản dài hơn thì không xét, như clipboard history. */
    const val MAX_TEXT = 10_000
    const val MAX_ENTITIES = 6

    // Lookbehind giữ thời gian tuyến tính trên chuỗi dài không có "@"; số phần tên miền có giới hạn vì nhóm lặp không giới
    // hạn làm tràn ngăn xếp của bộ regex ("a@b.b.b.…")
    private val EMAIL = Regex("(?<![A-Za-z0-9._%+-])[A-Za-z0-9_%+-][A-Za-z0-9._%+-]*@(?:[A-Za-z0-9-]{1,63}\\.){1,8}[A-Za-z]{2,}")

    /** Những đoạn có chữ số nhưng không phải số cần dán: địa chỉ web, ngày, giờ. */
    private val IGNORED = listOf(
        Regex("(?:https?://|www\\.)\\S+", RegexOption.IGNORE_CASE),
        Regex("(?<![0-9])[0-9]{1,2}([/.-])[0-9]{1,2}\\1(?:19|20)[0-9]{2}(?![0-9])"),
        Regex("(?<![0-9])(?:19|20)[0-9]{2}([/.-])[0-9]{1,2}\\1[0-9]{1,2}(?![0-9])"),
        Regex("(?<![0-9])[0-9]{1,2}/(?:19|20)[0-9]{2}(?![0-9])"),
        Regex("(?<![0-9])[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?(?![0-9])"),
    )
    private val DIGITS = Regex("[0-9]+")
    private val SPACES = setOf(" ", "\u00A0")
    private val DASHES = setOf("-", "\u2011", "\u2013")
    private val PHONE_GAPS = SPACES + DASHES + setOf(".", " - ", " \u2013 ", ")", ") ", ")-", "(", " (")
    private val CURRENCY = setOf("đ", "d", "đồng", "vnd", "vnđ")
    private const val THOUSAND = "k"

    /** Số dài nhất ghép từ chừng này nhóm chữ số ("+84 9 12 34 56 78"). */
    private const val MAX_GROUPS = 8

    /** Các mục theo thứ tự xuất hiện, không trùng. */
    fun find(text: String): List<ClipEntity> {
        if (text.length > MAX_TEXT) return emptyList()
        // "nguyễn@gmail.com": phần khớp "n@gmail.com" là địa chỉ khác, bỏ hẳn
        val emails = EMAIL.findAll(text).filter { !endsWord(text.getOrNull(it.range.first - 1)) }
            .map { it.range.first to ClipEntity(withoutNextSentence(it.value), isEmail = true) }.toList()
        var rest = blank(text, EMAIL)
        for (ignored in IGNORED) rest = blank(rest, ignored)
        return (emails + numbers(rest)).sortedBy { it.first }.map { it.second }
            .distinctBy { it.insertion(ClipField.PHONE) ?: it.text.lowercase() }
    }

    /** Chữ để hiện trên thanh gợi ý (và chèn khi chạm) cho ô loại [field], tối đa [MAX_ENTITIES] mục hợp với ô đó. */
    fun offers(entities: List<ClipEntity>, field: ClipField): List<String> =
        entities.mapNotNull { it.insertion(field) }.take(MAX_ENTITIES)

    /** Thay phần khớp bằng ký tự không thuộc số nào, giữ nguyên vị trí các phần còn lại. */
    private fun blank(text: String, regex: Regex): String = regex.replace(text) { "\u0000".repeat(it.value.length) }

    /** "a@b.com.Xin chào" viết thiếu dấu cách: phần cuối viết hoa sau tên miền viết thường là chữ đầu câu sau. */
    private fun withoutNextSentence(email: String): String {
        val local = email.substringBefore('@')
        val labels = email.substringAfter('@').split('.').toMutableList()
        while (labels.size > 2 && labels.last()[0] in 'A'..'Z' && labels[1].let { it.length >= 2 && it[0] in 'a'..'z' }) labels.removeAt(labels.lastIndex)
        return local + "@" + labels.joinToString(".")
    }

    private fun numbers(text: String): List<Pair<Int, ClipEntity>> {
        val groups = DIGITS.findAll(text).map { it.range }.toList()
        val found = ArrayList<Pair<Int, ClipEntity>>()
        var i = 0
        while (i < groups.size) {
            // Ghép được nhiều nhóm nhất: "0912 345 678" là một số, không phải ba
            val last = minOf(groups.lastIndex, i + MAX_GROUPS - 1)
            val match = (last downTo i).firstNotNullOfOrNull { j -> number(text, groups.subList(i, j + 1))?.let { j to it } }
            if (match == null) { i++; continue }
            found += match.second
            i = match.first + 1
        }
        return found
    }

    /** Vị trí và số gồm đúng các nhóm chữ số [ranges]; null nếu chúng không tạo thành một số trọn vẹn. */
    private fun number(text: String, ranges: List<IntRange>): Pair<Int, ClipEntity>? {
        val end = ranges.last().last + 1
        val gaps = ranges.zipWithNext { a, b -> text.substring(a.last + 1, b.first) }
        var start = ranges.first().first
        val plus = text.getOrNull(start - 1) == '+' && !partOfCode(text.getOrNull(start - 2))
        if (plus) start--
        if (gaps.any { ')' in it } && text.getOrNull(start - 1) == '(') start--
        val value = text.substring(start, end)
        if (value.count { it == '(' } != value.count { it == ')' }) return null
        // Chữ dính ngay sau số phải là đơn vị tiền ("500.000đ", "500k"), không thì số thuộc một mã ("1234ABC")
        val suffix = wordAt(text, end)
        if (partOfCode(text.getOrNull(start - 1)) || (suffix.isNotEmpty() && suffix != THOUSAND && suffix !in CURRENCY)) return null

        val groups = ranges.map { text.substring(it) }
        if (suffix == THOUSAND) {
            // "100-500k" là khoảng giá, không phải một số tiền
            val range = text.getOrNull(start - 1)?.toString() in DASHES && text.getOrNull(start - 2)?.isDigit() == true
            val amount = !plus && !range && !joinsDecimal(text, start - 1) && gaps.none { it in SPACES } &&
                (isThousands(groups, gaps) || (groups.size == 1 && groups[0].length in 2..6 && groups[0][0] != '0'))
            return if (amount) start to ClipEntity(text.substring(start, end + 1), isEmail = false) else null
        }
        val phone = isPhone(groups, gaps, plus)
        // "1234" trong "1234.56" hay "192.168.1.1234" chỉ là một phần của số khác; "0912345678,0987654321" là hai số
        if (!phone && (joinsDecimal(text, start - 1) || joinsDecimal(text, end))) return null
        if (!phone && (plus || !(isPlain(groups) || isThousands(groups, gaps) || isGrouped(groups, gaps) ||
                isAccountOrTaxId(groups, gaps)))) return null
        return start to ClipEntity(value, isEmail = false)
    }

    private fun partOfCode(c: Char?): Boolean = c != null && (c.isLetterOrDigit() || c == '_')

    /** Chữ cái, chữ số hoặc dấu kết hợp (văn bản NFD). */
    private fun endsWord(c: Char?): Boolean = c != null && (c.isLetterOrDigit() || c.category == CharCategory.NON_SPACING_MARK)

    /** Chữ thường của từ bắt đầu ở [at]; đơn vị tiền dài nhất 4 chữ nên đọc 5 là đủ phân biệt. */
    private fun wordAt(text: String, at: Int): String =
        text.substring(at, minOf(text.length, at + 5)).takeWhile { partOfCode(it) }.lowercase()

    private fun joinsDecimal(text: String, at: Int): Boolean {
        val c = text.getOrNull(at)
        return (c == '.' || c == ',') && text.getOrNull(at - 1)?.isDigit() == true && text.getOrNull(at + 1)?.isDigit() == true
    }

    /** Số điện thoại (0…, +84…, 84 …, 1900/1800…) hay số căn cước viết tách nhóm. */
    private fun isPhone(groups: List<String>, gaps: List<String>, plus: Boolean): Boolean {
        if (gaps.any { it !in PHONE_GAPS }) return false
        // "+84 (0)912…": số 0 trong ngoặc chỉ dùng khi gọi trong nước, xét phần còn lại
        if ((plus || groups[0] == "84") && groups.size > 2 && groups[1] == "0" && '(' in gaps[0] && ')' in gaps[1]) {
            return isPhone(groups - groups[1], gaps.drop(1), plus)
        }
        // Nhóm 10 chữ số trở lên đã là số trọn vẹn, không ghép thêm số đứng cạnh
        if (groups.size > 1 && (groups.any { it.length > 9 } || groups.drop(1).any { it.length < 2 })) return false
        val n = groups.sumOf { it.length }
        val first = groups.first()
        return when {
            plus -> n in 9..15
            first[0] == '0' -> (n in 9..11 && !first.startsWith("00")) || (n == 12 && groups.all { it.length >= 3 })
            first == "84" -> n in 11..12
            first.startsWith("1900") || first.startsWith("1800") -> n == 8 || n == 10
            else -> false
        }
    }

    /** Dãy số liền: OTP, số tài khoản, mã đơn… 4 chữ số giống năm thì bỏ. */
    private fun isPlain(groups: List<String>): Boolean {
        val g = groups.singleOrNull() ?: return false
        return g.length in 4..19 && !isYear(g)
    }

    private fun isYear(group: String): Boolean = group.length == 4 && (group.startsWith("19") || group.startsWith("20"))

    /** "1.500.000", "1,500,000" hay "1 500 000" (dấu cách thì từ ba nhóm: "2 500" có thể là hai số). */
    private fun isThousands(groups: List<String>, gaps: List<String>): Boolean =
        gaps.isNotEmpty() && gaps.distinct().singleOrNull().let { it == "." || it == "," || (it in SPACES && groups.size >= 3) } &&
            groups.first().length <= 3 && groups.first()[0] != '0' && groups.drop(1).all { it.length == 3 }

    /** Số thẻ/tài khoản chia nhóm ("9704 1234 5678 9012", "1234 5678") hay OTP "123 456". */
    private fun isGrouped(groups: List<String>, gaps: List<String>): Boolean {
        val gap = gaps.distinct().singleOrNull() ?: return false
        if (gap !in SPACES && gap !in DASHES) return false
        // "1000-2000" là khoảng giá, "2025 2026" là hai năm
        if (groups.size == 2) return groups.all { it.length == 3 } || (gap in SPACES && groups.all { it.length == 4 && !isYear(it) })
        return groups.first()[0] != '0' && groups.sumOf { it.length } <= 19 &&
            groups.dropLast(1).all { it.length in 3..4 } && groups.last().length in 2..4
    }

    /** Tài khoản 13 số bắt đầu bằng 0 ("0011 001 234567") hay mã số thuế chi nhánh ("0101234567-001"). */
    private fun isAccountOrTaxId(groups: List<String>, gaps: List<String>): Boolean {
        val gap = gaps.distinct().singleOrNull() ?: return false
        val sizes = groups.map { it.length }
        if (sizes == listOf(10, 3)) return gap in DASHES && groups[1][0] == '0'
        return (gap in SPACES || gap in DASHES || gap == ".") && groups[0][0] == '0' &&
            (sizes == listOf(4, 3, 6) || (groups[0].startsWith("00") && sizes.sum() == 13 && sizes.all { it >= 3 }))
    }
}
