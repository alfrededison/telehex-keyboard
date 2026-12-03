package com.telehex.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Profile lưu đến 0.8.6 còn phím ⚙ trong lưới. */
class LegacySettingsKeyTest {
    private val set = LegacySettingsKey.CODE
    private val p = KeyCode.PAGE

    private fun row(s: String) = s.split(' ')
    private fun raw(profile: Profile) = RawLayers(profile.letters.rows, profile.swipe.rows, profile.symbols.map { it.rows })
    private fun profile(l: RawLayers) =
        Profile("x", LayoutModel(l.letters), CellGrid(l.swipe), l.symbols.map(::CellGrid))

    /** Ba lớp của "Mặc định" đến 0.8.6: ⚙ đầu hàng W, 123 cuối hàng Q, phím 1/2 ở ô ⚙. */
    private val oldDefault = RawLayers(
        listOf(
            listOf("q", "e", "t", "y", "u", "o", KeyCode.NUMBERS),
            listOf(set, "w", "r", "g", "h", "i", "p"),
        ) + LayoutModel.DEFAULT.rows.drop(2),
        KeyLayers.DEFAULT_SWIPE.rows,
        SymbolPages.DEFAULT.map { g -> g.rows.mapIndexed { r, cells -> if (r == 1) listOf(p) + cells.drop(1) else if (r == 4) listOf("") + cells.drop(1) else cells } },
    )

    @Test
    fun oldDefaultBecomesTheNewDefault() {
        val m = LegacySettingsKey.migrate(oldDefault)
        assertTrue(Profile.DEFAULT.sameLayers(profile(m)))
    }

    @Test
    fun oldHex8BecomesTheNewHex8() {
        val old = RawLayers(
            listOf(
                row("q e t y u o '") + KeyCode.NUMBERS,
                listOf(set) + row("w r g h i p !"),
                row("a s d f j k l") + KeyCode.BACKSPACE,
            ) + LayoutModel.HEX8.rows.drop(3),
            KeyLayers.HEX8_SWIPE.rows,
            listOf(
                listOf(row("1 3 5 7 9 0 ;") + "", listOf(p) + row("2 4 6 8 ( ) %"), row("@ # $ _ & - +") + "", row("= * \" ' : / ! ?"), List(6) { "" } + "…" + ""),
                listOf(row("~ | √ ÷ § \\ ™") + "", listOf(p) + row("` • π × { } ∆"), row("£ ₫ € ¥ ^ ° ¢") + "", row("¶ © ® ✓ [ ] « »"), listOf("", "<", "", "", "", ">", "", "")),
            ),
        )
        assertTrue(Profile.HEX8.sameLayers(profile(LegacySettingsKey.migrate(old))))
    }

    @Test
    fun oldQwertyDropsTheSettingsCell() {
        val oldBottom = listOf(KeyCode.NUMBERS, KeyCode.EMOJI, set, null, null, null, null, ",", ".", KeyCode.ENTER)
        val old = RawLayers(
            LayoutModel.QWERTY.rows.take(3) + listOf(oldBottom),
            KeyLayers.QWERTY_SWIPE.rows.take(3) + listOf(listOf("", "", "", "", "", "", "", "?", "!", "")),
            SymbolPages.QWERTY.map { g -> g.rows.take(3) + listOf(listOf("", "", "/") + List(7) { "" }) },
        )
        val m = LegacySettingsKey.migrate(old)
        val migrated = profile(m)
        assertEquals(GridSpec.QWERTY, migrated.spec)
        assertEquals(LayoutModel.QWERTY.rows, m.letters)
        assertEquals(KeyLayers.QWERTY_SWIPE, migrated.swipe)
        // `/` ở ô ⚙ không còn ô chữ trống nào để sang: bỏ, không chiếm ô `,` `.`
        assertEquals(List(9) { "" }, m.symbols[0].last())
        assertTrue(migrated.sameLayers(migrated.reconciled()))
    }

    @Test
    fun settingsMovedOffTheBottomRowSwapsWithItsFirstKey() {
        val letters = (LayoutModel.QWERTY.rows.take(3) +
            listOf(listOf(KeyCode.NUMBERS, KeyCode.EMOJI, set, null, null, null, null, ",", ".", KeyCode.ENTER))).map { it.toMutableList() }
        // ⚙ ↔ Q
        letters[0][0] = set; letters[3][2] = "q"
        val sizes = letters.map { it.size }
        val empty = sizes.map { n -> List(n) { "" } }
        val m = LegacySettingsKey.migrate(RawLayers(letters, empty, listOf(empty, empty)))
        assertEquals(KeyCode.NUMBERS, m.letters[0][0])
        assertEquals(listOf(KeyCode.EMOJI, "q", null, null, null, null, ",", ".", KeyCode.ENTER), m.letters[3])
        assertNull(LayoutModel(m.letters).validate())
    }

    @Test
    fun brokenProfileWithTheSettingsKeyBecomesTheBuiltInOfItsGrid() {
        // Hai ⚙ (dữ liệu hỏng): chuyển xong vẫn còn ⚙ nên thay bằng profile có sẵn cùng kiểu lưới
        val twoKeys = oldDefault.copy(letters = oldDefault.letters.mapIndexed { r, row -> if (r == 2) listOf(set) + row.drop(1) else row })
        assertTrue(Profile.DEFAULT.sameLayers(profile(LegacySettingsKey.migrateOrReplace(twoKeys))))
        val qwertyBottom = listOf(KeyCode.NUMBERS, KeyCode.EMOJI, set, null, null, null, null, ",", ".", KeyCode.ENTER)
        val qwerty = RawLayers(listOf(List(10) { set }) + LayoutModel.QWERTY.rows.drop(1).dropLast(1) + listOf(qwertyBottom), emptyList(), emptyList())
        assertTrue(Profile.QWERTY.sameLayers(profile(LegacySettingsKey.migrateOrReplace(qwerty))))
        // Lưới không nhận ra: profile mặc định
        val unknown = RawLayers(listOf(listOf(set, "a")), emptyList(), emptyList())
        assertTrue(Profile.DEFAULT.sameLayers(profile(LegacySettingsKey.migrateOrReplace(unknown))))
        // Chuyển được thì như migrate
        assertEquals(LegacySettingsKey.migrate(oldDefault), LegacySettingsKey.migrateOrReplace(oldDefault))
    }

    @Test
    fun everyOldBuiltInMigratesToAValidProfile() {
        // Profile riêng chép từ bản có sẵn cũ: dựng lại lưới cũ từ bản mới rồi chuyển
        for (new in Profile.BUILT_IN) {
            val m = LegacySettingsKey.migrate(raw(new))
            assertSame("không có ⚙ thì giữ nguyên", raw(new).letters, m.letters)
        }
        val hexes = listOf(oldDefault, oldDefault.copy(letters = listOf("1234567890".map { "$it" }) + oldDefault.letters,
            swipe = listOf(List(10) { "" }) + oldDefault.swipe, symbols = oldDefault.symbols.map { listOf(List(10) { "" }) + it }))
        for (old in hexes) {
            val migrated = profile(LegacySettingsKey.migrate(old)).reconciled()
            assertNull(migrated.letters.validate())
            assertFalse(LegacySettingsKey.needed(migrated.letters.rows))
            assertEquals(p, SymbolPages.render(migrated.letters, migrated.symbols[0]).last()[0])
        }
    }
}
