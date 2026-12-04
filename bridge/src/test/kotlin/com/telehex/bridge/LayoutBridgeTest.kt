package com.telehex.bridge

import com.telehex.layout.GridSpec
import com.telehex.layout.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutBridgeTest {
    private val presets = LayoutBridge.presets()

    @Test
    fun presetsKeepTheStoredIosIdsAndCodes() {
        assertEquals(
            listOf("builtin.default", "builtin.qwerty", "builtin.qwertyNum", "builtin.hexNum", "builtin.hex8", "builtin.hex8Num"),
            presets.map { it.id },
        )
        val hex = presets[0]
        assertEquals(listOf("q", "e", "t", "y", "u", "o", "#backspace", "#symbols"), hex.letters.take(8))
        assertFalse(presets.any { "#settings" in it.letters })
        assertEquals(listOf("#emoji", ",", " ", "", "", ".", "\n"), hex.letters.takeLast(7))
        assertTrue(presets[1].letters.contains("#backspace"))
        assertEquals(35, hex.swipe.size)
        assertEquals(listOf(35, 35), hex.symbols.map { it.size })
    }

    @Test
    fun everyPresetIsValidAndReconcilesToItself() {
        for (p in presets) {
            assertTrue(p.name, LayoutBridge.validLetters(p.letters))
            val layers = LayoutBridge.reconcile(p.letters, p.swipe, p.symbols)!!
            assertEquals(p.swipe, layers.swipe)
            assertEquals(p.symbols, layers.symbols)
        }
    }

    @Test
    fun validationRejectsBrokenLayouts() {
        val hex = presets[0].letters
        assertFalse(LayoutBridge.validLetters(hex.dropLast(1)))
        // Phím cách bị tách đôi
        val split = hex.toMutableList().apply { val i = indexOf(","); this[i] = ""; this[indexOf(" ") + 1] = "," }
        assertFalse(LayoutBridge.validLetters(split))
        // Ô "" đứng trước ô phím cách: iOS sẽ vẽ phím cách lệch đè phím bên cạnh
        val space = hex.indexOf(" ")
        val shifted = hex.toMutableList().apply { this[space - 1] = ""; this[space] = " "; this[space + 1] = ","; this[space + 2] = "" }
        assertFalse(LayoutBridge.validLetters(hex.toMutableList().apply { this[space] = ""; this[space + 1] = " " }))
        assertFalse(LayoutBridge.validLetters(shifted))
        // Mã kiểu Android trong dữ liệu iOS: phím sẽ không làm gì
        assertFalse(LayoutBridge.validLetters(hex.map { if (it == "#symbols") "#123" else it }))
        // Thiếu ⌫ so với bộ phím của Truyền thống
        assertFalse(LayoutBridge.validLetters(presets[1].letters.map { if (it == "#backspace") "x" else it }))
    }

    @Test
    fun reconcileMovesSymbolsOffFunctionKeys() {
        val p = presets[0]
        val numbers = p.letters.indexOf("#symbols")
        val emoji = p.letters.indexOf("#emoji")
        val swapped = p.letters.toMutableList().apply { this[numbers] = "#emoji"; this[emoji] = "#symbols" }
        val layers = LayoutBridge.reconcile(swapped, p.swipe, p.symbols)!!
        // Phím 1/2 (ở ô ☺) không nằm dưới 123 vừa dời tới mà sang ô còn dùng được
        assertEquals("", layers.symbols[0][emoji])
        assertTrue(layers.symbols[0].contains("#page"))
    }

    @Test
    fun oldProfilesWithTheSettingsKeyMigrateLikeAndroid() {
        // "Mặc định" đến 0.8.6: ⚙ đầu hàng W, 123 cuối hàng Q, phím 1/2 ở ô ⚙
        val hex = presets[0]
        val oldLetters = hex.letters.toMutableList().apply { this[6] = "#symbols"; this[7] = "#settings" }
        val oldSymbols = hex.symbols.map { it.toMutableList().apply { this[7] = "#page"; this[28] = "" } }
        val m = LayoutBridge.migrate(oldLetters, hex.swipe, oldSymbols)!!
        assertEquals(hex.letters, m.letters)
        assertEquals(hex.swipe, m.swipe)
        assertEquals(hex.symbols, m.symbols)
        // Truyền thống: hàng cuối 10 ô (123 ☺ ⚙ …) thành 9 ô
        val qwerty = presets[1]
        val bottom = qwerty.letters.size - 9
        val old = qwerty.letters.take(bottom) + listOf("#symbols", "#emoji", "#settings", " ", "", "", "", ",", ".", "\n")
        val q = LayoutBridge.migrate(old, List(old.size) { "" }, List(2) { List(old.size) { "" } })!!
        assertEquals(qwerty.letters, q.letters)
        assertEquals(qwerty.letters.size, q.swipe.size)
        assertTrue(LayoutBridge.validLetters(q.letters))
        // Không có ⚙ thì không cần chuyển
        assertEquals(null, LayoutBridge.migrate(hex.letters, hex.swipe, hex.symbols))
        // Lớp vuốt xuống / 123 khác số ô: lớp chữ vẫn chuyển, hai lớp kia thành lớp có sẵn
        val short = LayoutBridge.migrate(oldLetters, hex.swipe.drop(1), listOf(hex.symbols[0]))!!
        assertEquals(hex.letters, short.letters)
        assertEquals(hex.swipe, short.swipe)
        assertEquals(hex.symbols, short.symbols)
        // Lớp chữ hỏng (hai ⚙) hay lưới không nhận ra: profile có sẵn, không còn ô ⚙ chết
        val broken = oldLetters.toMutableList().apply { this[14] = "#settings" }
        assertEquals(hex.letters, LayoutBridge.migrate(broken, hex.swipe, hex.symbols)!!.letters)
        val unknown = LayoutBridge.migrate(listOf("#settings", "a"), emptyList(), emptyList())!!
        assertEquals(hex.letters, unknown.letters)
        assertEquals(hex.symbols, unknown.symbols)
    }

    @Test
    fun neighboursFollowTheRealGrid() {
        // Truyền thống: Q kề W và A (không phải lưới 7 cột cắt sai)
        assertEquals(setOf('w', 'a'), LayoutBridge.neighbors(presets[1].letters).getValue("q").toSet())
        // Tổ ong: như Android
        val android = Profile.DEFAULT.letters.letterNeighbors()
        assertEquals(android.map { (k, v) -> "$k" to v.joinToString("") }.toMap(), LayoutBridge.neighbors(presets[0].letters))
    }

    @Test
    fun gridMetricsMatchTheGeometry() {
        val grids = LayoutBridge.grids().associateBy { it.name }
        val hex7 = grids.getValue("HEX7")
        assertEquals(8 / Math.sqrt(3.0), hex7.hexHeight, 1e-4)
        val expected = listOf(0.0, 0.75, 1.5, 2.25, 3.0).map { it * 2 / Math.sqrt(3.0) }
        expected.forEachIndexed { r, top -> assertEquals(top, hex7.hexRowTops[r], 1e-4) }
        assertEquals(GridSpec.entries.size, grids.size)
        assertTrue(grids.getValue("QWERTY").isHex.not())
        assertEquals(4, grids.getValue("QWERTY_NUM").spaceCells)
        // ↵ rộng hai ô ở hàng cuối truyền thống
        assertEquals(listOf(1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 2.0), grids.getValue("QWERTY").cellWidths.last())
        assertEquals(List(7) { 1.0 }, hex7.cellWidths.last())
    }

    @Test
    fun landscapeMetrics() {
        val q = LayoutBridge.grids().first { it.name == "QWERTY" }
        // q w e r t | y u i o p; ⇧ z x c v | b n m ⌫
        assertEquals(List(5) { false } + List(5) { true }, q.rightHalf[0])
        assertEquals(List(5) { false } + List(4) { true }, q.rightHalf[2])
        assertTrue(LayoutBridge.landscapeAllows("QWERTY_NUM"))
        assertFalse(LayoutBridge.landscapeAllows("HEX7"))
        assertEquals(42.5, LayoutBridge.landscapeRowPitch(411.0, 56.0, 4), 0.1)
    }

    @Test
    fun codePredicatesUseIosCodes() {
        assertTrue(LayoutBridge.symbolUsable("#emoji"))
        assertFalse(LayoutBridge.symbolUsable("#settings"))
        assertTrue(LayoutBridge.isPunct(":") && LayoutBridge.isPunct(";"))
        assertFalse(LayoutBridge.symbolUsable("#symbols"))
        assertFalse(LayoutBridge.swipeUsable(" "))
        assertTrue(LayoutBridge.swipeUsable("?"))
        assertTrue(LayoutBridge.isPunct("'"))
    }
}
