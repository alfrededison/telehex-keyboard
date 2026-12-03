package com.telehex.layout

/**
 * Lưới giá trị theo ô, cùng hình với lớp chữ ([GridSpec]); "" = trống. Ký tự vuốt xuống và hai trang lớp 123 gắn
 * theo ô, không theo chữ: đổi chỗ chữ ở lớp chữ không kéo theo hai lớp này.
 */
data class CellGrid(val rows: List<List<String>>) {
    val spec: GridSpec get() = GridSpec.of(rows.map { it.size })!!

    init {
        requireNotNull(GridSpec.of(rows.map { it.size })) { "Lưới không đúng kiểu nào" }
    }

    operator fun get(r: Int, c: Int): String = rows[r][c]

    fun find(v: String): Pair<Int, Int>? {
        for (r in rows.indices) { val c = rows[r].indexOf(v); if (c >= 0) return r to c }
        return null
    }

    fun with(r: Int, c: Int, v: String): CellGrid =
        CellGrid(rows.mapIndexed { rr, row -> if (rr != r) row else row.mapIndexed { cc, x -> if (cc == c) v else x } })

    companion object {
        /** Mỗi ô lấy giá trị theo mã phím đang ở ô đó trong [layout] (cách cũ: lớp đi theo chữ). */
        fun fromCodes(layout: LayoutModel, valueOf: (String) -> String?): CellGrid =
            CellGrid(layout.rows.map { row -> row.map { code -> code?.let(valueOf) ?: "" } })
    }
}

/** Một ô trong một nhóm lưới: vuốt xuống có 1 trang, lớp 123 có 2 trang (page tính từ 0). */
data class GridCell(val page: Int, val r: Int, val c: Int)

object KeyLayers {
    /**
     * Chỗ số 1…0 khi lớp vuốt xuống / 123 còn đi theo chữ: ô của Q W R Y F H U O P L (Q=1 … L=0) trên bố cục mặc định
     * đến 0.7.0. Chỉ dùng để chuyển dữ liệu cũ.
     */
    val DIGIT_CELLS: List<Pair<String, Pair<Int, Int>>> = listOf(
        "1" to (1 to 0), "2" to (0 to 0), "3" to (0 to 1), "4" to (0 to 2), "5" to (1 to 3),
        "6" to (1 to 4), "7" to (0 to 4), "8" to (0 to 5), "9" to (1 to 6), "0" to (2 to 6),
    )

    /** Ô chữ hay ô số (hàng số): luôn hiện giá trị của lớp 123 thay cho phím của lớp chữ. */
    fun isCharCell(code: String): Boolean = KeyCode.isLetter(code) || KeyCode.isDigit(code)

    /**
     * Ô giữ được giá trị của lớp 123: ô chữ, ô số, cùng ô ☺, ⇧ và dấu câu — giá trị ở ☺ ⇧ và dấu câu (nếu có) thay phím
     * của lớp chữ khi hiện lớp 123 (phím 1/2 ở ô ☺ của tổ ong hay ô ⇧, `<` `>` ở trang 2), ô trống thì vẫn là phím của
     * lớp 123 (☺ thành 1234) hay lớp chữ. Các phím chức năng khác và phím cách lấy từ lớp chữ.
     */
    fun symbolUsable(code: String): Boolean =
        isCharCell(code) || code == KeyCode.EMOJI || code == KeyCode.SHIFT || KeyCode.isPunct(code)

    /** [reconcile] lớp 123: giá trị bị che dời sang ô chữ/số trước, chỉ khi hết ô đó mới chiếm ô ☺ / ⇧ / dấu câu trống. */
    fun reconcileSymbols(layout: LayoutModel, pages: List<CellGrid>): List<CellGrid> =
        reconcile(layout, pages, ::symbolUsable, ::isCharCell)

    /** Ô dùng được của lớp vuốt xuống: ô chữ, ô số và `,` `.`. */
    fun swipeUsable(code: String): Boolean = isCharCell(code) || KeyCode.isPunct(code)

    fun swap(pages: List<CellGrid>, a: GridCell, b: GridCell): List<CellGrid> {
        val va = pages[a.page][a.r, a.c]
        val vb = pages[b.page][b.r, b.c]
        val m = pages.toMutableList()
        m[a.page] = m[a.page].with(a.r, a.c, vb)
        m[b.page] = m[b.page].with(b.r, b.c, va)
        return m
    }

    /**
     * Đưa mỗi số về [DIGIT_CELLS] trong [grid] (lớp vuốt xuống hoặc trang 1 lớp 123), đổi chỗ với giá trị đang
     * ở đó nên không giá trị nào mất hay lặp. Bỏ qua số không còn ở đâu (người dùng đã thay bằng ký tự khác:
     * giữ ký tự của họ) và ô có phím chuyển trang. Chỉ dùng để chuyển dữ liệu cũ (lớp đi theo chữ), nơi số luôn ở
     * cùng một lưới.
     */
    fun pinDigits(grid: CellGrid): CellGrid {
        var g = grid
        for ((digit, home) in DIGIT_CELLS) {
            val there = g[home.first, home.second]
            if (there == digit || there == KeyCode.PAGE) continue
            val (r, c) = g.find(digit) ?: continue
            g = g.with(home.first, home.second, digit).with(r, c, there)
        }
        return g
    }

    /**
     * Giá trị nằm dưới ô không dùng được (do kéo phím chức năng ở lớp chữ hoặc chọn profile có phím chức năng
     * ở chỗ khác) chuyển sang ô còn trống mà [target] nhận (mặc định: ô dùng được), theo thứ tự đọc, ưu tiên cùng
     * trang; hết ô như vậy thì sang ô dùng được bất kỳ còn trống. Lớp chữ chỉ đổi chữ với chữ thì không có gì thay đổi.
     */
    fun reconcile(
        layout: LayoutModel,
        pages: List<CellGrid>,
        usable: (String) -> Boolean,
        target: (String) -> Boolean = usable,
    ): List<CellGrid> {
        fun ok(r: Int, c: Int) = layout[r, c]?.let(usable) ?: false
        fun free(r: Int, c: Int) = layout[r, c]?.let(target) ?: false
        val m = pages.map { g -> g.rows.map { it.toMutableList() } }
        val hidden = ArrayList<Pair<Int, String>>()
        require(pages.all { it.spec == layout.spec }) { "Lớp khác kiểu lưới với lớp chữ" }
        for (p in m.indices) for (r in m[p].indices) for (c in m[p][r].indices)
            if (!ok(r, c) && m[p][r][c].isNotEmpty()) { hidden += p to m[p][r][c]; m[p][r][c] = "" }
        for ((p0, v) in hidden) {
            run place@{
                for (accepts in listOf(::free, ::ok)) for (p in listOf(p0) + m.indices.filter { it != p0 })
                    for (r in m[p].indices) for (c in m[p][r].indices)
                        if (accepts(r, c) && m[p][r][c].isEmpty()) { m[p][r][c] = v; return@place }
            }
        }
        return m.map { CellGrid(it) }
    }

    /** Ký tự vuốt xuống mặc định theo phím (dữ liệu cũ cũng lưu theo phím): số dưới Q…P như phím giữ của Gboard. */
    val DEFAULT_SWIPE_BY_CODE: Map<String, String> = mapOf(
        "q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5", "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0",
        "a" to "😄", "s" to "😂", "d" to "😍", "f" to "👍", "g" to "🙏", "h" to "❤️", "j" to "😭", "k" to "🔥", "l" to "🎉",
        "z" to "@", "x" to "#", "c" to "&", "v" to "-", "b" to "/", "n" to "(", "m" to ")",
        "," to "?", "." to "!",
    )

    /** Lớp vuốt xuống mặc định: theo phím trên bố cục mặc định (số 1…0 dưới Q…P). */
    val DEFAULT_SWIPE: CellGrid = CellGrid.fromCodes(LayoutModel.DEFAULT) { DEFAULT_SWIPE_BY_CODE[it] }

    /** Lớp vuốt xuống của bố cục truyền thống: số 1…0 dưới hàng Q…P như phím giữ của Gboard. */
    val QWERTY_SWIPE: CellGrid = CellGrid.fromCodes(LayoutModel.QWERTY) { DEFAULT_SWIPE_BY_CODE[it] }

    /**
     * Ký tự vuốt xuống của bố cục có hàng số: đã có hàng số nên hàng 1…0 cho ký tự Shift+số như bàn phím máy tính,
     * hàng Q…P cho ngoặc và ký hiệu như Gboard khi bật hàng số (`+` `=` thay `%` `^` đã có ở hàng số), hàng Z…M cho dấu
     * câu thay cho `@ # & ( )` đã có ở hàng số. Hàng giữa và `,` `.` như mặc định ([QWERTY_NUM_SWIPE] đổi `.`).
     */
    val QWERTY_NUM_SWIPE_BY_CODE: Map<String, String> = DEFAULT_SWIPE_BY_CODE + mapOf(
        "1" to "!", "2" to "@", "3" to "#", "4" to "$", "5" to "%", "6" to "^", "7" to "&", "8" to "*", "9" to "(", "0" to ")",
        "q" to "+", "w" to "=", "e" to "~", "r" to "|", "t" to "[", "y" to "]", "u" to "<", "i" to ">", "o" to "{", "p" to "}",
        "z" to "-", "x" to "_", "c" to "/", "v" to ":", "b" to ";", "n" to "'", "m" to "\"",
    )

    /**
     * Lớp vuốt xuống của bố cục tổ ong có hàng số: chữ như truyền thống có hàng số ([QWERTY_NUM_SWIPE_BY_CODE]), hàng số
     * để trống vì lục giác nhỏ không đủ chỗ cho ký tự phụ (`! @ # …` có ở lớp 123).
     */
    val HEX7_NUM_SWIPE: CellGrid =
        CellGrid.fromCodes(LayoutModel.HEX7_NUM) { if (KeyCode.isDigit(it)) null else QWERTY_NUM_SWIPE_BY_CODE[it] }

    /**
     * Lớp vuốt xuống của bố cục truyền thống có hàng số ([QWERTY_NUM_SWIPE_BY_CODE]): `!` ở số 1 như bàn phím máy tính
     * nên `.` ra `` ` `` (lớp vuốt xuống chưa có). Tổ ong có hàng số để trống hàng số nên `.` vẫn ra `!`.
     */
    val QWERTY_NUM_SWIPE: CellGrid =
        CellGrid.fromCodes(LayoutModel.QWERTY_NUM) { (QWERTY_NUM_SWIPE_BY_CODE + ("." to "`"))[it] }

    /**
     * Vuốt xuống của tổ ong 8 cột theo mã phím: chữ như mặc định, `'` ra `"`, `:` ra `;`. `,` `.` để trống vì `?` `!`
     * đã là phím riêng; `?` `!` cũng trống.
     */
    private val HEX8_SWIPE_BY_CODE = DEFAULT_SWIPE_BY_CODE - "," - "." + ("'" to "\"") + (":" to ";")

    /** Lớp vuốt xuống của tổ ong 8 cột ([HEX8_SWIPE_BY_CODE]). */
    val HEX8_SWIPE: CellGrid = CellGrid.fromCodes(LayoutModel.HEX8) { HEX8_SWIPE_BY_CODE[it] }

    /**
     * Lớp vuốt xuống của tổ ong 8 cột có hàng số: hàng số để trống (như tổ ong có hàng số), Q…P ra ngoặc và ký hiệu như
     * truyền thống có hàng số vì 1…0 đã có ở hàng số; Z…M, hàng giữa, `,` `.` `'` như [HEX8_SWIPE] (`@ # & ( )` không có
     * ở hàng số).
     */
    val HEX8_NUM_SWIPE: CellGrid = CellGrid.fromCodes(LayoutModel.HEX8_NUM) { code ->
        if (KeyCode.isDigit(code)) null
        else if (code in "qwertyuiop".map { "$it" }) QWERTY_NUM_SWIPE_BY_CODE[code]
        else HEX8_SWIPE_BY_CODE[code]
    }

    fun defaultSwipe(spec: GridSpec): CellGrid = when (spec) {
        GridSpec.HEX7 -> DEFAULT_SWIPE
        GridSpec.HEX7_NUM -> HEX7_NUM_SWIPE
        GridSpec.HEX8 -> HEX8_SWIPE
        GridSpec.HEX8_NUM -> HEX8_NUM_SWIPE
        GridSpec.QWERTY -> QWERTY_SWIPE
        GridSpec.QWERTY_NUM -> QWERTY_NUM_SWIPE
    }
}
