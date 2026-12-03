package com.telehex.layout

/** Ba lớp của một profile ở dạng thô (chưa dựng [LayoutModel]), để đọc được cả lưới không còn kiểu nào khớp. */
data class RawLayers(
    val letters: List<List<String?>>,
    val swipe: List<List<String>>,
    val symbols: List<List<List<String>>>,
)

/**
 * Bỏ phím ⚙ (mã `#set`) khỏi profile lưu đến 0.8.6: ⚙ và clipboard lên thanh gợi ý vì phím ⚙ trong lưới hay bị chạm
 * nhầm. Làm như bố cục có sẵn mới:
 * - Tổ ong: 123 sang ô ⚙, ⌫ sang ô 123 cũ. Tổ ong 8 cột (đã có ⌫): ô ⌫ cũ thành `:` (vuốt xuống ra `;`). Lớp 123: giá trị ở ô
 *   ⚙ (phím 1/2) sang ô ☺ (7 cột) hay ô ⇧ (8 cột; giá trị cũ của ô ⇧ sang ô `;`).
 * - Truyền thống: bỏ ô ⚙ khỏi hàng cuối, ↵ rộng hai ô ([GridSpec.QWERTY]); ⚙ đã bị kéo khỏi hàng cuối thì đổi chỗ với
 *   phím đầu hàng cuối trước. Giá trị vuốt xuống / 123 của ô bị bỏ sang ô chữ còn trống, hết ô thì bỏ.
 *
 * Giá trị bị phím chức năng che sau đó vẫn do [Profile.reconciled] dời đi như mọi profile.
 */
object LegacySettingsKey {
    const val CODE = "#set"

    /** Hàng cuối 10 ô của lưới truyền thống đến 0.8.6. */
    private val OLD_RECT_SIZES = listOf(listOf(10, 9, 9, 10), listOf(10, 10, 9, 9, 10))

    fun needed(letters: List<List<String?>>): Boolean = letters.any { CODE in it }

    /** Ba lớp đã chuyển; không có ⚙ thì trả nguyên [l]. Lưới không nhận ra thì cũng trả nguyên (sẽ không hợp lệ). */
    fun migrate(l: RawLayers): RawLayers {
        if (!needed(l.letters)) return l
        val sizes = l.letters.map { it.size }
        if (sizes in OLD_RECT_SIZES) return dropRectCell(l)
        if (GridSpec.of(sizes)?.shape == GridSpec.Shape.HEX) return moveHexKeys(l)
        return l
    }

    /**
     * [migrate], nhưng lớp chữ chuyển xong mà vẫn không hợp lệ (dữ liệu hỏng, lưới không nhận ra) thì thay cả ba lớp bằng
     * profile có sẵn cùng kiểu lưới, để không còn ô ⚙ chết trong lưới. Không có ⚙ thì trả nguyên [l].
     */
    fun migrateOrReplace(l: RawLayers): RawLayers {
        if (!needed(l.letters)) return l
        val m = migrate(l)
        if (!needed(m.letters) && runCatching { LayoutModel(m.letters).validate() == null }.getOrDefault(false)) return m
        val sizes = l.letters.map { it.size }
        val spec = when (sizes) {
            OLD_RECT_SIZES[0] -> GridSpec.QWERTY
            OLD_RECT_SIZES[1] -> GridSpec.QWERTY_NUM
            else -> GridSpec.of(sizes)?.takeIf { it.shape == GridSpec.Shape.HEX } ?: GridSpec.HEX7
        }
        val p = Profile.builtInFor(spec)
        return RawLayers(p.letters.rows, p.swipe.rows, p.symbols.map { it.rows })
    }

    /** Lớp khác hình với lớp chữ (dữ liệu hỏng) thì để nguyên: app thay bằng lớp có sẵn như mọi lúc. */
    private fun sameShape(grid: List<List<String>>, letters: List<List<String?>>) = grid.map { it.size } == letters.map { it.size }

    private fun find(rows: List<List<String?>>, code: String): Pair<Int, Int>? {
        for (r in rows.indices) { val c = rows[r].indexOf(code); if (c >= 0) return r to c }
        return null
    }

    private fun moveHexKeys(l: RawLayers): RawLayers {
        val letters = l.letters.map { it.toMutableList() }
        fun set(cell: Pair<Int, Int>, code: String) { letters[cell.first][cell.second] = code }
        val settings = find(letters, CODE)!!
        val numbers = find(letters, KeyCode.NUMBERS)
        val backspace = find(letters, KeyCode.BACKSPACE)
        set(settings, KeyCode.NUMBERS)
        if (numbers != null) set(numbers, KeyCode.BACKSPACE)
        if (backspace != null) set(backspace, ":")
        val swipe = if (backspace == null || !sameShape(l.swipe, l.letters) || l.swipe[backspace.first][backspace.second].isNotEmpty()) l.swipe
        else l.swipe.map { it.toMutableList() }.also { it[backspace.first][backspace.second] = ";" }
        // Phím 1/2 (giá trị ở ô ⚙): 7 cột sang ô ☺, 8 cột sang ô ⇧ (giá trị cũ ở ô ⇧ sang ô `:` vừa có)
        val target = find(letters, KeyCode.SHIFT) ?: find(letters, KeyCode.EMOJI)
        val symbols = l.symbols.map { page ->
            if (!sameShape(page, l.letters)) return@map page
            val g = page.map { it.toMutableList() }
            val moved = g[settings.first][settings.second]
            g[settings.first][settings.second] = ""
            if (moved.isNotEmpty() && target != null) {
                val displaced = g[target.first][target.second]
                g[target.first][target.second] = moved
                if (displaced.isNotEmpty() && backspace != null && g[backspace.first][backspace.second].isEmpty()) {
                    g[backspace.first][backspace.second] = displaced
                }
            }
            g
        }
        return RawLayers(letters, swipe, symbols)
    }

    private fun dropRectCell(l: RawLayers): RawLayers {
        val letters = l.letters.map { it.toMutableList() }
        val last = letters.lastIndex
        var settings = find(letters, CODE)!!
        if (settings.first != last) {
            val first = letters[last].indexOfFirst { it != null }
            letters[settings.first][settings.second] = letters[last][first]
            letters[last][first] = CODE
            settings = last to first
        }
        val c = settings.second
        letters[last].removeAt(c)
        fun drop(grid: List<List<String>>): List<List<String>> {
            if (!sameShape(grid, l.letters)) return grid
            val g = grid.map { it.toMutableList() }
            val value = g[last].removeAt(c)
            if (value.isNotEmpty()) {
                // Ô chữ còn trống (không chiếm ô phím chức năng hay dấu câu đang hiện phím của lớp chữ)
                run place@{
                    for (r in letters.indices) for (cc in letters[r].indices) {
                        val code = letters[r][cc] ?: continue
                        if (KeyLayers.isCharCell(code) && g[r][cc].isEmpty()) { g[r][cc] = value; return@place }
                    }
                }
            }
            return g
        }
        return RawLayers(letters, drop(l.swipe), l.symbols.map(::drop))
    }
}
