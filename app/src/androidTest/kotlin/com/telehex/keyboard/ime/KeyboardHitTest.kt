@file:Suppress("DEPRECATION")

package com.telehex.keyboard.ime

import android.test.InstrumentationTestCase
import android.os.SystemClock
import android.view.MotionEvent
import com.telehex.layout.HexGeometry
import com.telehex.layout.KeyCode
import com.telehex.layout.Profile
import com.telehex.telex.TelexConfig
import java.util.concurrent.FutureTask

class KeyboardHitTest : InstrumentationTestCase() {
    private fun onMain(block: () -> Unit) {
        val task = FutureTask { block() }
        instrumentation.runOnMainSync(task)
        task.get()
    }

    fun testSwappedKeyCentersIgnoreLearnedOffsets() {
        onMain {
            for (function in listOf(KeyCode.BACKSPACE, KeyCode.NUMBERS)) {
                val original = Profile.DEFAULT
                val profile = original.swapLetters(original.letters.find("a")!!, original.letters.find(function)!!)
                for (hand in 0..2) {
                    val view = KeyboardView(instrumentation.targetContext)
                    view.oneHanded = hand
                    view.keys = KeyPage.build(profile.letters, Mode.ABC, 1, TelexConfig(), profile.swipe, profile.symbols, "↵")
                    view.layout(0, 0, 1080, view.expectedHeight(1080))
                    val g = HexGeometry(1080f, view.dp(8f), view.dp(6f), view.dp(3f), if (hand == 0) 1f else .8f, hand == 2)
                    for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) {
                        view.touchOffsets = view.keys.filter { it.isLetter }.associate {
                            it.code to floatArrayOf(sx * g.w * .4f, sy * g.w * .4f)
                        }.toMutableMap()
                        for (key in view.keys) {
                            val center = view.centerOf(key)!!
                            assertEquals("${key.code}, $function, hand=$hand, offset=$sx/$sy", key.code, view.keyAt(center.x, center.y)?.code)
                        }
                    }
                }
            }
        }
    }

    fun testSplitLandscapeKeysAndGap() = onMain {
        val ctx = instrumentation.targetContext
        for (profile in listOf(Profile.QWERTY, Profile.QWERTY_NUM)) {
            val view = KeyboardView(ctx)
            val screenH = view.dp(411f)
            view.landscape = KeyboardView.LandscapeLayout(screenH, view.dp(44f), split = true)
            view.keys = KeyPage.build(profile.letters, Mode.ABC, 1, TelexConfig(), profile.swipe, profile.symbols, "↵")
            val w = view.dp(914f).toInt()
            val h = view.expectedHeight(w)
            view.layout(0, 0, w, h)
            // Thanh gợi ý + lưới không quá ~55% chiều cao màn
            assertTrue("${profile.name}: $h", h + view.dp(44f) <= screenH * 0.56f)
            for (key in view.keys) {
                val c = view.centerOf(key)!!
                assertEquals("${profile.name} ${key.code}", key.code, view.keyAt(c.x, c.y)?.code)
            }
            val t = view.centerOf(view.keys.first { it.code == "t" })!!
            val y = view.centerOf(view.keys.first { it.code == "y" })!!
            assertTrue("chia đôi", y.x - t.x > view.dp(300f))
            // Giữa khoảng trống: hàng chữ bỏ qua, hàng phím cách vẫn là phím cách
            assertNull(view.keyAt(w / 2f, t.y))
            val space = view.keys.first { it.cells.size > 1 }
            assertEquals(space.code, view.keyAt(w / 2f, view.centerOf(space)!!.y)?.code)
        }
    }

    fun testNearbyLetterSwapsCannotActivateFunctionsAtTheirEdges() = onMain {
        for ((a, b) in listOf("q" to "w", "o" to "p")) {
            val profile = Profile.DEFAULT.swapLetters(Profile.DEFAULT.letters.find(a)!!, Profile.DEFAULT.letters.find(b)!!)
            val view = KeyboardView(instrumentation.targetContext)
            view.keys = KeyPage.build(profile.letters, Mode.ABC, 1, TelexConfig(), profile.swipe, profile.symbols, "↵")
            view.layout(0, 0, 1080, view.expectedHeight(1080))
            val g = HexGeometry(1080f, view.dp(8f), view.dp(6f), view.dp(3f))
            for (sx in listOf(-1, 1)) for (sy in listOf(-1, 1)) {
                view.touchOffsets = view.keys.filter { it.isLetter }.associate {
                    it.code to floatArrayOf(sx * g.w * .4f, sy * g.w * .4f)
                }.toMutableMap()
                for (r in 0..4) for (c in 0..6) {
                    val physical = view.keys.first { r to c in it.cells }
                    for (dx in listOf(-.3f, 0f, .3f)) for (dy in listOf(-.3f, 0f, .3f)) {
                        val actual = view.keyAt(g.centerX(r, c) + dx * g.w, g.centerY(r) + dy * g.w)!!
                        if (physical.isLetter) assertTrue("${physical.code} became ${actual.code}", actual.isLetter)
                        else assertEquals(physical.code, actual.code)
                    }
                }
            }
        }
    }

    fun testDragUsesVisibleCellAndReleasePosition() {
        lateinit var view: KeyboardView
        var swapped: Pair<String, String>? = null
        lateinit var g: HexGeometry
        onMain {
            val p = Profile.DEFAULT
            view = KeyboardView(instrumentation.targetContext)
            view.keys = KeyPage.build(p.letters, Mode.ABC, 1, TelexConfig(), p.swipe, p.symbols, "↵")
            view.layout(0, 0, 1080, view.expectedHeight(1080))
            g = HexGeometry(1080f, view.dp(8f), view.dp(6f), view.dp(3f))
            view.hapticEnabled = false
            view.canLift = { it.isLetter }
            view.dragHoldMs = 1
            view.validNextLetter = { it == 'g' }
            view.listener = object : KeyboardView.Listener {
                override fun onKeyDown(key: Key) {}
                override fun onKeyMove(key: Key, dx: Float, dy: Float, dt: Long) {}
                override fun onKeyUp(key: Key, gesture: Gesture, dx: Float, dy: Float, dt: Long) { fail("Drag typed ${key.code}") }
                override fun onKeyCancel(key: Key) {}
                override fun onKeySwap(from: Key, to: Key) { swapped = from.code to to.code }
            }
        }
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) = onMain {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0)
            try { view.onTouchEvent(event) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, g.centerX(2, 0), g.centerY(2))
        // Detached views queue postDelayed until attachment, so run the same lift callback directly.
        onMain {
            val field = KeyboardView::class.java.getDeclaredField("liftKey").apply { isAccessible = true }
            (field.get(view) as Runnable).run()
        }
        // This point is visibly R, but dynamic zones choose the valid G during normal typing.
        send(MotionEvent.ACTION_MOVE, g.centerX(1, 2) + g.w * .45f, g.centerY(1))
        send(MotionEvent.ACTION_UP, g.centerX(1, 2) + g.w * .45f, g.centerY(1))
        assertEquals("a" to "r", swapped)
        swapped = null
        send(MotionEvent.ACTION_DOWN, g.centerX(2, 0), g.centerY(2))
        onMain {
            val field = KeyboardView::class.java.getDeclaredField("liftKey").apply { isAccessible = true }
            (field.get(view) as Runnable).run()
        }
        send(MotionEvent.ACTION_MOVE, g.centerX(1, 2), g.centerY(1))
        send(MotionEvent.ACTION_UP, g.centerX(1, 3), g.centerY(1))
        assertEquals("a" to "g", swapped)
    }

    fun testStationaryHoldNeverSwapsAdaptiveSource() = onMain {
        for (dynamic in listOf(false, true)) {
            val p = Profile.DEFAULT
            val view = KeyboardView(instrumentation.targetContext)
            view.keys = KeyPage.build(p.letters, Mode.ABC, 1, TelexConfig(), p.swipe, p.symbols, "↵")
            view.layout(0, 0, 1080, view.expectedHeight(1080))
            val g = HexGeometry(1080f, view.dp(8f), view.dp(6f), view.dp(3f))
            view.hapticEnabled = false
            view.canLift = { it.isLetter }
            if (dynamic) view.validNextLetter = { it == 'g' }
            else view.touchOffsets = mutableMapOf("r" to floatArrayOf(-g.w * .2f, 0f))
            val x = g.centerX(1, 2) + g.w * .45f
            val y = g.centerY(1)
            assertEquals("g", view.keyAt(x, y)?.code)
            var lifted: String? = null
            var typed: String? = null
            view.listener = object : KeyboardView.Listener {
                override fun onKeyDown(key: Key) {}
                override fun onKeyMove(key: Key, dx: Float, dy: Float, dt: Long) {}
                override fun onKeyUp(key: Key, gesture: Gesture, dx: Float, dy: Float, dt: Long) {
                    assertEquals(Gesture.LONG_PRESS, gesture)
                    typed = key.code
                }
                override fun onKeyCancel(key: Key) {}
                override fun onKeyLift(key: Key) { lifted = key.code }
                override fun onKeySwap(from: Key, to: Key) { fail("Stationary hold swapped ${from.code}/${to.code}") }
            }
            val start = SystemClock.uptimeMillis()
            fun send(action: Int, dt: Long) {
                val event = MotionEvent.obtain(start, start + dt, action, x, y, 0)
                try { view.onTouchEvent(event) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN, 0)
            val field = KeyboardView::class.java.getDeclaredField("liftKey").apply { isAccessible = true }
            (field.get(view) as Runnable).run()
            send(MotionEvent.ACTION_MOVE, 850)
            send(MotionEvent.ACTION_UP, 900)
            assertEquals("r", lifted)
            assertEquals("g", typed)
        }
    }

    fun testAnhAfterEditingBothLayersAndLandingBeside123() = onMain {
        val original = Profile.DEFAULT
        val beside123 = original.swapLetters(original.letters.find(KeyCode.NUMBERS)!!, 1 to 0)
        val profile = beside123.swapLetters(beside123.letters.find("a")!!, 1 to 1)
            .swapSymbols(0, 0 to 0, 0 to 1)
        val view = KeyboardView(instrumentation.targetContext)
        fun show(mode: Mode) {
            view.keys = KeyPage.build(profile.letters, mode, 1, TelexConfig(), profile.swipe, profile.symbols, "↵")
        }
        show(Mode.ABC)
        view.layout(0, 0, 1080, view.expectedHeight(1080))
        show(Mode.SYMBOLS)
        show(Mode.ABC)
        view.hapticEnabled = false
        val typed = mutableListOf<String>()
        view.listener = object : KeyboardView.Listener {
            override fun onKeyDown(key: Key) {}
            override fun onKeyMove(key: Key, dx: Float, dy: Float, dt: Long) {}
            override fun onKeyUp(key: Key, gesture: Gesture, dx: Float, dy: Float, dt: Long) { typed += key.code }
            override fun onKeyCancel(key: Key) {}
        }
        val a = view.centerOf(view.keys.first { it.code == "a" })!!
        val numbers = view.centerOf(view.keys.first { it.code == KeyCode.NUMBERS })!!
        val boundary = (a.x + numbers.x) / 2
        assertEquals(KeyCode.NUMBERS, view.keyAt(boundary - view.dp(2f), a.y)?.code)
        assertEquals("a", view.keyAt(boundary + view.dp(2f), a.y)?.code)
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(start, start + if (action == MotionEvent.ACTION_UP) 40 else 0, action, x, y, 0)
            try { view.onTouchEvent(event) } finally { event.recycle() }
        }
        // The thumb rolls 4dp across the boundary before lifting inside A.
        send(MotionEvent.ACTION_DOWN, boundary - view.dp(2f), a.y)
        send(MotionEvent.ACTION_UP, boundary + view.dp(2f), a.y)
        for (code in listOf("n", "h")) {
            val c = view.centerOf(view.keys.first { it.code == code })!!
            send(MotionEvent.ACTION_DOWN, c.x, c.y)
            send(MotionEvent.ACTION_UP, c.x, c.y)
        }
        assertEquals(listOf("a", "n", "h"), typed)
    }

    fun testLandingFrom123OnLetterKeepsIntentionalFunctionGestures() = onMain {
        val p = Profile.DEFAULT
        val view = KeyboardView(instrumentation.targetContext)
        view.keys = KeyPage.build(p.letters, Mode.ABC, 1, TelexConfig(), p.swipe, p.symbols, "↵")
        view.layout(0, 0, 1080, view.expectedHeight(1080))
        view.hapticEnabled = false
        view.touchOffsets = mutableMapOf()
        val g = HexGeometry(1080f, view.dp(8f), view.dp(6f), view.dp(3f))
        // 123 sát mép trái hàng W, W ngay bên phải
        val numbers = view.centerOf(view.keys.first { it.code == KeyCode.NUMBERS })!!
        val w = view.centerOf(view.keys.first { it.code == "w" })!!
        val boundary = (numbers.x + w.x) / 2
        var result: Pair<String, Gesture>? = null
        view.listener = object : KeyboardView.Listener {
            override fun onKeyDown(key: Key) {}
            override fun onKeyMove(key: Key, dx: Float, dy: Float, dt: Long) {}
            override fun onKeyUp(key: Key, gesture: Gesture, dx: Float, dy: Float, dt: Long) { result = key.code to gesture }
            override fun onKeyCancel(key: Key) {}
        }
        val start = SystemClock.uptimeMillis()
        fun touch(x: Float, y: Float, upX: Float = x, upY: Float = y, duration: Long = 40) {
            for ((action, dt, point) in listOf(
                Triple(MotionEvent.ACTION_DOWN, 0L, x to y),
                Triple(MotionEvent.ACTION_UP, duration, upX to upY),
            )) {
                val event = MotionEvent.obtain(start, start + dt, action, point.first, point.second, 0)
                try { view.onTouchEvent(event) } finally { event.recycle() }
            }
        }
        touch(boundary - view.dp(2f), w.y, boundary + view.dp(2f), w.y)
        assertEquals("w" to Gesture.TAP, result)
        // The recovered letter learns the release position, not the point inside 123.
        assertEquals((boundary + view.dp(2f) - w.x).coerceIn(-g.w * .4f, g.w * .4f) * .08f,
            view.touchOffsets!!["w"]!![0], .001f)
        for (code in listOf(KeyCode.NUMBERS, KeyCode.EMOJI)) {
            val c = view.centerOf(view.keys.first { it.code == code })!!
            touch(c.x, c.y)
            assertEquals(code to Gesture.TAP, result)
            touch(c.x, c.y, duration = 600)
            assertEquals(code to Gesture.LONG_PRESS, result)
        }
        val emoji = view.centerOf(view.keys.first { it.code == KeyCode.EMOJI })!!
        touch(emoji.x, emoji.y, upY = emoji.y + view.dp(30f))
        assertEquals(KeyCode.EMOJI to Gesture.SWIPE_DOWN, result)
        // A letter tap ending across the boundary must not become a function.
        touch(boundary + view.dp(2f), w.y, boundary - view.dp(2f), w.y)
        assertEquals("w" to Gesture.TAP, result)
    }
}
