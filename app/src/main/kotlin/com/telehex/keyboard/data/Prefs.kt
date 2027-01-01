package com.telehex.keyboard.data

import android.content.Context
import android.content.SharedPreferences
import com.telehex.layout.CellGrid
import com.telehex.layout.GridSpec
import com.telehex.layout.KeyLayers
import com.telehex.layout.Landscape
import com.telehex.layout.LayoutModel
import com.telehex.layout.LegacySettingsKey
import com.telehex.layout.Profile
import com.telehex.layout.RawLayers
import com.telehex.layout.SymbolPages
import com.telehex.telex.TelexConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lưu trữ: layout JSON, bảng ký tự vuốt xuống, emoji gần đây, tuỳ chọn.
 * Dùng SharedPreferences để không thêm dependency.
 */
class Prefs(context: Context, fileName: String = "telehex") {
    // fileName khác chỉ dùng trong test thiết bị, để không đụng dữ liệu thật của app
    private val sp: SharedPreferences = context.getSharedPreferences(fileName, Context.MODE_PRIVATE)

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.unregisterOnSharedPreferenceChangeListener(l)

    /** Mã các section Cài đặt đã thu gọn; section chưa có trong danh sách mặc định mở. */
    var collapsedSettingsSections: Set<String>
        get() = sp.getStringSet(KEY_COLLAPSED_SETTINGS_SECTIONS, emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet(KEY_COLLAPSED_SETTINGS_SECTIONS, v.toSet()).apply()

    var newToneStyle: Boolean
        get() = sp.getBoolean(KEY_NEW_TONE_STYLE, false)
        set(v) = sp.edit().putBoolean(KEY_NEW_TONE_STYLE, v).apply()

    var lAsGrave: Boolean
        get() = sp.getBoolean(KEY_L_GRAVE, false)
        set(v) = sp.edit().putBoolean(KEY_L_GRAVE, v).apply()

    var englishFallback: Boolean
        get() = sp.getBoolean(KEY_EN_FALLBACK, true)
        set(v) = sp.edit().putBoolean(KEY_EN_FALLBACK, v).apply()

    var haptic: Boolean
        get() = sp.getBoolean(KEY_HAPTIC, true)
        set(v) = sp.edit().putBoolean(KEY_HAPTIC, v).apply()

    var sound: Boolean
        get() = sp.getBoolean(KEY_SOUND, false)
        set(v) = sp.edit().putBoolean(KEY_SOUND, v).apply()

    /** "system" | "light" | "dark" */
    var themeMode: String
        get() = sp.getString(KEY_THEME, "system") ?: "system"
        set(v) = sp.edit().putString(KEY_THEME, v).apply()

    /** Màu nhấn, xem [com.telehex.keyboard.ime.Accent]. */
    var accent: String
        get() = sp.getString(KEY_ACCENT, "blue") ?: "blue"
        set(v) = sp.edit().putString(KEY_ACCENT, v).apply()

    /** Padding thêm phía dưới (dp), vì lục giác đều nên chiều cao chỉ đổi qua padding. */
    var extraBottomDp: Int
        get() = sp.getInt(KEY_EXTRA_BOTTOM, 0)
        set(v) = sp.edit().putInt(KEY_EXTRA_BOTTOM, v).apply()

    /** Đã qua màn chào lần đầu (bật bàn phím, chọn profile). Không nằm trong bản sao lưu. */
    var welcomeDone: Boolean
        get() = sp.getBoolean(KEY_WELCOME_DONE, false)
        set(v) = sp.edit().putBoolean(KEY_WELCOME_DONE, v).apply()

    /** Tăng mỗi khi gói ngôn ngữ / dữ liệu học đổi từ Cài đặt, để IME nạp lại. */
    var modelsVersion: Long
        get() = sp.getLong(KEY_MODELS_VERSION, 0)
        set(v) = sp.edit().putLong(KEY_MODELS_VERSION, v).apply()

    /** Chế độ một tay: 0 tắt, 1 trái, 2 phải. */
    var oneHanded: Int
        get() = sp.getInt(KEY_ONE_HANDED, 0)
        set(v) = sp.edit().putInt(KEY_ONE_HANDED, v).apply()

    /** Toàn bộ tuỳ chọn dạng JSON để sao lưu (không gồm dữ liệu học, lưu riêng). */
    fun exportJson(): String {
        ensureProfiles() // bản sao lưu luôn có profile, kể cả khi chưa mở màn chỉnh sửa phím lần nào
        return JSONObject(sp.all.filterKeys { it !in NOT_BACKED_UP }.mapValues { (_, v) ->
            if (v is Set<*>) org.json.JSONArray(v.toList()) else v
        }).toString()
    }

    /** Khôi phục tuỳ chọn từ JSON đã xuất; chỉ nhận các khoá đã biết với đúng kiểu. */
    fun importJson(json: String) {
        val o = JSONObject(json)
        val e = sp.edit()
        for (k in o.keys()) {
            val expected = KNOWN_TYPES[k] ?: continue // khoá lạ: bỏ qua
            when (val v = o.get(k)) {
                is Boolean -> if (expected == Boolean::class) e.putBoolean(k, v)
                is Int -> if (expected == Int::class) e.putInt(k, v) else if (expected == Long::class) e.putLong(k, v.toLong())
                is Long -> if (expected == Long::class) e.putLong(k, v) else if (expected == Int::class) e.putInt(k, v.toInt())
                is String -> if (expected == String::class) e.putString(k, v)
                is org.json.JSONArray -> if (expected == Set::class) e.putStringSet(k, (0 until v.length()).map { v.getString(it) }.toSet())
            }
        }
        // Bản sao lưu cũ (lớp vuốt xuống / 123 đi theo chữ): bỏ lưới hiện tại để dựng lại từ bố cục vừa khôi phục
        if ((o.has(KEY_LAYOUT) || o.has(KEY_CUSTOM)) && !o.has(KEY_SWIPE_GRID)) e.remove(KEY_SWIPE_GRID)
        if (o.has(KEY_LAYOUT) && !o.has(KEY_SYMBOL_PAGES)) e.remove(KEY_SYMBOL_PAGES)
        e.apply()
        // Ba lớp của bàn phím phải khớp profile đang dùng, dù bản sao lưu mang theo lớp nào: có profile thì ghi lại
        // ba lớp theo profile đó; bản trước khi có profile thì nhận các lớp vừa khôi phục làm profile ([ensureProfiles]).
        if (o.has(KEY_ACTIVE_PROFILE)) { ensureProfiles(); saveProfiles(readProfiles(), activeProfile) }
        else if (listOf(KEY_LAYOUT, KEY_CUSTOM, KEY_SWIPE_GRID, KEY_SYMBOL_PAGES).any(o::has)) sp.edit().remove(KEY_ACTIVE_PROFILE).apply()
    }

    /** Tông da mặc định cho emoji (0 = không, 1..5 = sáng → tối). */
    var skinTone: Int
        get() = sp.getInt(KEY_SKIN_TONE, 0)
        set(v) = sp.edit().putInt(KEY_SKIN_TONE, v).apply()

    /** 0 nguyên bản, 1 nữ, 2 nam; chỉ đổi emoji trung tính có biến thể tương ứng. */
    var emojiGender: Int
        get() = sp.getInt(KEY_EMOJI_GENDER, 0).coerceIn(0, 2)
        set(v) = sp.edit().putInt(KEY_EMOJI_GENDER, v.coerceIn(0, 2)).apply()

    /** Lưu clipboard history. */
    var clipboardHistory: Boolean
        get() = sp.getBoolean(KEY_CLIPBOARD, true)
        set(v) = sp.edit().putBoolean(KEY_CLIPBOARD, v).apply()

    /** Gợi ý dán riêng email, số trong văn bản vừa chép. */
    var clipboardSuggestions: Boolean
        get() = sp.getBoolean(KEY_CLIPBOARD_SUGGESTIONS, true)
        set(v) = sp.edit().putBoolean(KEY_CLIPBOARD_SUGGESTIONS, v).apply()

    /** Gõ tắt do người dùng định nghĩa: "ko" → "không". */
    var shortcuts: Map<String, String>
        get() = sp.getString(KEY_SHORTCUTS, null)?.let { json ->
            runCatching { val o = JSONObject(json); o.keys().asSequence().associateWith { o.getString(it) } }.getOrNull()
        } ?: emptyMap()
        set(v) = sp.edit().putString(KEY_SHORTCUTS, JSONObject(v).toString()).apply()

    /** Gợi ý âm tiết tiếp theo trên thanh gợi ý. */
    var predictions: Boolean
        get() = sp.getBoolean(KEY_PREDICTIONS, true)
        set(v) = sp.edit().putBoolean(KEY_PREDICTIONS, v).apply()

    /** Nhớ và gợi ý số điện thoại, email hay nhập; tắt thì xoá hết đã nhớ. */
    var rememberContacts: Boolean
        get() = sp.getBoolean(KEY_CONTACTS, true)
        set(v) = sp.edit().putBoolean(KEY_CONTACTS, v).apply()

    var glideTyping: Boolean
        get() = sp.getBoolean(KEY_GLIDE, true)
        set(v) = sp.edit().putBoolean(KEY_GLIDE, v).apply()

    /** Tự viết hoa chữ đầu câu. */
    var autoCapitalize: Boolean
        get() = sp.getBoolean(KEY_AUTO_CAP, true)
        set(v) = sp.edit().putBoolean(KEY_AUTO_CAP, v).apply()

    /** Chế độ ẩn danh: không học từ người dùng (bật thủ công). */
    var incognito: Boolean
        get() = sp.getBoolean(KEY_INCOGNITO, false)
        set(v) = sp.edit().putBoolean(KEY_INCOGNITO, v).apply()

    /** Vùng chạm động: nới vùng phím hợp lệ tiếp theo theo ngữ pháp âm tiết (mặc định tắt). */
    var dynamicHitZones: Boolean
        get() = sp.getBoolean(KEY_DYNAMIC_ZONES, false)
        set(v) = sp.edit().putBoolean(KEY_DYNAMIC_ZONES, v).apply()

    /** Học độ lệch chạm của người dùng theo từng phím. */
    var learnTouchOffsets: Boolean
        get() = sp.getBoolean(KEY_LEARN_OFFSETS, true)
        set(v) = sp.edit().putBoolean(KEY_LEARN_OFFSETS, v).apply()

    /**
     * Độ lệch chạm đã học (dp): mã phím → [dx, dy]. Học theo chữ nhưng đúng cho ô mà chữ đang đứng,
     * nên lưu kèm bố cục lúc học; bố cục đổi (sắp xếp lại, khôi phục, đổi mặc định khi nâng cấp) thì bỏ.
     */
    var touchOffsets: Map<String, FloatArray>
        get() = sp.getString(KEY_TOUCH_OFFSETS, null)?.takeIf { offsetsMatchLayout() }?.let(::offsetsFromJson) ?: emptyMap()
        set(v) {
            sp.edit().putString(KEY_TOUCH_OFFSETS, offsetsToJson(v)).putString(KEY_OFFSETS_LAYOUT, layout.toJson()).apply()
        }

    /** Tên profile dùng khi màn ngang; null = chưa chọn ("Truyền thống"). */
    var landscapeProfileName: String?
        get() = sp.getString(KEY_LANDSCAPE_PROFILE, null)
        set(v) = sp.edit().putString(KEY_LANDSCAPE_PROFILE, v).apply()

    /** Profile dùng khi màn ngang: chỉ dạng chữ nhật, không còn thì "Truyền thống" ([Landscape.resolve]). */
    val landscapeProfile: Profile
        get() = Landscape.resolve(landscapeProfileName, userProfiles)

    /** Chia đôi bàn phím khi màn ngang (hai nửa sát hai mép). */
    var splitLandscape: Boolean
        get() = sp.getBoolean(KEY_SPLIT_LANDSCAPE, true)
        set(v) = sp.edit().putBoolean(KEY_SPLIT_LANDSCAPE, v).apply()

    /**
     * Ghi profile [landscape] vừa sửa trên bàn phím màn ngang ([Profile.saveEdit] cho ra [user]) và dùng nó khi ngang.
     * Profile dọc cùng tên cũng nhận bản sửa. Đổi chỗ phím không làm sai độ lệch đã học (theo chữ): đóng dấu lại.
     */
    fun saveLandscapeEdit(user: List<Profile>, landscape: Profile) {
        val portrait = activeProfile.let { a -> user.firstOrNull { it.name == a.name } ?: a }
        // Một lần ghi: IME nghe thay đổi từng khoá, đọc giữa hai lần ghi sẽ thấy profile mới với dấu độ lệch cũ và bỏ độ lệch
        val e = profilesEdit(user, portrait, keepTouchOffsets = true)
        if (landscapeOffsetsMatch()) e.putString(KEY_OFFSETS_LAND_LAYOUT, landscape.letters.toJson())
        e.putString(KEY_LANDSCAPE_PROFILE, landscape.name).apply()
    }

    /** Độ lệch chạm đã học khi màn ngang (dp), riêng với màn dọc vì phím khác cỡ; bỏ khi profile ngang đổi. */
    var landscapeTouchOffsets: Map<String, FloatArray>
        get() = sp.getString(KEY_TOUCH_OFFSETS_LAND, null)?.takeIf { landscapeOffsetsMatch() }?.let(::offsetsFromJson) ?: emptyMap()
        set(v) {
            sp.edit().putString(KEY_TOUCH_OFFSETS_LAND, offsetsToJson(v))
                .putString(KEY_OFFSETS_LAND_LAYOUT, landscapeProfile.letters.toJson()).apply()
        }

    fun landscapeOffsetsMatch(): Boolean = sp.getString(KEY_OFFSETS_LAND_LAYOUT, null) == landscapeProfile.letters.toJson()

    private fun offsetsFromJson(json: String): Map<String, FloatArray>? = runCatching {
        val o = JSONObject(json)
        o.keys().asSequence().associateWith { k ->
            val a = o.getJSONArray(k); floatArrayOf(a.getDouble(0).toFloat(), a.getDouble(1).toFloat())
        }
    }.getOrNull()

    private fun offsetsToJson(v: Map<String, FloatArray>): String {
        val o = JSONObject()
        for ((k, a) in v) o.put(k, JSONArray().put(a[0].toDouble()).put(a[1].toDouble()))
        return o.toString()
    }

    /** Độ lệch đã lưu được đóng dấu đúng bố cục đang dùng (xem [saveProfiles] với keepTouchOffsets). */
    fun offsetsStampedOnLayout(): Boolean = sp.getString(KEY_OFFSETS_LAYOUT, null) == layout.toJson()

    private fun offsetsMatchLayout(): Boolean {
        val learnedOn = sp.getString(KEY_OFFSETS_LAYOUT, null)
            // Bản cũ không lưu bố cục: chưa từng lưu bố cục riêng nghĩa là học trên bố cục mặc định cũ
            ?: return sp.contains(KEY_LAYOUT)
        return learnedOn == layout.toJson()
    }

    /** Ngưỡng cử chỉ, chỉnh theo tay từng người. */
    var swipeThresholdDp: Int
        get() = sp.getInt(KEY_SWIPE_DP, 24)
        set(v) = sp.edit().putInt(KEY_SWIPE_DP, v).apply()

    /** Thời gian giữ phím cách trước khi kéo để vào chế độ con trỏ (ms). */
    var holdMs: Int
        get() = sp.getInt(KEY_HOLD_MS, 300)
        set(v) = sp.edit().putInt(KEY_HOLD_MS, v).apply()

    /** Giữ phím lâu hơn ngưỡng này là long-press (ms), ví dụ giữ 123 để mở dialpad. */
    var longPressMs: Int
        get() = sp.getInt(KEY_LONG_PRESS_MS, 450)
        set(v) = sp.edit().putInt(KEY_LONG_PRESS_MS, v).apply()

    /** Giữ lâu một phím rồi kéo thả lên phím khác để đổi chỗ ngay trên bàn phím. */
    var dragToRearrange: Boolean
        get() = sp.getBoolean(KEY_DRAG_REARRANGE, true)
        set(v) = sp.edit().putBoolean(KEY_DRAG_REARRANGE, v).apply()

    /** Khoảng cách kéo (dp) cho mỗi bước xoá từ / di con trỏ. */
    var stepDp: Int
        get() = sp.getInt(KEY_STEP_DP, 50)
        set(v) = sp.edit().putInt(KEY_STEP_DP, v).apply()

    /** Hai lần chạm phím cách cách nhau dưới ngưỡng này (ms) là chạm đúp. */
    var doubleTapMs: Int
        get() = sp.getInt(KEY_DOUBLE_TAP_MS, 300)
        set(v) = sp.edit().putInt(KEY_DOUBLE_TAP_MS, v).apply()

    /** Danh sách package dùng chế độ dự phòng commit thay vì composing. */
    var fallbackPackages: Set<String>
        get() = sp.getStringSet(KEY_FALLBACK_PKGS, DEFAULT_FALLBACK_PKGS) ?: DEFAULT_FALLBACK_PKGS
        set(v) = sp.edit().putStringSet(KEY_FALLBACK_PKGS, v).apply()

    /** Danh sách package mở bàn phím ở chế độ EN (tắt Telex, gõ đúng phím). */
    var englishPackages: Set<String>
        get() = sp.getStringSet(KEY_EN_PKGS, emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet(KEY_EN_PKGS, v).apply()

    /** Lớp chữ bàn phím đang dùng; ba lớp chỉ ghi qua [saveProfiles] để luôn khớp profile đang dùng. */
    val layout: LayoutModel
        get() = storedLayout() ?: LayoutModel.DEFAULT

    private fun storedLayout(): LayoutModel? = sp.getString(KEY_LAYOUT, null)?.let { LayoutModel.fromJson(it) }

    /** Dữ liệu cũ: ký tự vuốt xuống gán theo phím (phím → chuỗi). Chỉ đọc để chuyển sang [swipeGrid]. */
    private val legacyCustomKeys: Map<String, String>
        get() = sp.getString(KEY_CUSTOM, null)?.let { json ->
            runCatching {
                val o = JSONObject(json)
                o.keys().asSequence().associateWith { o.getString(it) }
            }.getOrNull()
        } ?: emptyMap()

    /**
     * Ký tự vuốt xuống theo ô, đã khớp với lớp chữ hiện tại. Chưa có (bản cũ lưu theo phím) thì dựng từ
     * dữ liệu cũ trên bố cục hiện tại, rồi lưu lại. Bố cục đã lưu (bản cũ) thì đưa số về [KeyLayers.DIGIT_CELLS]
     * như các bản trước; chưa lưu bố cục (cài mới, hay bản cũ dùng mặc định) thì theo bố cục mặc định mới.
     */
    val swipeGrid: CellGrid
        get() {
            val l = layout
            val raw = sp.getString(KEY_SWIPE_GRID, null)?.let { gridsFromJson(it, 1) }?.single()
                // Lưới khác kiểu với lớp chữ (khôi phục dở dang): dùng lớp có sẵn của kiểu lưới đó
                ?.let { if (it.spec == l.spec) it else KeyLayers.defaultSwipe(l.spec) } ?: run {
                if (l.spec != GridSpec.HEX7) return KeyLayers.defaultSwipe(l.spec)
                val custom = legacyCustomKeys
                var g = CellGrid.fromCodes(l) { custom[it] ?: KeyLayers.DEFAULT_SWIPE_BY_CODE[it] }
                if (storedLayout() != null) g = KeyLayers.pinDigits(g)
                sp.edit().putString(KEY_SWIPE_GRID, gridsToJson(listOf(g))).apply()
                g
            }
            return KeyLayers.reconcile(l, listOf(raw), KeyLayers::swipeUsable).single()
        }

    /**
     * Hai trang lớp 123 theo ô, đã khớp với lớp chữ. Chưa có thì: bố cục đã lưu (bản cũ) dựng như cách cũ (theo chữ),
     * đưa số về [KeyLayers.DIGIT_CELLS]; chưa lưu bố cục thì lấy [SymbolPages.DEFAULT]. Rồi lưu lại.
     */
    val symbolPages: List<CellGrid>
        get() {
            val l = layout
            val raw = sp.getString(KEY_SYMBOL_PAGES, null)?.let { gridsFromJson(it, 2) }
                ?.let { pages -> if (pages.all { it.spec == l.spec }) pages else SymbolPages.defaultFor(l.spec) } ?: run {
                if (l.spec != GridSpec.HEX7) return SymbolPages.defaultFor(l.spec)
                val p = if (storedLayout() == null) SymbolPages.DEFAULT
                else SymbolPages.fromLetters(l).let { listOf(KeyLayers.pinDigits(it[0]), it[1]) }
                sp.edit().putString(KEY_SYMBOL_PAGES, gridsToJson(p)).apply()
                p
            }
            return KeyLayers.reconcileSymbols(l, raw)
        }

    private fun gridsToJson(grids: List<CellGrid>): String = rawGridsToJson(grids.map { it.rows })

    private fun rawGridsToJson(grids: List<List<List<String>>>): String =
        JSONArray(grids.map { g -> JSONArray(g.map { JSONArray(it) }) }).toString()

    private fun gridsFromJson(json: String, count: Int): List<CellGrid>? =
        rawGridsFromJson(json, count)?.let { grids -> runCatching { grids.map(::CellGrid) }.getOrNull() }

    /** Các lưới đã lưu, chưa dựng [CellGrid]: đọc được cả lưới không còn kiểu nào khớp (bản cũ). */
    private fun rawGridsFromJson(json: String, count: Int): List<List<List<String>>>? = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).map { i ->
            val g = a.getJSONArray(i)
            (0 until g.length()).map { r -> val row = g.getJSONArray(r); (0 until row.length()).map { row.getString(it) } }
        }.takeIf { it.size == count }
    }.getOrNull()

    /**
     * Bố cục lưu đến 0.8.6 còn phím ⚙ trong lưới (nay ở thanh gợi ý): chuyển ba lớp đang dùng và mọi profile người dùng
     * như bố cục có sẵn mới ([LegacySettingsKey]). Chạy mỗi lần [ensureProfiles] nên cả bản sao lưu cũ vừa khôi phục cũng
     * được chuyển. Chữ không đổi chỗ nên độ lệch chạm đã học trên bố cục cũ vẫn dùng được.
     */
    private fun migrateSettingsKey() {
        val code = LegacySettingsKey.CODE
        val stored = sp.getString(KEY_LAYOUT, null)?.takeIf { code in it }
        val profiles = sp.getString(KEY_PROFILES, null)?.takeIf { code in it }
        if (stored == null && profiles == null) return
        /**
         * Ba lớp đã chuyển, dạng JSON như lúc lưu; lớp vuốt xuống / 123 chưa lưu hay hỏng thì null (giữ nguyên, app dùng
         * lớp có sẵn như mọi lúc). Lớp chữ hỏng thì cả ba lớp thành profile có sẵn ([LegacySettingsKey.migrateOrReplace]).
         */
        fun migrate(letters: String, swipe: String?, symbols: String?): Triple<String, String?, String?> {
            val rows = rowsFromJson(letters) ?: listOf(listOf(LegacySettingsKey.CODE))
            val oldSwipe = swipe?.let { rawGridsFromJson(it, 1)?.single() }
            val oldSymbols = symbols?.let { rawGridsFromJson(it, 2) }
            val m = LegacySettingsKey.migrateOrReplace(RawLayers(rows, oldSwipe ?: emptyList(), oldSymbols ?: emptyList()))
            return Triple(LayoutModel(m.letters).toJson(), m.swipe.takeIf { it.isNotEmpty() }?.let { rawGridsToJson(listOf(it)) },
                m.symbols.takeIf { it.isNotEmpty() }?.let { rawGridsToJson(it) })
        }
        val e = sp.edit()
        if (stored != null) migrate(stored, sp.getString(KEY_SWIPE_GRID, null), sp.getString(KEY_SYMBOL_PAGES, null)).let { (letters, swipe, symbols) ->
            if (sp.getString(KEY_OFFSETS_LAYOUT, null) == stored) e.putString(KEY_OFFSETS_LAYOUT, letters)
            e.putString(KEY_LAYOUT, letters)
            swipe?.let { e.putString(KEY_SWIPE_GRID, it) }
            symbols?.let { e.putString(KEY_SYMBOL_PAGES, it) }
        }
        if (profiles != null) runCatching {
            val a = JSONArray(profiles)
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val letters = o.optString("letters").takeIf { code in it } ?: continue
                val (l, s, y) = migrate(letters, o.optString("swipe", null), o.optString("symbols", null))
                o.put("letters", l)
                s?.let { o.put("swipe", it) }
                y?.let { o.put("symbols", it) }
            }
            e.putString(KEY_PROFILES, a.toString())
        }
        e.apply()
    }

    /** Ba lớp bàn phím đang dùng, chưa gắn tên. */
    private fun liveLayers() = Profile("", layout, swipeGrid, symbolPages)

    /** Ba lớp bàn phím dùng khi màn dọc (luôn khớp [activeProfile], chưa gắn tên). */
    val portraitLayers: Profile get() = liveLayers()

    /**
     * Ba lớp bàn phím luôn khớp một profile. Profile có sẵn đang dùng mà ba lớp khác nó (bản mới đổi profile đó, như
     * "Mặc định" ở 0.7.1) thì bàn phím theo bản mới. Chưa có profile đang dùng hay profile đó không còn (profile có
     * sẵn đã bỏ): nhận bố cục đang dùng làm profile ([Profile.adopt]).
     */
    fun ensureProfiles() {
        migrateSettingsKey()
        renameProfilesShadowedByBuiltIn()
        val active = sp.getString(KEY_ACTIVE_PROFILE, null)
        val user = readProfiles()
        Profile.BUILT_IN.firstOrNull { it.name == active }?.let { builtIn ->
            val live = liveLayers()
            // Bản mới chỉ dời phím chức năng (như phím cách của "Truyền thống" ở 0.8.4): chữ còn nguyên chỗ, giữ độ lệch chạm
            val lettersStay = ('a'..'z').all { builtIn.letters.find("$it") == live.letters.find("$it") }
            if (!builtIn.sameLayers(live)) saveProfiles(user, builtIn, keepTouchOffsets = lettersStay)
            return
        }
        if (active != null && user.any { it.name == active }) return
        val (adopted, name) = Profile.adopt(liveLayers(), user)
        // Preset bản cũ (chỉ lớp chữ) không chuyển sang profile: bỏ để khỏi đi theo bản sao lưu
        sp.edit().putString(KEY_PROFILES, profilesToJson(adopted)).putString(KEY_ACTIVE_PROFILE, name).remove(LEGACY_PRESETS).apply()
    }

    /**
     * Profile người dùng trùng tên (không phân biệt hoa thường) với một profile có sẵn mới thêm (như "Truyền thống" ở
     * 0.7.3, hay từ bản sao lưu cũ) thì đổi tên thành "… 2", để không bị profile có sẵn che mất. Lúc chưa đổi, tên
     * đang dùng trùng như vậy là của profile người dùng, vì trước đó chưa có profile có sẵn mang tên đó.
     */
    private fun renameProfilesShadowedByBuiltIn() {
        val builtIn = Profile.BUILT_IN.map { it.name }
        val user = readProfiles()
        if (user.none { Profile.nameTaken(it.name, builtIn) }) return
        val taken = (builtIn + user.map { it.name }).toMutableList()
        val active = sp.getString(KEY_ACTIVE_PROFILE, null)
        var newActive = active
        val renamed = user.map { p ->
            if (!Profile.nameTaken(p.name, builtIn)) return@map p
            val n = Profile.uniqueName(p.name, taken).also { taken += it }
            if (p.name == active) newActive = n
            p.named(n)
        }
        sp.edit().putString(KEY_PROFILES, profilesToJson(renamed)).putString(KEY_ACTIVE_PROFILE, newActive).apply()
    }

    /** Profile người dùng tạo, theo thứ tự tạo. */
    val userProfiles: List<Profile>
        get() { ensureProfiles(); return readProfiles() }

    /** Profile bàn phím đang dùng. */
    val activeProfile: Profile
        get() {
            ensureProfiles()
            val name = sp.getString(KEY_ACTIVE_PROFILE, null)
            return (Profile.BUILT_IN + readProfiles()).firstOrNull { it.name == name } ?: Profile.DEFAULT
        }

    /**
     * Ghi danh sách profile người dùng và dùng [active] trong một lần ghi: ba lớp của [active] thành bố cục của
     * bàn phím. Lớp không đổi thì SharedPreferences không báo thay đổi, nên độ lệch chạm đã học được giữ.
     * [keepTouchOffsets]: lớp chữ chỉ đổi chỗ phím, độ lệch (theo chữ) vẫn dùng được: đóng dấu bố cục mới cho nó.
     */
    fun saveProfiles(user: List<Profile>, active: Profile, keepTouchOffsets: Boolean = false, renamedFrom: String? = null) {
        val e = profilesEdit(user, active, keepTouchOffsets)
        // Đổi tên profile đang dùng cho màn ngang: profile ngang theo tên mới, cùng lần ghi để độ lệch ngang vẫn khớp
        if (renamedFrom != null && landscapeProfileName == renamedFrom) e.putString(KEY_LANDSCAPE_PROFILE, active.name)
        e.apply()
    }

    private fun profilesEdit(user: List<Profile>, active: Profile, keepTouchOffsets: Boolean): SharedPreferences.Editor {
        val e = sp.edit()
        if (keepTouchOffsets && offsetsMatchLayout()) e.putString(KEY_OFFSETS_LAYOUT, active.letters.toJson())
        return e
            .putString(KEY_PROFILES, profilesToJson(user))
            .putString(KEY_ACTIVE_PROFILE, active.name)
            .putString(KEY_LAYOUT, active.letters.toJson())
            .putString(KEY_SWIPE_GRID, gridsToJson(listOf(active.swipe)))
            .putString(KEY_SYMBOL_PAGES, gridsToJson(active.symbols))
    }

    private fun readProfiles(): List<Profile> = sp.getString(KEY_PROFILES, null)?.let { json ->
        runCatching {
            val a = JSONArray(json)
            (0 until a.length()).mapNotNull { i ->
                // Một profile hỏng (ba lớp khác kiểu lưới…) không làm mất cả danh sách
                runCatching {
                    val o = a.getJSONObject(i)
                    val letters = LayoutModel.fromJson(o.getString("letters"))?.takeIf { it.validate() == null } ?: return@mapNotNull null
                    val swipe = gridsFromJson(o.getString("swipe"), 1)?.single() ?: return@mapNotNull null
                    val symbols = gridsFromJson(o.getString("symbols"), 2) ?: return@mapNotNull null
                    Profile(o.getString("name"), letters, swipe, symbols).reconciled()
                }.getOrNull()
            }
        }.getOrNull()
    } ?: emptyList()

    private fun profilesToJson(list: List<Profile>): String = JSONArray(list.map { p ->
        JSONObject().put("name", p.name).put("letters", p.letters.toJson())
            .put("swipe", gridsToJson(listOf(p.swipe))).put("symbols", gridsToJson(p.symbols))
    }).toString()

    var recentEmoji: List<String>
        get() = sp.getString(KEY_RECENT_EMOJI, "")!!.split('\u001F').filter { it.isNotEmpty() }
        set(v) = sp.edit().putString(KEY_RECENT_EMOJI, v.take(32).joinToString("\u001F")).apply()

    fun telexConfig(): TelexConfig = TelexConfig(
        newToneStyle = newToneStyle,
        lAsGrave = lAsGrave,
        englishFallback = englishFallback,
    )

    companion object {
        const val KEY_COLLAPSED_SETTINGS_SECTIONS = "collapsed_settings_sections"
        const val KEY_NEW_TONE_STYLE = "new_tone_style"
        const val KEY_L_GRAVE = "l_as_grave"
        const val KEY_EN_FALLBACK = "english_fallback"
        const val KEY_HAPTIC = "haptic"
        const val KEY_SOUND = "sound"
        const val KEY_THEME = "theme"
        const val KEY_ACCENT = "accent"
        const val KEY_EXTRA_BOTTOM = "extra_bottom_dp"
        const val KEY_FALLBACK_PKGS = "fallback_packages"
        const val KEY_EN_PKGS = "english_packages"
        const val KEY_LAYOUT = "layout_json"
        const val KEY_CUSTOM = "custom_keys"
        const val KEY_SWIPE_GRID = "swipe_grid"
        const val KEY_SYMBOL_PAGES = "symbol_pages"
        const val KEY_RECENT_EMOJI = "recent_emoji"
        private const val LEGACY_PRESETS = "layout_presets"
        const val KEY_PROFILES = "profiles"
        const val KEY_ACTIVE_PROFILE = "active_profile"
        const val KEY_MODELS_VERSION = "models_version"
        const val KEY_ONE_HANDED = "one_handed"
        const val KEY_SKIN_TONE = "skin_tone"
        const val KEY_EMOJI_GENDER = "emoji_gender"
        const val KEY_CLIPBOARD = "clipboard_history"
        const val KEY_CLIPBOARD_SUGGESTIONS = "clipboard_suggestions"
        const val KEY_SHORTCUTS = "shortcuts"
        const val KEY_PREDICTIONS = "predictions"
        const val KEY_CONTACTS = "remember_contacts"
        const val KEY_GLIDE = "glide_typing"
        const val KEY_INCOGNITO = "incognito"
        const val KEY_AUTO_CAP = "auto_capitalize"
        const val KEY_DYNAMIC_ZONES = "dynamic_hit_zones"
        const val KEY_LEARN_OFFSETS = "learn_touch_offsets"
        const val KEY_TOUCH_OFFSETS = "touch_offsets"
        const val KEY_OFFSETS_LAYOUT = "touch_offsets_layout"
        const val KEY_TOUCH_OFFSETS_LAND = "touch_offsets_landscape"
        const val KEY_OFFSETS_LAND_LAYOUT = "touch_offsets_landscape_layout"
        const val KEY_LANDSCAPE_PROFILE = "landscape_profile"
        const val KEY_SPLIT_LANDSCAPE = "split_landscape"
        const val KEY_SWIPE_DP = "swipe_threshold_dp"
        const val KEY_HOLD_MS = "hold_ms"
        const val KEY_LONG_PRESS_MS = "long_press_ms"
        const val KEY_STEP_DP = "step_dp"
        const val KEY_DRAG_REARRANGE = "drag_rearrange"
        const val KEY_DOUBLE_TAP_MS = "double_tap_ms"
        const val KEY_WELCOME_DONE = "welcome_done"

        /** Dữ liệu học theo máy và trạng thái màn chào: không sao lưu. */
        private val NOT_BACKED_UP = setOf(
            KEY_TOUCH_OFFSETS, KEY_OFFSETS_LAYOUT, KEY_TOUCH_OFFSETS_LAND, KEY_OFFSETS_LAND_LAYOUT, KEY_WELCOME_DONE,
        )

        val DEFAULT_FALLBACK_PKGS: Set<String> = setOf("com.zing.zalo", "com.facebook.orca")

        /** Khoá → kiểu được phép khi khôi phục (sai kiểu sẽ làm getter ném ClassCastException). */
        val KNOWN_TYPES: Map<String, kotlin.reflect.KClass<*>> = mapOf(
            KEY_COLLAPSED_SETTINGS_SECTIONS to Set::class,
            KEY_NEW_TONE_STYLE to Boolean::class, KEY_L_GRAVE to Boolean::class, KEY_EN_FALLBACK to Boolean::class,
            KEY_HAPTIC to Boolean::class, KEY_SOUND to Boolean::class, KEY_THEME to String::class, KEY_ACCENT to String::class,
            KEY_EXTRA_BOTTOM to Int::class, KEY_FALLBACK_PKGS to Set::class, KEY_EN_PKGS to Set::class, KEY_LAYOUT to String::class,
            KEY_CUSTOM to String::class, KEY_RECENT_EMOJI to String::class,
            KEY_SWIPE_DP to Int::class, KEY_HOLD_MS to Int::class, KEY_LONG_PRESS_MS to Int::class,
            KEY_STEP_DP to Int::class, KEY_DOUBLE_TAP_MS to Int::class,
            KEY_PREDICTIONS to Boolean::class, KEY_CONTACTS to Boolean::class, KEY_GLIDE to Boolean::class, KEY_INCOGNITO to Boolean::class,
            KEY_DYNAMIC_ZONES to Boolean::class, KEY_LEARN_OFFSETS to Boolean::class,
            KEY_ONE_HANDED to Int::class, KEY_SKIN_TONE to Int::class, KEY_EMOJI_GENDER to Int::class, KEY_CLIPBOARD to Boolean::class,
            KEY_CLIPBOARD_SUGGESTIONS to Boolean::class,
            KEY_SHORTCUTS to String::class, KEY_AUTO_CAP to Boolean::class,
            KEY_SWIPE_GRID to String::class, KEY_SYMBOL_PAGES to String::class,
            KEY_PROFILES to String::class, KEY_ACTIVE_PROFILE to String::class,
            KEY_DRAG_REARRANGE to Boolean::class,
            KEY_LANDSCAPE_PROFILE to String::class, KEY_SPLIT_LANDSCAPE to Boolean::class,
        )
    }
}
