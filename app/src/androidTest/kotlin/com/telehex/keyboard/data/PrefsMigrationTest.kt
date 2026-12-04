@file:Suppress("DEPRECATION")

package com.telehex.keyboard.data

import android.content.Context
import android.test.InstrumentationTestCase
import com.telehex.layout.CellGrid
import com.telehex.layout.KeyCode
import com.telehex.layout.KeyLayers
import com.telehex.layout.LayoutModel
import com.telehex.layout.LegacySettingsKey
import com.telehex.layout.Profile
import com.telehex.layout.RawLayers
import com.telehex.layout.SymbolPages
import org.json.JSONArray
import org.json.JSONObject

/** Chuyển dữ liệu đã lưu sang bố cục hiện tại, trên SharedPreferences thật (file riêng, không đụng dữ liệu app). */
class PrefsMigrationTest : InstrumentationTestCase() {
    private val file = "telehex-migration-test"

    /** Bố cục mặc định đến 0.7.0 cùng hai lớp mặc định của nó. */
    private val legacy = LayoutModel(
        listOf(
            listOf("w", "r", "y", LegacySettingsKey.CODE, "u", "o", KeyCode.NUMBERS),
            listOf("q", "e", "t", "f", "h", "i", "p"),
            listOf("a", "s", "d", "g", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m"),
            listOf(KeyCode.EMOJI, ",", null, null, null, ".", KeyCode.ENTER),
        )
    )
    private val legacySwipe = KeyLayers.pinDigits(CellGrid.fromCodes(legacy) { KeyLayers.DEFAULT_SWIPE_BY_CODE[it] })
    private val legacySymbols = SymbolPages.fromLetters(legacy).let { listOf(KeyLayers.pinDigits(it[0]), it[1]) }
    private val legacyProfile = Profile("", legacy, legacySwipe, legacySymbols)

    /** [p] sau khi bỏ ⚙ khỏi lưới (0.8.7), như lúc đọc ra. */
    private fun migrated(p: Profile): Profile =
        LegacySettingsKey.migrate(RawLayers(p.letters.rows, p.swipe.rows, p.symbols.map { it.rows })).let {
            Profile(p.name, LayoutModel(it.letters), CellGrid(it.swipe), it.symbols.map(::CellGrid)).reconciled()
        }

    private fun raw() = instrumentation.targetContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    private fun prefs() = Prefs(instrumentation.targetContext, file)

    override fun setUp() {
        super.setUp()
        raw().edit().clear().commit()
    }

    override fun tearDown() {
        raw().edit().clear().commit()
        super.tearDown()
    }

    private fun grids(g: List<CellGrid>) = JSONArray(g.map { grid -> JSONArray(grid.rows.map { JSONArray(it) }) }).toString()

    private fun profiles(vararg p: Profile) = JSONArray(p.map {
        JSONObject().put("name", it.name).put("letters", it.letters.toJson())
            .put("swipe", grids(listOf(it.swipe))).put("symbols", grids(it.symbols))
    }).toString()

    /** Ba lớp đang dùng như bản cũ đã ghi, kèm profile đang dùng (nếu có). */
    private fun storeLive(p: Profile, active: String?) {
        val e = raw().edit()
            .putString(Prefs.KEY_LAYOUT, p.letters.toJson())
            .putString(Prefs.KEY_SWIPE_GRID, grids(listOf(p.swipe)))
            .putString(Prefs.KEY_SYMBOL_PAGES, grids(p.symbols))
        if (active != null) e.putString(Prefs.KEY_ACTIVE_PROFILE, active)
        e.commit()
    }

    private fun assertLive(expected: Profile, p: Prefs) {
        assertEquals(expected.letters.rows, p.layout.rows)
        assertEquals(expected.swipe, p.swipeGrid)
        assertEquals(expected.symbols, p.symbolPages)
    }

    fun testFreshInstallUsesTheDefault() {
        val p = prefs()
        p.ensureProfiles()
        assertEquals(Profile.DEFAULT.name, p.activeProfile.name)
        assertTrue(p.userProfiles.isEmpty())
        assertLive(Profile.DEFAULT, p)
    }

    fun testDefaultUserMovesToTheNewDefault() {
        storeLive(legacyProfile, Profile.DEFAULT.name)
        val p = prefs()
        p.ensureProfiles()
        assertEquals(Profile.DEFAULT.name, p.activeProfile.name)
        assertTrue(p.userProfiles.isEmpty())
        assertLive(Profile.DEFAULT, p)
    }

    fun testRemovedBuiltInKeepsItsLayersAsMine() {
        storeLive(legacyProfile, "Cân bằng hai ngón")
        val p = prefs()
        p.ensureProfiles()
        assertEquals(Profile.MINE, p.activeProfile.name)
        assertTrue(p.userProfiles.single().sameLayers(migrated(legacyProfile)))
        assertLive(migrated(legacyProfile), p)
    }

    fun testUserProfileIsLeftAlone() {
        val mine = legacyProfile.named("Long")
        storeLive(mine, mine.name)
        raw().edit().putString(Prefs.KEY_PROFILES, profiles(mine)).commit()
        val p = prefs()
        p.ensureProfiles()
        assertEquals(mine.name, p.activeProfile.name)
        assertTrue(p.userProfiles.single().sameLayers(migrated(mine)))
        assertLive(migrated(mine), p)
    }

    fun testRestoringADefaultBackupMovesToTheNewDefault() {
        val backup = JSONObject()
            .put(Prefs.KEY_LAYOUT, legacy.toJson())
            .put(Prefs.KEY_SWIPE_GRID, grids(listOf(legacySwipe)))
            .put(Prefs.KEY_SYMBOL_PAGES, grids(legacySymbols))
            .put(Prefs.KEY_PROFILES, "[]")
            .put(Prefs.KEY_ACTIVE_PROFILE, Profile.DEFAULT.name)
        val p = prefs()
        p.importJson(backup.toString())
        assertEquals(Profile.DEFAULT.name, p.activeProfile.name)
        assertLive(Profile.DEFAULT, p)
    }

    fun testStoredLayoutWithoutGridsPinsDigitsToTheirOldCells() {
        // Bản rất cũ: chỉ có lớp chữ, lớp vuốt xuống / 123 đi theo chữ
        raw().edit().putString(Prefs.KEY_LAYOUT, legacy.toJson()).commit()
        assertLive(legacyProfile, prefs())
    }

    fun testNoStoredLayoutBuildsTheDefaultLayersWithLegacySwipeKeys() {
        // Bản rất cũ dùng bố cục mặc định, chỉ đổi ký tự vuốt xuống của Q (lưu theo phím)
        raw().edit().putString(Prefs.KEY_CUSTOM, JSONObject().put("q", "x").toString()).commit()
        val p = prefs()
        val (r, c) = LayoutModel.DEFAULT.find("q")!!
        assertEquals(KeyLayers.DEFAULT_SWIPE.with(r, c, "x"), p.swipeGrid)
        assertEquals(SymbolPages.DEFAULT, p.symbolPages)
    }

    fun testUserProfileNamedLikeANewBuiltInIsRenamedAndStaysActive() {
        // Trước 0.7.3 người dùng có thể đặt tên profile là "Truyền thống"
        val mine = legacyProfile.named("truyền thống")
        storeLive(mine, mine.name)
        raw().edit().putString(Prefs.KEY_PROFILES, profiles(mine)).commit()
        val p = prefs()
        p.ensureProfiles()
        assertEquals("truyền thống 2", p.activeProfile.name)
        assertTrue(p.userProfiles.single().sameLayers(migrated(mine)))
        assertLive(migrated(mine), p)
    }

    fun testRestoringABackupWithAShadowedNameKeepsTheUserLayers() {
        val mine = legacyProfile.named(Profile.QWERTY.name)
        val backup = JSONObject()
            .put(Prefs.KEY_LAYOUT, legacy.toJson())
            .put(Prefs.KEY_SWIPE_GRID, grids(listOf(legacySwipe)))
            .put(Prefs.KEY_SYMBOL_PAGES, grids(legacySymbols))
            .put(Prefs.KEY_PROFILES, profiles(mine))
            .put(Prefs.KEY_ACTIVE_PROFILE, mine.name)
        val p = prefs()
        p.importJson(backup.toString())
        assertEquals("${Profile.QWERTY.name} 2", p.activeProfile.name)
        assertLive(migrated(mine), p)
    }

    fun testOldTraditionalProfileDropsTheSettingsCellAndKeepsTouchOffsets() {
        // "Của tôi" chép từ Truyền thống đến 0.8.6: hàng cuối 10 ô 123 ☺ ⚙ · cách · , . ↵, `/` ở ô ⚙ của trang 1
        val q = Profile.QWERTY
        val bottom = JSONArray(listOf(KeyCode.NUMBERS, KeyCode.EMOJI, LegacySettingsKey.CODE, null, null, null, null, ",", ".", KeyCode.ENTER)
            .map { it ?: JSONObject.NULL })
        val letters = JSONArray(q.letters.rows.take(3).map { JSONArray(it) } + bottom).toString()
        fun old(g: CellGrid, settingsValue: String) = JSONArray(g.rows.take(3).map { JSONArray(it) } +
            JSONArray(g.rows[3].take(2) + settingsValue + g.rows[3].drop(2)))
        val swipe = JSONArray(listOf(old(q.swipe, ""))).toString()
        val symbols = JSONArray(listOf(old(q.symbols[0], "/"), old(q.symbols[1], "\\"))).toString()
        raw().edit()
            .putString(Prefs.KEY_LAYOUT, letters).putString(Prefs.KEY_SWIPE_GRID, swipe).putString(Prefs.KEY_SYMBOL_PAGES, symbols)
            .putString(Prefs.KEY_PROFILES, JSONArray(listOf(JSONObject().put("name", "Của tôi").put("letters", letters)
                .put("swipe", swipe).put("symbols", symbols))).toString())
            .putString(Prefs.KEY_ACTIVE_PROFILE, "Của tôi")
            .putString(Prefs.KEY_TOUCH_OFFSETS, JSONObject().put("a", JSONArray(listOf(1.0, 2.0))).toString())
            .putString(Prefs.KEY_OFFSETS_LAYOUT, letters)
            .commit()
        val p = prefs()
        p.ensureProfiles()
        val mine = p.userProfiles.single()
        assertEquals("Của tôi", p.activeProfile.name)
        assertEquals(q.letters.rows, mine.letters.rows)
        assertEquals(q.swipe, mine.swipe)
        assertLive(mine, p)
        assertTrue(p.offsetsStampedOnLayout())
        assertNotNull(p.touchOffsets["a"])
        assertFalse(raw().all.values.any { "${it}".contains(LegacySettingsKey.CODE) })
    }

    fun testDefaultUserOn086MovesToTheNewDefault() {
        // "Mặc định" đến 0.8.6: ⚙ đầu hàng W, 123 cuối hàng Q
        val old = Profile.DEFAULT.letters.rows.mapIndexed { r, row ->
            when (r) {
                0 -> row.dropLast(1) + KeyCode.NUMBERS
                1 -> listOf(LegacySettingsKey.CODE) + row.drop(1)
                else -> row
            }
        }
        raw().edit().putString(Prefs.KEY_LAYOUT, LayoutModel(old).toJson())
            .putString(Prefs.KEY_SWIPE_GRID, grids(listOf(Profile.DEFAULT.swipe)))
            .putString(Prefs.KEY_ACTIVE_PROFILE, Profile.DEFAULT.name).commit()
        val p = prefs()
        p.ensureProfiles()
        assertLive(Profile.DEFAULT, p)
    }

    fun testBrokenProfileWithTheSettingsKeyBecomesTheBuiltInLayers() {
        // Hai ⚙ (dữ liệu hỏng): không chuyển được thì thành ba lớp có sẵn, không để lại ô ⚙ chết
        val rows = JSONArray(Profile.DEFAULT.letters.rows.mapIndexed { r, row ->
            JSONArray(if (r <= 1) listOf(LegacySettingsKey.CODE) + row.drop(1) else row)
        }).toString()
        val profile = JSONObject().put("name", "Long").put("letters", rows)
            .put("swipe", grids(listOf(Profile.DEFAULT.swipe))).put("symbols", grids(Profile.DEFAULT.symbols))
        raw().edit().putString(Prefs.KEY_LAYOUT, rows).putString(Prefs.KEY_PROFILES, JSONArray(listOf(profile)).toString())
            .putString(Prefs.KEY_ACTIVE_PROFILE, "Long").commit()
        val p = prefs()
        p.ensureProfiles()
        assertEquals("Long", p.activeProfile.name)
        assertTrue(p.userProfiles.single().sameLayers(Profile.DEFAULT))
        assertLive(Profile.DEFAULT, p)
        assertFalse(raw().all.values.any { "${it}".contains(LegacySettingsKey.CODE) })
    }

    fun testTraditionalProfileStoresItsOwnGrid() {
        val p = prefs()
        p.saveProfiles(emptyList(), Profile.QWERTY)
        val again = prefs()
        assertEquals(Profile.QWERTY.name, again.activeProfile.name)
        assertLive(Profile.QWERTY, again)
    }

    fun testMismatchedStoredGridFallsBackToTheLayoutsDefault() {
        // Lớp chữ truyền thống nhưng lớp vuốt xuống / 123 còn của lưới tổ ong (khôi phục dở dang)
        raw().edit()
            .putString(Prefs.KEY_LAYOUT, LayoutModel.QWERTY.toJson())
            .putString(Prefs.KEY_SWIPE_GRID, grids(listOf(KeyLayers.DEFAULT_SWIPE)))
            .putString(Prefs.KEY_SYMBOL_PAGES, grids(SymbolPages.DEFAULT))
            .commit()
        val p = prefs()
        assertEquals(KeyLayers.QWERTY_SWIPE, p.swipeGrid)
        assertEquals(SymbolPages.QWERTY, p.symbolPages)
    }

    /** Đổi chỗ phím khi ngang, hay đổi tên profile ngang: độ lệch ngang đã học vẫn giữ, kể cả lúc IME nghe từng khoá. */
    fun testLandscapeEditsKeepLandscapeOffsets() {
        val p = prefs()
        val mine = Profile.QWERTY.named("Của tôi")
        p.saveProfiles(listOf(mine), Profile.DEFAULT)
        p.landscapeProfileName = mine.name
        p.landscapeTouchOffsets = mapOf("a" to floatArrayOf(1f, 2f))
        var lostDuringWrite = false
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            if (!p.landscapeOffsetsMatch()) lostDuringWrite = true
        }
        p.registerListener(listener)
        try {
            val edited = mine.swapLetters(mine.letters.find("q")!!, mine.letters.find("w")!!)
            val (user, saved) = Profile.saveEdit(edited, mine, p.userProfiles)
            p.saveLandscapeEdit(user, saved)
            assertFalse(lostDuringWrite)
            assertEquals("Của tôi", p.landscapeProfile.name)
            assertEquals(1f, p.landscapeTouchOffsets["a"]!![0])
            // Đổi tên (profile dọc đang dùng cũng là nó): profile ngang theo tên mới
            p.saveProfiles(p.userProfiles, p.userProfiles.single())
            val renamed = p.landscapeProfile.named("Ngang")
            p.saveProfiles(listOf(renamed), renamed, renamedFrom = "Của tôi")
            assertFalse(lostDuringWrite)
            assertEquals("Ngang", p.landscapeProfileName)
            assertEquals(1f, p.landscapeTouchOffsets["a"]!![0])
        } finally { p.unregisterListener(listener) }
    }
}
