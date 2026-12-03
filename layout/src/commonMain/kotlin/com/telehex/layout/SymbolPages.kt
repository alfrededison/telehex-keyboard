package com.telehex.layout

/**
 * Lớp 123: hai trang [CellGrid] gắn theo ô, sắp xếp riêng ở màn Sắp xếp phím. Phím chức năng và ô phím cách lấy
 * từ lớp chữ nên chuyển trang không làm phím 123 nhảy chỗ. Ô ☺, ⇧ và dấu câu giữ được giá trị của trang
 * ([KeyLayers.symbolUsable]): có giá trị thì thay phím, trống thì ☺ thành phím 1234 (dialpad, như Gboard) và ⇧, dấu
 * câu giữ phím của lớp chữ. Phím chuyển trang là một giá trị của lưới: ô ☺ ở tổ ong 7 cột, ô ⇧ ở các bố cục có ⇧ (đến
 * 0.8.6 ở ô ⚙ của tổ ong; dữ liệu trước 0.7.1 ở ô chữ Z).
 */
object SymbolPages {
    private const val P = KeyCode.PAGE

    /**
     * Mặc định theo hai trang ký hiệu của Gboard, xếp trên bố cục [LayoutModel.DEFAULT]: số ở hai hàng trên,
     * `@ # $ _ & - +` ở hàng chữ giữa, `* " ' : / ! ?` ở hàng Z…M; phím 1/2 ở ô ☺ (lưới không còn ô trống nào khác, nên
     * tổ ong 7 cột không có phím 1234 ở lớp 123); trang 2 có `<` `>` thay `,` `.`. Lưới có 26 ô cho 27 ký tự trang 1 của
     * Gboard nên `;` sang trang 2 (bỏ ™, ∆; ₫ thay ¢, § thay ¶).
     */
    val DEFAULT: List<CellGrid> = listOf(
        CellGrid(
            listOf(
                listOf("1", "3", "5", "7", "9", "0", ""),
                listOf("", "2", "4", "6", "8", "(", ")"),
                listOf("@", "#", "$", "_", "&", "-", "+"),
                listOf("*", "\"", "'", ":", "/", "!", "?"),
                listOf(P, "", "", "", "", "", ""),
            )
        ),
        CellGrid(
            listOf(
                listOf("~", "|", "√", "÷", "§", "\\", ""),
                listOf("", "`", "•", "π", "×", "{", "}"),
                listOf("£", "₫", "€", "¥", "^", "°", "="),
                listOf("%", "©", "®", ";", "✓", "[", "]"),
                listOf(P, "<", "", "", "", ">", ""),
            )
        ),
    )

    /**
     * Hai trang của bố cục tổ ong có hàng số: cùng bộ ký tự với [QWERTY_NUM] (hàng số vẫn là số ở trang 1), 26 ô chữ
     * xếp theo thứ tự đọc, phím 1/2 ở ô ☺ như [DEFAULT].
     */
    val HEX7_NUM: List<CellGrid> = listOf(
        CellGrid(
            listOf(
                "1 2 3 4 5 6 7 8 9 0".split(' '),
                "@ # \$ _ & -".split(' ') + listOf(""),
                listOf("") + "+ ( ) / = %".split(' '),
                "* \" ' : ; ! ?".split(' '),
                "\\ < > [ ] { }".split(' '),
                listOf(P) + List(6) { "" },
            )
        ),
        CellGrid(
            listOf(
                "~ ` | • √ π ÷ × § ∆".split(' '),
                "£ ₫ € ¥ ¢ ^".split(' ') + listOf(""),
                listOf("") + "° © ® ™ ✓ …".split(' '),
                "« » ± ≤ ≥ ≠ ∞".split(' '),
                "¡ ¿ ² ³ ½ ‰ ¶".split(' '),
                listOf(P) + List(6) { "" },
            )
        ),
    )

    /**
     * Hai trang của tổ ong 8 cột: ô chữ hàng Q, W, A cùng ký tự với [DEFAULT]; hàng Z dịch phải theo chữ. Phím 1/2 ở ô ⇧
     * như bố cục truyền thống. Thêm chỗ nên `;` `%` `=` về trang 1 (ô `'`, `!`, `:`) và `…` ở ô `?` (trang 1 đã có `?` ở ô
     * M, ô trống sẽ hiện `?` lần nữa); trang 2 thêm ™ ∆ ¢ ¶ « ». Ô `,` `.` trang 1 và ô `?` trang 2 giữ dấu của lớp chữ.
     */
    val HEX8: List<CellGrid> = listOf(
        CellGrid(
            listOf(
                listOf("1", "3", "5", "7", "9", "0", ";", ""),
                listOf("", "2", "4", "6", "8", "(", ")", "%"),
                listOf("@", "#", "$", "_", "&", "-", "+", "="),
                listOf(P, "*", "\"", "'", ":", "/", "!", "?"),
                listOf("", "", "", "", "", "", "…", ""),
            )
        ),
        CellGrid(
            listOf(
                listOf("~", "|", "√", "÷", "§", "\\", "™", ""),
                listOf("", "`", "•", "π", "×", "{", "}", "∆"),
                listOf("£", "₫", "€", "¥", "^", "°", "¢", "¶"),
                listOf(P, "©", "®", "✓", "[", "]", "«", "»"),
                listOf("", "<", "", "", "", ">", "", ""),
            )
        ),
    )

    /**
     * Hai trang của tổ ong 8 cột có hàng số: hàng số vẫn là số ở trang 1, phím 1/2 ở ô ⇧. Bộ ký tự như [QWERTY_NUM] nhưng
     * ô `'` `:` `?` để trống (hiện dấu của lớp chữ), nên `~ ^ | …` từ trang 2 lên trang 1 và trang 2 thêm `≈ ← → ↑ ↓` cho
     * đủ ô; `;` thay `:` (đã ở ô `:`) và `!` ở trang 1 vì ô `!` mang `|`.
     */
    val HEX8_NUM: List<CellGrid> = listOf(
        CellGrid(
            listOf(
                "1 2 3 4 5 6 7 8 9 0".split(' '),
                "@ # \$ _ & -".split(' ') + listOf("", ""),
                listOf("") + "+ ( ) / = % |".split(' '),
                "* \" ; ! \\ ~ ^".split(' ') + listOf(""),
                listOf(P) + "< > [ ] { } …".split(' '),
                List(8) { "" },
            )
        ),
        CellGrid(
            listOf(
                "` • √ π ÷ × § ∆ £ ₫".split(' '),
                "€ ¥ ¢ ° © ®".split(' ') + listOf("", ""),
                listOf("") + "™ ✓ « » ± ≤ ½".split(' '),
                "≥ ≠ ∞ ¡ ¿ ² ³".split(' ') + listOf(""),
                listOf(P) + "‰ ¶ ≈ ← → ↑ ↓".split(' '),
                List(8) { "" },
            )
        ),
    )

    /**
     * Hai trang của bố cục truyền thống: số 1…0 ở hàng trên, phím 1/2 ở ô ⇧ (☺ thành 1234). Hàng giữa có 9 ô nên `;`
     * sang trang 2 (như [DEFAULT]); dấu phẩy giữ chỗ cạnh phím cách. Trang 2 có `<` `>` ở ô `,` `.` (₫ thay ¢, `\` `;` thay
     * ∆ ™; đến 0.8.6 `/` và `\` ở ô ⚙).
     */
    val QWERTY: List<CellGrid> = listOf(
        CellGrid(
            listOf(
                "1 2 3 4 5 6 7 8 9 0".split(' '),
                "@ # \$ _ & - + ( )".split(' '),
                listOf(P) + "* \" ' : / ! ?".split(' ') + listOf(""),
                List(9) { "" },
            )
        ),
        CellGrid(
            listOf(
                "~ ` | • √ π ÷ × § \\".split(' '),
                "£ ₫ € ¥ ^ ° = { }".split(' '),
                listOf(P) + "% © ® ; ✓ [ ]".split(' ') + listOf(""),
                listOf("", "", "", "", "", "", "<", ">", ""),
            )
        ),
    )

    /**
     * Hai trang của bố cục có hàng số: thêm một hàng nên đủ chỗ cho cả `/` `=` `%` và ngoặc ở trang 1.
     * Hàng số vẫn là số ở trang 1 (như Gboard), trang 2 thêm ký hiệu toán và chỉ số trên.
     */
    val QWERTY_NUM: List<CellGrid> = listOf(
        CellGrid(
            listOf(
                "1 2 3 4 5 6 7 8 9 0".split(' '),
                "@ # \$ _ & - + ( ) /".split(' '),
                "* \" ' : ; ! ? = %".split(' '),
                listOf(P) + "\\ < > [ ] { }".split(' ') + listOf(""),
                List(9) { "" },
            )
        ),
        CellGrid(
            listOf(
                "~ ` | • √ π ÷ × § ∆".split(' '),
                "£ ₫ € ¥ ¢ ^ ° © ® ™".split(' '),
                "✓ … « » ± ≤ ≥ ≠ ∞".split(' '),
                listOf(P) + "¡ ¿ ² ³ ½ ‰ ¶".split(' ') + listOf(""),
                List(9) { "" },
            )
        ),
    )

    /** Hai trang có sẵn của kiểu lưới [spec]. */
    fun defaultFor(spec: GridSpec): List<CellGrid> = when (spec) {
        GridSpec.HEX7 -> DEFAULT
        GridSpec.HEX7_NUM -> HEX7_NUM
        GridSpec.HEX8 -> HEX8
        GridSpec.HEX8_NUM -> HEX8_NUM
        GridSpec.QWERTY -> QWERTY
        GridSpec.QWERTY_NUM -> QWERTY_NUM
    }

    private val PAGE1_OF_LETTER: Map<String, String> = mapOf(
        "q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5",
        "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0",
        "h" to "-",
        "a" to "@", "s" to "#", "d" to "$", "f" to "%", "g" to "&", "j" to "+",
        "z" to KeyCode.PAGE, "c" to "(", "b" to ")", "n" to "=", "m" to "/", "k" to "!",
        "x" to "*", "v" to "?", "l" to ":",
    )

    private val PAGE2_OF_LETTER: Map<String, String> = mapOf(
        "w" to "~", "r" to "`", "y" to "|", "o" to "^", "p" to "°",
        "q" to "[", "e" to "]", "t" to "{", "u" to "}", "i" to "<", "h" to ">",
        "a" to "_", "s" to "\"", "d" to "'", "f" to ";", "g" to "\\", "j" to "•",
        "z" to KeyCode.PAGE, "c" to "£", "b" to "¥", "n" to "₫", "m" to "×", "k" to "÷",
        "x" to "€", "v" to "…", "l" to "©",
    )

    /** Cách cũ: mỗi ký tự đi theo chữ của nó trên [layout]. Chỉ dùng để chuyển dữ liệu cũ. */
    fun fromLetters(layout: LayoutModel): List<CellGrid> = listOf(PAGE1_OF_LETTER, PAGE2_OF_LETTER).map { ofLetter ->
        CellGrid.fromCodes(layout) { code -> if (KeyCode.isLetter(code)) ofLetter[code] else null }
    }

    /** Ghép một trang với phím chức năng, dấu câu và phím cách (`null`) của lớp chữ; ☺ trống thành 1234. */
    fun render(layout: LayoutModel, page: CellGrid): List<List<String?>> =
        layout.rows.mapIndexed { r, row ->
            row.mapIndexed { c, code ->
                when {
                    code == null -> null
                    code == KeyCode.EMOJI -> page[r, c].ifEmpty { KeyCode.DIAL }
                    code == KeyCode.SHIFT || KeyCode.isPunct(code) -> page[r, c].ifEmpty { code }
                    KeyCode.isFunction(code) -> code
                    else -> page[r, c]
                }
            }
        }
}
