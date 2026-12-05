package com.example.mykeymapper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView

class KeyMapperService : AccessibilityService() {
    companion object {
        const val ACTION_RELOAD_OVERLAYS = "com.example.mykeymapper.RELOAD_OVERLAYS"
    }

    private lateinit var windowManager: WindowManager
    private val overlayViews = mutableMapOf<Int, TextView>()
    private val overlayParams = mutableMapOf<Int, WindowManager.LayoutParams>()
    private var controlBarView: LinearLayout? = null
    private lateinit var btnLock: TextView
    private lateinit var btnToggleVisibility: TextView
    private var receiverRegistered = false

    private val reloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = reloadAllMarkers()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val filter = IntentFilter(ACTION_RELOAD_OVERLAYS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(reloadReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(reloadReceiver, filter)
        }
        receiverRegistered = true
        createControlBar()
        reloadAllMarkers()
    }

    private fun createControlBar() {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 10, 16, 10)
            background = GradientDrawable().apply {
                cornerRadius = 40f
                setColor(Color.parseColor("#CC222222"))
                setStroke(2, Color.parseColor("#88FFFFFF"))
            }
        }
        val dragHandle = TextView(this).apply {
            text = "✥"; setTextColor(Color.LTGRAY); textSize = 18f
            setPadding(12, 4, 16, 4)
        }
        btnLock = TextView(this).apply {
            text = if (KeyMappingRepository.isLocked(this@KeyMapperService)) "🔒" else "🔓"
            textSize = 18f; setPadding(16, 4, 16, 4)
            setOnClickListener {
                val locked = !KeyMappingRepository.isLocked(this@KeyMapperService)
                KeyMappingRepository.setLocked(this@KeyMapperService, locked)
                text = if (locked) "🔒" else "🔓"
                applyLockAndVisibilityState()
            }
        }
        btnToggleVisibility = TextView(this).apply {
            text = if (KeyMappingRepository.isHidden(this@KeyMapperService)) "🙈" else "👁"
            textSize = 18f; setPadding(16, 4, 12, 4)
            setOnClickListener {
                val hidden = !KeyMappingRepository.isHidden(this@KeyMapperService)
                KeyMappingRepository.setHidden(this@KeyMapperService, hidden)
                text = if (hidden) "🙈" else "👁"
                applyLockAndVisibilityState()
            }
        }
        bar.addView(dragHandle); bar.addView(btnLock); bar.addView(btnToggleVisibility)
        val barParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 50; y = 120 }

        var initialX = 0; var initialY = 0; var touchX = 0f; var touchY = 0f
        dragHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = barParams.x; initialY = barParams.y
                    touchX = event.rawX; touchY = event.rawY; true
                }
                MotionEvent.ACTION_MOVE -> {
                    barParams.x = initialX + (event.rawX - touchX).toInt()
                    barParams.y = initialY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(bar, barParams); true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
        windowManager.addView(bar, barParams)
        controlBarView = bar
    }

    private fun reloadAllMarkers() {
        clearAllMarkers()
        KeyMappingRepository.getMappings(this).forEach(::createMarkerView)
        applyLockAndVisibilityState()
    }

    private fun clearAllMarkers() {
        overlayViews.values.forEach { view ->
            try { windowManager.removeView(view) } catch (_: Exception) {}
        }
        overlayViews.clear(); overlayParams.clear()
    }

    private fun createMarkerView(item: KeyMapItem) {
        val button = TextView(this).apply {
            text = item.label; setTextColor(item.textColor); gravity = Gravity.CENTER; textSize = 13f
            background = createCircleDrawable(item.backgroundColor, item.opacity, false)
        }
        val buttonSize = item.sizeDp.coerceIn(1, 70)
        val params = WindowManager.LayoutParams(
            buttonSize, buttonSize, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = item.x; y = item.y }

        var initialX = 0; var initialY = 0; var touchX = 0f; var touchY = 0f
        button.setOnTouchListener { _, event ->
            if (KeyMappingRepository.isLocked(this)) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x; initialY = params.y
                    touchX = event.rawX; touchY = event.rawY; true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - touchX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(button, params); true
                }
                MotionEvent.ACTION_UP -> {
                    KeyMappingRepository.updatePosition(this, item.keyCode, params.x, params.y); true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
        windowManager.addView(button, params)
        button.alpha = 1f
        button.tag = item.keyCode
        overlayViews[item.keyCode] = button
        overlayParams[item.keyCode] = params
    }

    private fun applyLockAndVisibilityState() {
        val locked = KeyMappingRepository.isLocked(this)
        val hidden = KeyMappingRepository.isHidden(this)
        overlayViews.forEach { (keyCode, button) ->
            val params = overlayParams[keyCode] ?: return@forEach
            val item = KeyMappingRepository.getMappings(this).firstOrNull { it.keyCode == keyCode }
            button.alpha = if (hidden) 0f else 1f
            if (item != null) {
                button.setTextColor(item.textColor)
                val size = item.sizeDp.coerceIn(1, 70)
                params.width = size
                params.height = size
            }
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                (if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0)
            button.background = createCircleDrawable(item?.backgroundColor ?: Color.RED, item?.opacity ?: 0.85f, locked)
            windowManager.updateViewLayout(button, params)
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val button = overlayViews[event.keyCode] ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) triggerClickAtMarker(button)
        return true
    }

    private fun triggerClickAtMarker(button: TextView) {
        val location = IntArray(2)
        button.getLocationOnScreen(location)
        val x = location[0] + button.width / 2f
        val y = location[1] + button.height / 2f
        val locked = KeyMappingRepository.isLocked(this)
        if (!KeyMappingRepository.isHidden(this)) {
            val item = KeyMappingRepository.getMappings(this).firstOrNull { it.keyCode == (button.tag as? Int) }
            button.background = createCircleDrawable(item?.activeColor ?: Color.GREEN, item?.opacity ?: 0.85f, locked)
            Handler(Looper.getMainLooper()).postDelayed({
                if (!KeyMappingRepository.isHidden(this)) {
                    button.background = createCircleDrawable(item?.backgroundColor ?: Color.RED, item?.opacity ?: 0.85f, locked)
                }
            }, 150)
        }
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50)).build()
        dispatchGesture(gesture, null, null)
    }

    private fun createCircleDrawable(color: Int, opacity: Float, locked: Boolean) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        val alpha = (opacity.coerceIn(0.1f, 1f) * 255).toInt()
        setColor(Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)))
        setStroke(1, if (locked) Color.YELLOW else Color.WHITE)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        if (receiverRegistered) {
            try { unregisterReceiver(reloadReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        clearAllMarkers()
        controlBarView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        controlBarView = null
        super.onDestroy()
    }
}