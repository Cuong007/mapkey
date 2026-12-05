package com.mapkey.mapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.util.DisplayMetrics
import android.view.WindowManager

class MapperAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val character = event.unicodeChar
        if (character == 0) return super.onKeyEvent(event)
        val key = character.toChar().uppercaseChar().toString()
        val mapping = MappingStore.all(this).firstOrNull { it.key == key } ?: return super.onKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val x = metrics.widthPixels * mapping.xPercent / 100f
        val y = metrics.heightPixels * mapping.yPercent / 100f
        val path = Path().apply { moveTo(x, y) }
        val duration = if (mapping.action == "HOLD") 650L else 60L
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
        return true
    }
}
