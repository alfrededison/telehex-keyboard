package com.telehex.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeTest {
    private val q = LayoutModel.QWERTY

    /** Máy 914 × 411dp xoay ngang, mật độ 1 cho dễ đọc. */
    private fun split(spec: GridSpec = GridSpec.QWERTY, width: Float = 914f, bridged: Set<Int> = setOf(spec.spaceRow)) =
        RectGeometry(width, 2f, 6f, 3f, 42f, spec = spec, split = SplitSpec(Landscape.MAX_SPLIT_KEY, bridged))

    private fun cellOf(code: String): Pair<Int, Int> {
        for ((r, row) in q.rows.withIndex()) row.indexOf(code).takeIf { it >= 0 }?.let { return r to it }
        error(code)
    }

    @Test
    fun onlyRectangularProfilesAreOffered() {
        val mine = Profile.QWERTY.named("Của tôi")
        val hexMine = Profile.DEFAULT.named("Tổ ong của tôi")
        val names = Landscape.options(listOf(hexMine, mine)).map { it.name }
        assertEquals(listOf("Truyền thống", "Có hàng số", "Của tôi"), names)
        assertEquals("Của tôi", Landscape.resolve("Của tôi", listOf(mine)).name)
        // Không còn, hay là tổ ong: về Truyền thống
        assertEquals("Truyền thống", Landscape.resolve("Đã xoá", listOf(mine)).name)
        assertEquals("Truyền thống", Landscape.resolve("Tổ ong của tôi", listOf(hexMine)).name)
        assertEquals("Truyền thống", Landscape.resolve(null, emptyList()).name)
    }

    @Test
    fun rowPitchKeepsTheKeyboardAroundHalfTheScreen() {
        // 411dp: 0,55 · 411 − (44 + 12) = 170 → 4 hàng 42,5dp
        assertEquals(42.5f, Landscape.rowPitch(411f, 56f, 4), 0.1f)
        // Có hàng số: 34dp; máy thấp hơn thì giữ sàn 34dp
        assertEquals(34f, Landscape.rowPitch(411f, 56f, 5), 0.1f)
        assertEquals(34f, Landscape.rowPitch(360f, 56f, 5), 0.01f)
        // Máy tính bảng ngang: trần 48dp
        assertEquals(48f, Landscape.rowPitch(800f, 56f, 4), 0.01f)
        // Đơn vị pixel
        assertEquals(42.5f * 2.625f, Landscape.rowPitch(411f * 2.625f, 56f * 2.625f, 4, 2.625f), 0.5f)
    }

    @Test
    fun halvesFollowTheMiddleOfTheGrid() {
        val spec = GridSpec.QWERTY
        fun right(code: String) = cellOf(code).let { (r, c) -> Landscape.rightHalf(spec, r, c) }
        for (k in "qwertasdfgzxcv") assertFalse("$k", right("$k"))
        for (k in "yuiophjklbnm") assertTrue("$k", right("$k"))
        assertFalse(right(KeyCode.SHIFT)); assertTrue(right(KeyCode.BACKSPACE))
        val num = GridSpec.QWERTY_NUM
        assertEquals(listOf(false, false, false, false, false, true, true, true, true, true), (0 until 10).map { Landscape.rightHalf(num, 0, it) })
    }

    @Test
    fun spaceBarIsTheOnlyKeyAcrossTheGap() {
        val keys = q.rows.flatMapIndexed { r, row -> row.indices.filter { row[it] != null }.map { listOf(r to it) } } +
            listOf(q.rows[3].indices.filter { q.rows[3][it] == null }.map { 3 to it })
        assertEquals(setOf(3), Landscape.bridgedRows(GridSpec.QWERTY, keys))
    }

    @Test
    fun splitPushesTheRightHalfToTheEdge() {
        val g = split()
        assertEquals(56f, g.w, 0.01f)
        // 910 − 10 · 56 = 350dp trống ở giữa
        assertEquals(350f, g.splitGap, 0.01f)
        val (tr, tc) = cellOf("t"); val (yr, yc) = cellOf("y")
        assertEquals(350f + 56f, g.centerX(yr, yc) - g.centerX(tr, tc), 0.01f)
        // P sát mép phải
        val (pr, pc) = cellOf("p")
        assertEquals(914f - 2f - 28f, g.centerX(pr, pc), 0.01f)
        // Bước hàng theo trần ngang, không theo 1,44 · 56
        assertEquals(42f * 4, g.gridHeight, 0.01f)
    }

    @Test
    fun spaceBarSpansTheGap() {
        val g = split()
        val cells = q.rows[3].indices.filter { q.rows[3][it] == null }
        val shape = g.keyShape(3, cells.first(), cells.size) as KeyShape.RoundRect
        assertTrue(shape.left < g.pad + 5 * g.w)
        assertTrue(shape.right > g.pad + 5 * g.w + g.splitGap)
        // Chạm giữa khoảng trống ở hàng phím cách: vẫn là phím cách
        val mid = g.pad + 5 * g.w + g.splitGap / 2
        val hit = g.cellAt(mid, g.centerY(3))!!
        assertEquals(3, hit.first); assertTrue(hit.second in cells)
    }

    @Test
    fun tapsInTheGapAwayFromKeysAreIgnored() {
        val g = split()
        val mid = g.pad + 5 * g.w + g.splitGap / 2
        assertEquals(null, g.cellAt(mid, g.centerY(0)))
        // Sát mép T (trong nửa ô) vẫn là T
        val (tr, tc) = cellOf("t")
        assertEquals(tr to tc, g.cellAt(g.centerX(tr, tc) + g.w * 0.8f, g.centerY(0)))
    }

    @Test
    fun narrowScreensDoNotSplit() {
        val g = split(width = 600f)
        assertEquals(0f, g.splitGap, 0.01f)
        assertEquals(59.6f, g.w, 0.01f)
        // Không chia đôi thì như lưới thường
        val plain = RectGeometry(914f, 2f, 6f, 3f, 42f)
        assertEquals(91f, plain.w, 0.01f)
        assertEquals(0f, plain.splitGap, 0.01f)
    }
}
