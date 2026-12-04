package com.telehex.layout

/**
 * Bàn phím màn ngang (dùng chung hai app). Màn ngang có profile riêng, chỉ dạng chữ nhật ([allows]); lưới thấp hơn khi
 * dọc ([rowPitch]) và chia đôi sát hai mép ([SplitSpec]) để ngón cái với tới mọi phím.
 * Kích thước tính theo dp (Android) hay point (iOS); [rowPitch] nhân [unit] để ra pixel.
 */
object Landscape {
    /** Thanh gợi ý + lưới + lề chiếm chừng này chiều cao màn. */
    const val HEIGHT_SHARE = 0.55f
    /** Bước hàng ngang tối thiểu / tối đa. */
    const val MIN_ROW = 34f
    const val MAX_ROW = 48f
    /** Phím rộng tối đa khi chia đôi: hai nửa nằm trong tầm ngón cái. */
    const val MAX_SPLIT_KEY = 56f
    /** Chiều cao thanh gợi ý khi ngang (dọc 52). */
    const val BAR = 44f

    /** Vùng bàn phím rộng hơn chiều cao màn. */
    fun isLandscape(width: Float, height: Float): Boolean = width > height

    /** Profile dùng được khi ngang: chỉ phím chữ nhật (tổ ong ngang quá cao). */
    fun allows(spec: GridSpec): Boolean = spec.shape == GridSpec.Shape.RECT

    /** Profile chọn được cho màn ngang: có sẵn trước, rồi profile người dùng, chỉ dạng chữ nhật. */
    fun options(user: List<Profile>): List<Profile> = (Profile.BUILT_IN + user).filter { allows(it.spec) }

    /** Profile ngang tên [name]; không còn (xoá, đổi tên, chưa chọn) thì "Truyền thống". */
    fun resolve(name: String?, user: List<Profile>): Profile = options(user).firstOrNull { it.name == name } ?: DEFAULT

    val DEFAULT: Profile get() = Profile.QWERTY

    /**
     * Bước hàng ngang: phần còn lại của [HEIGHT_SHARE] chiều cao màn [screenHeight] sau [chrome] (thanh gợi ý và lề, cùng
     * đơn vị), chia đều [rows] hàng, giữ trong [MIN_ROW]…[MAX_ROW] · [unit].
     */
    fun rowPitch(screenHeight: Float, chrome: Float, rows: Int, unit: Float = 1f): Float =
        ((screenHeight * HEIGHT_SHARE - chrome) / rows).coerceIn(MIN_ROW * unit, MAX_ROW * unit)

    /** Ô (r, c) thuộc nửa phải khi chia đôi: tâm ô quá giữa lưới (G, V có tâm đúng giữa thì ở nửa trái). */
    fun rightHalf(spec: GridSpec, r: Int, c: Int): Boolean = spec.centerX(r, c) > spec.span / 2 + 0.01f

    /** Hàng có một phím chiếm ô ở cả hai nửa (phím cách): phím đó nối liền qua khoảng giữa. */
    fun bridgedRows(spec: GridSpec, keys: List<List<Pair<Int, Int>>>): Set<Int> = keys.mapNotNullTo(HashSet()) { cells ->
        val halves = cells.map { (r, c) -> rightHalf(spec, r, c) }.toSet()
        cells.firstOrNull()?.first?.takeIf { halves.size == 2 }
    }
}

/**
 * Chia đôi lưới chữ nhật: phím rộng tối đa [maxKeyWidth] (pixel), nửa phải dời sát mép phải, khoảng trống ở giữa.
 * [bridgedRows]: hàng có phím nối liền qua khoảng giữa ([Landscape.bridgedRows]); chạm vào khoảng giữa ở hàng đó gõ
 * phím ấy, ở hàng khác thì bỏ qua nếu cách phím quá nửa ô.
 */
data class SplitSpec(val maxKeyWidth: Float, val bridgedRows: Set<Int> = emptySet())
