package com.aura.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.aura.core.model.Recorder
import kotlin.math.abs

/**
 * Records through a see-through layer: it receives each touch, names what is under the finger,
 * then repeats the gesture on the app below. Keyboard touches and password fields are not named.
 */
internal class TapRecorder(private val service: AccessibilityService) {
    private val recorder = Recorder()
    private val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val home = service.packageManager
        .resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
    private var layer: View? = null
    private var homeTapAt = 0L // when the user last tapped on the home screen
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    )

    fun open() {
        var x = 0f
        var y = 0f
        val view = View(service)
        view.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                x = e.rawX
                y = e.rawY
            } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                handle(x, y, e.rawX, e.rawY, e.eventTime - e.downTime)
            }
            true
        }
        wm.addView(view, params)
        layer = view
    }

    fun close() {
        layer?.let { runCatching { wm.removeView(it) } }
        layer = null
    }

    private fun handle(x: Float, y: Float, endX: Float, endY: Float, heldMs: Long) {
        val dx = endX - x
        val dy = endY - y
        val swipe = abs(dx) > 60 || abs(dy) > 60
        val long = !swipe && heldMs >= 500
        note(x.toInt(), y.toInt(), swipe, long, dx, dy)
        val path = Path().apply {
            moveTo(x.coerceAtLeast(0f), y.coerceAtLeast(0f))
            if (swipe) lineTo(endX.coerceAtLeast(0f), endY.coerceAtLeast(0f))
        }
        forward(path, if (swipe) heldMs.coerceIn(100L, 800L) else if (long) 800L else 50L)
    }

    private fun note(x: Int, y: Int, swipe: Boolean, long: Boolean, dx: Float, dy: Float) {
        val window = service.windows.sortedByDescending { it.layer }.firstOrNull {
            val r = Rect()
            it.getBoundsInScreen(r)
            it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && r.contains(x, y)
        } ?: return
        if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
            recorder.typed()
            return
        }
        val root = window.root ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg == home) {
            // Scrolling the home screen is not part of a script; a tap there may be an app opening.
            recorder.inApp(null)
            if (!swipe) homeTapAt = SystemClock.uptimeMillis()
            return
        }
        if (swipe) {
            val direction = if (abs(dx) > abs(dy)) {
                if (dx > 0) "right" else "left"
            } else {
                if (dy > 0) "down" else "up"
            }
            recorder.step("swipe $direction")
            return
        }
        // Every visible element under the finger, smallest first.
        val found = mutableListOf<AccessibilityNodeInfo>()
        collect(root, x, y, found)
        if (found.any { it.isPassword }) return
        found.sortBy { val r = Rect(); it.getBoundsInScreen(r); r.width().toLong() * r.height() }
        val named = found.firstOrNull { !it.isEditable && (!it.text.isNullOrBlank() || !it.contentDescription.isNullOrBlank()) }
        val text = named?.text?.toString()?.takeIf { it.isNotBlank() }
            ?: found.firstNotNullOfOrNull { label(it) }
        val desc = named?.contentDescription?.toString()
        val id = found.firstNotNullOfOrNull { it.viewIdResourceName }
        if (text == null && desc == null && id == null) {
            val m = service.resources.displayMetrics
            recorder.step("# a tap AURA could not name (${x * 100 / m.widthPixels}% across, ${y * 100 / m.heightPixels}% down)")
        } else {
            recorder.tap(text, desc, id, long)
        }
    }

    private fun collect(node: AccessibilityNodeInfo, x: Int, y: Int, out: MutableList<AccessibilityNodeInfo>) {
        val r = Rect()
        node.getBoundsInScreen(r)
        if (!r.contains(x, y)) return
        if (node.isVisibleToUser) out += node
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, x, y, out) }
    }

    /** Lets the touch through to the app, then catches touches again. */
    private fun forward(path: Path, durationMs: Long) {
        val view = layer ?: return
        setTouchable(view, false)
        view.postDelayed({
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
                .build()
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) = setTouchable(view, true)
                override fun onCancelled(gestureDescription: GestureDescription?) = setTouchable(view, true)
            }
            if (!service.dispatchGesture(gesture, callback, null)) setTouchable(view, true)
        }, 100)
    }

    private fun setTouchable(view: View, on: Boolean) {
        if (layer !== view) return
        val flag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        params.flags = if (on) params.flags and flag.inv() else params.flags or flag
        wm.updateViewLayout(view, params)
    }

    /** Only used to notice that an app was opened. */
    fun onEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Only an app opened by a tap on the home screen counts; other windows (feeds, widgets) do not.
        if (SystemClock.uptimeMillis() - homeTapAt > 3000) return
        if (pkg != home && pkg != service.packageName) {
            appName(pkg)?.let {
                recorder.inApp(it)
                homeTapAt = 0L
            }
        }
    }

    /** A Back or Home press made with the recording panel. */
    fun navigation(name: String) {
        recorder.step(name)
        if (name == "home") recorder.inApp(null)
    }

    fun script(): String = recorder.script()

    private fun label(node: AccessibilityNodeInfo, depth: Int = 0): String? {
        if (node.isEditable || node.isPassword) return null
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        if (depth >= 4) return null
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child -> label(child, depth + 1)?.let { return it } }
        }
        return null
    }

    private fun appName(pkg: String): String? = runCatching {
        val pm = service.packageManager
        if (pkg == "com.android.systemui" || pm.getLaunchIntentForPackage(pkg) == null) return null
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()
}
