package com.telehex.keyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.media.AudioManager
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.telehex.layout.GridSpec
import com.telehex.layout.KeyCode
import com.telehex.layout.GridPoint
import com.telehex.layout.KeyGeometry
import com.telehex.layout.Landscape
import com.telehex.layout.SplitSpec
import com.telehex.layout.TouchGrid
import com.telehex.layout.TouchHit
import com.telehex.layout.TouchModel
import com.telehex.telex.predict.GlideDecoder.Point
import kotlin.math.hypot

/**
 * Bàn phím vẽ bằng Canvas với `Path` dựng sẵn cho mỗi phím, cache lại khi kích thước đổi. Kiểu lưới (tổ ong hay
 * truyền thống) suy ra từ các ô của [keys].
 */
open class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onKeyDown(key: Key)
        fun onKeyMove(key: Key, dx: Float, dy: Float, dt: Long)
        fun onKeyUp(key: Key, gesture: Gesture, dx: Float, dy: Float, dt: Long)
        fun onKeyCancel(key: Key)
        fun onMultiTouchStart() {}
        fun onTwoFinger(gesture: Gesture) {}
        fun onGlide(points: List<Point>, centers: Map<Char, Point>) {}
        /** Giữ đủ lâu: [key] nhấc lên, sẵn sàng kéo sang phím khác. */
        fun onKeyLift(key: Key) {}
        /** Kéo [from] thả lên [to]: đổi chỗ hai phím. Không phím nào được gõ. */
        fun onKeySwap(from: Key, to: Key) {}
    }

    var listener: Listener? = null

    /** Chỉ bật ở lớp chữ tiếng Việt, ngoài ô mật khẩu/tìm emoji. */
    var canGlide: (() -> Boolean)? = null
    private var glide: GlideTrace? = null
    private var glidePointer = -1
    private var glideLast: Point? = null
    private val glidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun cancelGlide() {
        glide = null
        glidePointer = -1
        glideLast = null
        invalidate()
    }

    var theme: Theme = Theme.LIGHT
        set(value) { field = value; invalidate() }

    var keys: List<Key> = emptyList()
        set(value) {
            if (field != value) cancelTouches()
            field = value
            val newSpec = specOf(value)
            val bridged = newSpec?.let { sp -> Landscape.bridgedRows(sp, value.map { it.cells }) } ?: emptySet()
            if (bridged != bridgedRows) {
                bridgedRows = bridged
                if (newSpec == spec && width > 0 && landscape?.split == true) geometry = makeGeometry(width.toFloat())
            }
            newSpec?.takeIf { it != spec }?.let { s ->
                spec = s
                if (width > 0) geometry = makeGeometry(width.toFloat())
                requestLayout() // đổi kiểu lưới thì đổi chiều cao
            }
            rebuild(); invalidate()
        }

    /** Kiểu lưới của các phím đang vẽ. */
    private var spec: GridSpec = GridSpec.HEX7

    /** Hàng có phím nối liền qua khoảng giữa khi chia đôi ([Landscape.bridgedRows]). */
    private var bridgedRows: Set<Int> = emptySet()

    /**
     * Bàn phím màn ngang: [screenHeightPx] chiều cao màn, [chromePx] phần trên lưới (thanh gợi ý), [split] chia đôi.
     * null = màn dọc.
     */
    data class LandscapeLayout(val screenHeightPx: Float, val chromePx: Float, val split: Boolean)

    /** Màn ngang: lưới chữ nhật thấp theo chiều cao màn ([Landscape.rowPitch]), chia đôi nếu bật; bỏ chế độ một tay. */
    var landscape: LandscapeLayout? = null
        set(value) {
            if (field == value) return
            field = value
            if (width > 0) { geometry = makeGeometry(width.toFloat()); rebuild(); invalidate() }
            requestLayout()
        }

    private fun specOf(keys: List<Key>): GridSpec? {
        val sizes = IntArray(keys.maxOfOrNull { k -> k.cells.maxOf { it.first } }?.plus(1) ?: return null)
        for (k in keys) for ((r, c) in k.cells) sizes[r] = maxOf(sizes[r], c + 1)
        return GridSpec.of(sizes.toList())
    }

    /** Nhãn chữ cái viết hoa (chữ sắp gõ sẽ hoa) hay thường, như Gboard. */
    var shifted: Boolean = true
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Đang khoá chữ hoa (vuốt lên phím cách): phím cách ghi "⇪ HOA" thay cho "cách". */
    var capsLock: Boolean = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Chế độ EN (Telex tắt): phím cách ghi thêm "EN". */
    var english: Boolean = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Phím đang mờ đi (ví dụ chế độ con trỏ). */
    var dimmed: Boolean = false
        set(value) { field = value; invalidate() }

    /** 0 = tắt, 1 = dồn trái, 2 = dồn phải (lưới ~80%). */
    var oneHanded: Int = 0
        set(value) { field = value; if (width > 0) { geometry = makeGeometry(width.toFloat()); rebuild(); invalidate() } }

    private fun makeGeometry(w: Float, spec: GridSpec = this.spec): KeyGeometry {
        val land = landscape?.takeIf { Landscape.allows(spec) }
            ?: return KeyGeometry.of(spec, w, padFor(spec), topPx, gapPx, dp(MAX_ROW_DP), if (oneHanded == 0) 1f else 0.8f, oneHanded == 2)
        val pitch = Landscape.rowPitch(land.screenHeightPx, land.chromePx + topPx + bottomPx, spec.rows, dp(1f))
        val split = if (land.split) SplitSpec(dp(Landscape.MAX_SPLIT_KEY), bridgedRows) else null
        return KeyGeometry.of(spec, w, padFor(spec), topPx, gapPx, pitch, split = split)
    }

    /**
     * Lề hai bên lưới. Phím chữ nhật đã có khe riêng nên lề chỉ 2dp như Gboard (8dp làm phím hẹp và thấp hơn ~3%);
     * lục giác ở mép lệch ½ ô cần lề rộng hơn.
     */
    private fun padFor(spec: GridSpec): Float = if (spec.shape == GridSpec.Shape.RECT) rectPadPx else padPx

    var hapticEnabled: Boolean = true
    var soundEnabled: Boolean = false
    private val audio by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private class Drawn(val key: Key, val path: Path, val center: PointF)

    private var geometry: KeyGeometry? = null
    private var drawn: List<Drawn> = emptyList()
    private val cellToKey = HashMap<Pair<Int, Int>, Key>()
    private val pressed = HashMap<Int, Key>()

    private val padPx = dp(8f)
    private val rectPadPx = dp(2f)
    private val topPx = dp(6f)
    private val bottomPx = dp(6f)
    private val gapPx = dp(3f)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    /** Icon phím (drawable đã mutate), tô màu lúc vẽ. */
    private val icons = HashMap<Int, android.graphics.drawable.Drawable>()

    private fun drawIcon(canvas: Canvas, res: Int, cx: Float, cy: Float, size: Float, color: Int) {
        val d = icons.getOrPut(res) { context.getDrawable(res)!!.mutate() }
        val h = size / 2
        d.setBounds((cx - h).toInt(), (cy - h).toInt(), (cx + h).toInt(), (cy + h).toInt())
        d.setTint(color)
        d.draw(canvas)
    }

    private val gestures = GestureDetector(threshold = dp(24f))

    private val downPoints = HashMap<Int, FloatArray>()

    private val gestureListener = object : GestureDetector.Listener {
        override fun onDown(pointerId: Int, key: Key?) {
            key ?: return
            pressed[pointerId] = key
            lastDown?.let { downPoints[pointerId] = it }
            val liftSource = lastDown?.let { keyAtPosition(it[0], it[1]) } ?: key
            if (gestures.activeCount == 1 && canLift?.invoke(liftSource) == true) {
                drag = Drag(pointerId, liftSource, lastDown?.get(0) ?: 0f, lastDown?.get(1) ?: 0f)
                postDelayed(liftKey, dragHoldMs)
            }
            if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (soundEnabled) audio.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.5f)
            listener?.onKeyDown(key)
            if (gestures.activeCount == 1 && key.isLetter && canGlide?.invoke() == true) {
                val down = lastDown
                val w = geometry?.w
                if (down != null && w != null && w > 0) {
                    val p = Point(down[0] / w, down[1] / w)
                    glide = GlideTrace(p, key.code[0])
                    glidePointer = pointerId
                    glideLast = p
                }
            }
            invalidate()
        }

        override fun onMove(pointerId: Int, key: Key?, dx: Float, dy: Float, dt: Long) {
            key ?: return
            listener?.onKeyMove(key, dx, dy, dt)
        }

        override fun onUp(pointerId: Int, key: Key?, gesture: Gesture, dx: Float, dy: Float, dt: Long) {
            pressed.remove(pointerId)
            invalidate()
            val down = downPoints.remove(pointerId)
            key ?: return
            // Ngón cái có thể chạm mép nút chức năng rồi lăn sang chữ trước khi nhấc.
            // Lần chạm ngắn kết thúc trên chữ phải gõ chữ đó, không bật 123/☺ đã chạm lúc đầu.
            // ⌫ và ⇧ nằm sát chữ: chạm lệch vẫn là ⌫ / ⇧, không thành chữ bên cạnh
            val released = if (gesture == Gesture.TAP && down != null &&
                KeyCode.isFunction(key.code) && !key.isSpace && key.code != KeyCode.BACKSPACE && key.code != KeyCode.SHIFT) {
                keyAtPosition(down[0] + dx, down[1] + dy)?.takeIf { it.isLetter } ?: key
            } else key
            if (gesture == Gesture.TAP && down != null) {
                if (released != key) learnOffset(released, down[0] + dx, down[1] + dy)
                else learnOffset(key, down[0], down[1])
            }
            listener?.onKeyUp(released, gesture, dx, dy, dt)
        }

        override fun onCancel(pointerId: Int) {
            downPoints.remove(pointerId)
            pressed.remove(pointerId)?.let { listener?.onKeyCancel(it) }
            invalidate()
        }

        override fun onMultiTouchStart() { cancelDrag(); cancelGlide(); listener?.onMultiTouchStart() }
        override fun onTwoFinger(gesture: Gesture) { listener?.onTwoFinger(gesture) }
    }

    /**
     * Giữ lâu một phím rồi kéo để đổi chỗ ngay trên bàn phím: trả true cho phím nhấc lên được (phím ký tự).
     * null = tắt.
     */
    var canLift: ((Key) -> Boolean)? = null

    /** Phím thả lên được (đổi chỗ với phím đang kéo), kể cả phím chức năng. */
    var canDrop: (Key) -> Boolean = { true }

    /** Giữ yên bao lâu (ms) thì phím nhấc lên. */
    var dragHoldMs: Long = 800L

    /**
     * Phím đang giữ chờ nhấc ([lifted] = false) hoặc đã nhấc và đang kéo. [left]: ngón đã rời phím gốc;
     * chưa rời thì nhả ra vẫn là long-press bình thường của phím đó.
     */
    private class Drag(val pointerId: Int, val key: Key, val downX: Float, val downY: Float) {
        var lifted = false
        var left = false
        var x = downX
        var y = downY
        var over: Key? = null
    }

    private var drag: Drag? = null

    /**
     * Đã huỷ một phím đang kéo vì ngón thứ hai chạm xuống: bỏ qua mọi sự kiện tới khi nhấc hết ngón, để ngón
     * thứ hai không thành một lần chạm một ngón mới (gõ phím, giữ phím cách di con trỏ, nhấc phím khác).
     */
    private var swallowUntilUp = false

    private val liftKey = Runnable {
        val d = drag ?: return@Runnable
        if (gestures.activeCount != 1) { drag = null; return@Runnable }
        d.lifted = true
        cancelGlide()
        parent?.requestDisallowInterceptTouchEvent(true)
        if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        listener?.onKeyLift(d.key)
        invalidate()
    }

    /** Bỏ phím đang chờ nhấc hoặc đang kéo; không đổi chỗ gì. */
    private fun cancelDrag() {
        removeCallbacks(liftKey)
        if (drag?.lifted == true) invalidate()
        drag = null
    }

    /**
     * Phím đang chờ nhấc: vuốt đi hay chạm thêm ngón thì huỷ. Phím đã nhấc: tự xử lý pointer của nó thay cho
     * [gestures]. @return true nếu đã xử lý sự kiện (không chuyển cho [gestures]).
     */
    private fun handleDrag(event: MotionEvent): Boolean {
        val d = drag ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Ngón thứ hai chạm xuống: huỷ kéo. Chưa nhấc thì để [gestures] xử lý hai ngón như thường;
                // đã nhấc thì phím đó không được gõ và cả cử chỉ bị bỏ
                cancelDrag()
                if (!d.lifted) return false
                abandonPointer(d)
                swallowUntilUp = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val i = event.findPointerIndex(d.pointerId)
                if (i < 0) return false
                val x = event.getX(i); val y = event.getY(i)
                if (!d.lifted) {
                    // Vuốt đi trước khi kịp nhấc: là cử chỉ vuốt, không kéo
                    if (hypot(x - d.downX, y - d.downY) > gestures.threshold) cancelDrag()
                    return false
                }
                d.x = x; d.y = y
                val k = keyAtPosition(x, y)
                if (k != d.key) d.left = true
                d.over = k?.takeIf { it != d.key && canDrop(it) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) != d.pointerId) return false
                if (!d.lifted) { cancelDrag(); return false }
                val i = event.actionIndex
                val target = keyAtPosition(event.getX(i), event.getY(i))
                if (target != d.key) d.left = true
                if (!d.left) { cancelDrag(); return false }
                val to = target?.takeIf { it != d.key && canDrop(it) }
                abandonPointer(d)
                cancelDrag()
                if (to != null) listener?.onKeySwap(d.key, to)
                return true
            }
            MotionEvent.ACTION_CANCEL -> { cancelDrag(); return false }
        }
        return false
    }

    /** Pointer của phím đã nhấc không còn là một lần gõ: [gestures] quên nó, bỏ tô "đang nhấn". */
    private fun abandonPointer(d: Drag) {
        gestures.drop(d.pointerId)
        downPoints.remove(d.pointerId)
        pressed.remove(d.pointerId)?.let { listener?.onKeyCancel(it) }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelTouches()
        super.onDetachedFromWindow()
    }

    /** Không để phím/cử chỉ đang dở của bố cục hoặc ô nhập cũ chạy ở lần gõ tiếp theo. */
    fun cancelTouches() {
        cancelDrag()
        cancelGlide()
        gestures.cancel(gestureListener)
        downPoints.clear(); pressed.clear()
        lastDown = null
        swallowUntilUp = true
        invalidate()
    }

    /** Ngưỡng vuốt (px) và long-press (ms), đặt từ Cài đặt. */
    fun setThresholds(swipePx: Float, longPressMs: Long) {
        gestures.threshold = swipePx
        gestures.longPressMs = longPressMs
    }

    /** Khoảng cách từ tâm phím cách tới mép trái lưới (px); âm. */
    fun spaceLeftEdgeDx(): Float {
        val c = centerOf(keys.firstOrNull { it.isSpace } ?: return -Float.MAX_VALUE) ?: return -Float.MAX_VALUE
        return (geometry?.pad ?: padPx) - c.x
    }

    /** Chiều cao lưới hiện tại (px), dùng cho các bảng thay thế lưới (emoji, dialpad). */
    val gridHeightPx: Int get() = (topPx + (geometry?.gridHeight ?: 0f) + bottomPx).toInt()

    /** Chiều cao lưới sẽ có với bề rộng [widthPx] và kiểu lưới [spec], không cần đã đo hay đã có phím. */
    fun expectedHeight(widthPx: Int, spec: GridSpec = this.spec): Int =
        (topPx + makeGeometry(widthPx.toFloat(), spec).gridHeight + bottomPx).toInt()

    fun dp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private fun sp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val g = makeGeometry(w.toFloat())
        val h = (topPx + g.gridHeight + bottomPx).toInt()
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        geometry = makeGeometry(w.toFloat())
        rebuild()
    }

    private fun rebuild() {
        val g = geometry ?: return
        cellToKey.clear()
        drawn = keys.map { key ->
            for (cell in key.cells) cellToKey[cell] = key
            // Phím nhiều ô (phím cách) chiếm các ô liền nhau trên một hàng
            val (r, c) = key.cells.minBy { it.second }
            Drawn(key, g.keyShape(r, c, key.cells.size).toPath(), g.keyCenter(r, c, key.cells.size).toPointF())
        }
    }

    /** Vùng chạm động: phím chữ hợp lệ tiếp theo được nới vùng. null = tắt. */
    var validNextLetter: ((Char) -> Boolean)? = null

    /** Học độ lệch chạm theo phím (px): mã phím → (dx, dy). null = tắt. */
    var touchOffsets: MutableMap<String, FloatArray>? = null
    var onTouchOffsetsChanged: (() -> Unit)? = null

    /** Ô đang hiển thị, không bù độ lệch hay nới vùng theo âm tiết (dùng khi kéo đổi chỗ). */
    private fun keyAtPosition(x: Float, y: Float): Key? =
        geometry?.cellAt(x, y)?.let { cellToKey[it] }

    /** Lưới để nhận chạm theo [TouchModel] (dùng chung với iOS): mỗi ô một id, đo khoảng cách bằng hình học lưới. */
    private val touchGrid = object : TouchGrid {
        override fun nearest(x: Float, y: Float): List<TouchHit> =
            geometry?.nearestCells(x, y)?.map { (cell, d) -> TouchHit(cellId(cell), d) } ?: emptyList()
        override fun letterOf(id: Int): String? = cellToKey[cellOf(id)]?.takeIf { it.isLetter }?.code
        override fun centerOf(id: Int): GridPoint? = cellToKey[cellOf(id)]?.let(::centerOf)?.let { GridPoint(it.x, it.y) }
    }

    private fun cellId(cell: Pair<Int, Int>) = cell.first * 64 + cell.second
    private fun cellOf(id: Int) = id / 64 to id % 64

    /**
     * Phím được chạm, theo [TouchModel.keyAt] (quy tắc chung với iOS): phím chức năng theo hình vẽ, chạm rõ giữa phím chữ gõ
     * đúng phím, phần ngoài bù độ lệch đã học rồi áp vùng chạm động.
     */
    fun keyAt(x: Float, y: Float): Key? {
        val g = geometry ?: return null
        val offsets = touchOffsets?.mapValues { (_, o) -> GridPoint(o[0], o[1]) } ?: emptyMap()
        val check = validNextLetter
        val id = TouchModel.keyAt(touchGrid, x, y, g.w, offsets, check?.let { c -> { letter: String -> c(letter[0]) } })
        return id?.let { cellToKey[cellOf(it)] }
    }

    private fun learnOffset(key: Key, x: Float, y: Float) {
        val offsets = touchOffsets ?: return
        if (!key.isLetter) return
        val c = centerOf(key) ?: return
        val old = offsets[key.code]?.let { GridPoint(it[0], it[1]) }
        val o = TouchModel.learn(old, x, y, GridPoint(c.x, c.y), geometry?.w ?: dp(50f))
        offsets[key.code] = floatArrayOf(o.x, o.y)
        onTouchOffsetsChanged?.invoke()
    }


    /** Các phím được tô "đang nhấn" thêm từ ngoài (editor). */
    var highlighted: Set<Key> = emptySet()
        set(value) { field = value; invalidate() }

    /** Tâm của một phím đã dựng (px), hoặc null. */
    fun centerOf(key: Key): PointF? = drawn.firstOrNull { it.key == key }?.center

    /** Hook vẽ thêm lên trên lưới (ví dụ phím đang kéo). */
    protected open fun drawOverlay(canvas: Canvas) {}

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(theme.background)
        val lifted = drag?.takeIf { it.lifted }
        val pressedKeys = pressed.values + highlighted + listOfNotNull(lifted?.over)
        val labelSize = sp(20f)
        val smallSize = sp(14f)
        for (d in drawn) {
            val k = d.key
            val isShift = k.code == KeyCode.SHIFT
            // ⇧ đang bật (chữ kế tiếp hoa, hoặc khoá hoa) sáng lên như phím chữ, như iOS; nhãn ⬆ / ⇪ cho biết kiểu
            val shiftOn = isShift && (capsLock || shifted)
            fill.color = if (shiftOn) theme.bgFor(KeyKind.CONSONANT) else theme.bgFor(k.kind)
            if (dimmed) fill.alpha = 110
            canvas.drawPath(d.path, fill)
            if (k in pressedKeys) {
                fill.color = theme.pressedOverlay
                canvas.drawPath(d.path, fill)
            }
            val fg = if (shiftOn) theme.fgFor(KeyKind.CONSONANT) else theme.fgFor(k.kind)
            labelPaint.color = fg
            labelPaint.textSize = when {
                k.kind == KeyKind.FUNCTION && k.label.length > 1 -> smallSize
                k.kind == KeyKind.ENTER && k.label.length > 1 -> smallSize
                k.kind == KeyKind.SYMBOL -> labelSize
                else -> labelSize
            }
            val cx = d.center.x
            val cy = d.center.y
            val hasSub = k.sub.isNotEmpty()
            val hasHint = k.hint.isNotEmpty()
            if (k.isSpace) {
                subPaint.color = fg; subPaint.textSize = sp(11f)
                val spaceLabel = if (capsLock) "⇪ HOA" else k.sub
                canvas.drawText(if (english) "$spaceLabel · EN" else spaceLabel, cx, cy + sp(4f), subPaint)
                continue
            }
            // Nhãn chính; nếu có nhãn phụ hoặc ký tự vuốt xuống ở dưới thì nhích lên một chút
            val labelY = cy + labelPaint.textSize * 0.36f - (if (hasSub || hasHint) sp(4f) else 0f)
            val label = when {
                isShift -> if (capsLock) "⇪" else if (shifted) "⬆" else "⇧"
                k.isLetter && !shifted -> k.code
                else -> k.label
            }
            if (k.icon != 0) drawIcon(canvas, k.icon, cx, cy - (if (hasSub || hasHint) sp(4f) else 0f), sp(24f), fg)
            else canvas.drawText(label, cx, labelY, labelPaint)
            if (hasSub) {
                subPaint.color = fg; subPaint.textSize = sp(11f)
                canvas.drawText(k.sub, cx, labelY + sp(12f), subPaint)
            } else if (hasHint) {
                // Vuốt xuống thì ký tự nằm ở dưới, đúng hướng ngón tay
                hintPaint.color = theme.hintFg; hintPaint.textSize = sp(11f)
                canvas.drawText(k.hint, cx, labelY + sp(14f), hintPaint)
            }
        }
        if (lifted != null) drawFloatingKey(canvas, lifted.key, lifted.x, lifted.y)
        glide?.takeIf { it.active }?.let { trace ->
            val w = geometry?.w ?: return@let
            val path = Path()
            trace.points.forEachIndexed { i, p ->
                if (i == 0) path.moveTo(p.x * w, p.y * w) else path.lineTo(p.x * w, p.y * w)
            }
            glidePaint.color = theme.chipActiveBg
            glidePaint.alpha = 190
            glidePaint.strokeWidth = dp(5f)
            canvas.drawPath(path, glidePaint)
        }
        drawOverlay(canvas)
    }

    /** Phím đang kéo vẽ nổi phía trên ngón tay để ngón không che nhãn. */
    protected fun drawFloatingKey(canvas: Canvas, key: Key, x: Float, y: Float) {
        val cy = y - dp(40f)
        fill.color = theme.bgFor(key.kind)
        canvas.drawCircle(x, cy, dp(26f), fill)
        labelPaint.color = theme.fgFor(key.kind)
        labelPaint.textSize = sp(28f)
        canvas.drawText(if (key.isLetter && !shifted) key.code else key.label, x, cy + labelPaint.textSize * 0.36f, labelPaint)
    }

    private var lastDown: FloatArray? = null

    private fun handleGlide(event: MotionEvent): Boolean {
        val trace = glide ?: return false
        val a = event.actionMasked
        if (a == MotionEvent.ACTION_POINTER_DOWN || a == MotionEvent.ACTION_CANCEL) {
            val consumed = trace.active
            cancelGlide()
            if (consumed && a == MotionEvent.ACTION_POINTER_DOWN) swallowUntilUp = true
            return consumed
        }
        if (a != MotionEvent.ACTION_MOVE && a != MotionEvent.ACTION_UP) return false
        val i = event.findPointerIndex(glidePointer)
        val w = geometry?.w ?: return false
        if (i < 0 || w <= 0) return false
        val wasActive = trace.active
        fun sample(x: Float, y: Float) {
            val point = Point(x / w, y / w)
            val previous = glideLast ?: point
            // Nối các mẫu xa nhau để không bỏ phím khi Android gộp sự kiện MOVE.
            val steps = (previous.distance(point) / 0.15f).toInt().coerceIn(1, 128)
            for (step in 1..steps) {
                val t = step.toFloat() / steps
                val p = Point(previous.x + (point.x - previous.x) * t, previous.y + (point.y - previous.y) * t)
                // Dùng hình học thật, không dùng vùng chạm động dành cho gõ Telex từng phím.
                val key = geometry?.cellAt(p.x * w, p.y * w)?.let { cellToKey[it] }
                trace.add(p, key?.takeIf { it.isLetter }?.code?.first())
            }
            glideLast = point
        }
        for (h in 0 until event.historySize) sample(event.getHistoricalX(i, h), event.getHistoricalY(i, h))
        sample(event.getX(i), event.getY(i))
        if (trace.active && !wasActive) {
            cancelDrag()
            gestures.drop(glidePointer)
            downPoints.remove(glidePointer)
            pressed.remove(glidePointer)?.let { listener?.onKeyCancel(it) }
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        val consumed = trace.active
        if (a == MotionEvent.ACTION_UP) {
            val points = trace.points.toList()
            val centers = drawn.filter { it.key.isLetter }.associate {
                it.key.code[0] to Point(it.center.x / w, it.center.y / w)
            }
            cancelGlide()
            if (consumed) listener?.onGlide(points, centers)
        }
        if (consumed) invalidate()
        return consumed
    }

    companion object {
        /** Trần bước hàng của phím chữ nhật (dp), để màn ngang không quá cao. */
        private const val MAX_ROW_DP = 60f
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val a = event.actionMasked
        if (a == MotionEvent.ACTION_DOWN) cancelTouches()
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            val i = event.actionIndex
            lastDown = floatArrayOf(event.getX(i), event.getY(i))
        }
        if (a == MotionEvent.ACTION_DOWN) swallowUntilUp = false // cử chỉ mới: không để cờ cũ kẹt lại
        if (swallowUntilUp) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallowUntilUp = false
            return true
        }
        if (handleDrag(event)) return true
        if (handleGlide(event)) return true
        return gestures.onTouch(event, ::keyAt, gestureListener)
    }
}
