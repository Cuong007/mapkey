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
    private val macroStepViews = mutableMapOf<Int, MutableList<TextView>>()
    private var controlBarView: LinearLayout? = null
    private lateinit var btnLock: TextView
    private lateinit var btnToggleVisibility: TextView
    private var btnClose: TextView? = null
    private var receiverRegistered = false
    private val macroHandler = Handler(Looper.getMainLooper())
    private var macroRunId = 0
    private var macroRunning = false
    private var btnStopMacro: TextView? = null

    private val reloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (controlBarView == null) createControlBar()
            reloadAllMarkers()
        }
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
        btnClose = TextView(this).apply {
            text = "×"; textSize = 24f; setTextColor(Color.WHITE)
            setPadding(12, 0, 12, 0)
            contentDescription = "Đóng thanh công cụ và các điểm nổi"
            setOnClickListener { closeFloatingOverlays() }
        }
        btnStopMacro = TextView(this).apply {
            text = "■ Dừng"; textSize = 14f; setTextColor(Color.WHITE)
            setPadding(12, 4, 12, 4); visibility = android.view.View.GONE
            setOnClickListener { cancelMacro() }
        }
        bar.addView(dragHandle); bar.addView(btnLock); bar.addView(btnToggleVisibility); bar.addView(btnStopMacro); btnClose?.let { bar.addView(it) }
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

    // Chỉ đóng giao diện nổi; AccessibilityService vẫn được giữ kết nối.
    private fun closeFloatingOverlays() {
        cancelMacro()
        clearAllMarkers()
        controlBarView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        controlBarView = null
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
        macroStepViews.values.flatten().forEach { view -> try { windowManager.removeView(view) } catch (_: Exception) {} }
        macroStepViews.clear()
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
        if (item.macroSteps.isNotEmpty()) button.visibility = android.view.View.GONE
        overlayViews[item.keyCode] = button
        overlayParams[item.keyCode] = params
        if (item.macroSteps.isNotEmpty()) createMacroStepMarkers(item)
    }

    private fun createMacroStepMarkers(item: KeyMapItem) {
        val views = mutableListOf<TextView>()
        item.macroSteps.forEachIndexed { index, step ->
            val marker = TextView(this).apply {
                text = "${item.label}${index + 1}"
                setTextColor(item.textColor)
                gravity = Gravity.CENTER
                textSize = 12f
                background = createCircleDrawable(item.backgroundColor, item.opacity, false)
            }
            val size = item.sizeDp.coerceIn(1, 70)
            val params = WindowManager.LayoutParams(
                size, size, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; x = step.x; y = step.y }
            var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
            marker.setOnTouchListener { _, event ->
                if (KeyMappingRepository.isLocked(this)) return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x; startY = params.y
                        touchX = event.rawX; touchY = event.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = (startX + event.rawX - touchX).toInt().coerceAtLeast(0)
                        params.y = (startY + event.rawY - touchY).toInt().coerceAtLeast(0)
                        windowManager.updateViewLayout(marker, params)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        KeyMappingRepository.updateMacroStepPosition(this, item.keyCode, index, params.x, params.y)
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
            windowManager.addView(marker, params)
            views.add(marker)
        }
        macroStepViews[item.keyCode] = views
    }

    private fun applyLockAndVisibilityState() {
        val locked = KeyMappingRepository.isLocked(this)
        val hidden = KeyMappingRepository.isHidden(this)
        val mappings = KeyMappingRepository.getMappings(this)
        overlayViews.forEach { (keyCode, button) ->
            val params = overlayParams[keyCode] ?: return@forEach
            val item = mappings.firstOrNull { it.keyCode == keyCode }
            button.alpha = if (hidden) 0f else 1f
            if (item != null) {
                button.setTextColor(item.textColor)
                button.visibility = if (item.macroSteps.isNotEmpty()) android.view.View.GONE else android.view.View.VISIBLE
                val size = item.sizeDp.coerceIn(1, 70)
                params.width = size
                params.height = size
            }
            params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                (if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0)
            button.background = createCircleDrawable(item?.backgroundColor ?: Color.RED, item?.opacity ?: 0.85f, locked)
            windowManager.updateViewLayout(button, params)
        }
        macroStepViews.forEach { (keyCode, views) ->
            val item = mappings.firstOrNull { it.keyCode == keyCode }
            views.forEach { marker ->
                marker.alpha = if (hidden) 0f else 1f
                if (item != null) {
                    marker.setTextColor(item.textColor)
                    marker.background = createCircleDrawable(item.backgroundColor, item.opacity, locked)
                }
                val params = marker.layoutParams as WindowManager.LayoutParams
                params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    (if (locked) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0)
                windowManager.updateViewLayout(marker, params)
            }
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val mappings = KeyMappingRepository.getMappings(this)
        val item = mappings.firstOrNull { candidate ->
            candidate.keyCode == event.keyCode
        } ?: return false
        val button = overlayViews[item.keyCode] ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (item.macroSteps.isNotEmpty()) runMacro(item) else triggerClickAtMarker(button)
        }
        // Consume both DOWN and UP so the mapped shortcut is handled only once.
        return true
    }

    private fun triggerClickAtMarker(button: TextView) {
        val location = IntArray(2)
        button.getLocationOnScreen(location)
        val x = location[0] + button.width / 2f
        val y = location[1] + button.height / 2f
        val item = KeyMappingRepository.getMappings(this).firstOrNull { it.keyCode == (button.tag as? Int) }
        flashButton(button, item)
        dispatchTap(x, y) {}
    }

    private fun flashButton(button: TextView, item: KeyMapItem?) {
        flashMarker(button, item)
    }

    private fun flashMacroStep(marker: TextView, item: KeyMapItem) {
        flashMarker(marker, item)
    }

    private fun flashMarker(marker: TextView, item: KeyMapItem?) {
        val locked = KeyMappingRepository.isLocked(this)
        if (!KeyMappingRepository.isHidden(this)) {
            marker.background = createCircleDrawable(item?.activeColor ?: Color.GREEN, item?.opacity ?: 0.85f, locked)
            macroHandler.postDelayed({
                if (!KeyMappingRepository.isHidden(this) && marker.isAttachedToWindow) {
                    marker.background = createCircleDrawable(item?.backgroundColor ?: Color.RED, item?.opacity ?: 0.85f, locked)
                }
            }, 150)
        }
    }

    private fun dispatchTap(x: Float, y: Float, onFinished: () -> Unit) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50)).build()
        val callback = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { onFinished() }
            override fun onCancelled(gestureDescription: GestureDescription?) { onFinished() }
        }
        if (!dispatchGesture(gesture, callback, macroHandler)) onFinished()
    }

    private fun runMacro(item: KeyMapItem) {
        if (macroRunning || item.macroSteps.isEmpty()) return
        macroRunning = true
        val runId = ++macroRunId
        btnStopMacro?.visibility = android.view.View.VISIBLE
        overlayViews[item.keyCode]?.let { flashButton(it, item) }
        fun runStep(index: Int) {
            if (runId != macroRunId) return
            if (index >= item.macroSteps.size) {
                macroRunning = false
                btnStopMacro?.visibility = android.view.View.GONE
                return
            }
            val step = item.macroSteps[index]
            macroHandler.postDelayed({
                if (runId != macroRunId) return@postDelayed
                // Flash the matching sequence marker when this step executes.
                macroStepViews[item.keyCode]?.getOrNull(index)?.let { flashMacroStep(it, item) }
                if (step.actionType == "CLICK") {
                    // Use the marker's real on-screen position. This keeps taps aligned
                    // when the IME is visible and Android adjusts the app's window/insets.
                    val marker = macroStepViews[item.keyCode]?.getOrNull(index)
                    val tapX: Float
                    val tapY: Float
                    if (marker != null && marker.isAttachedToWindow) {
                        val location = IntArray(2)
                        marker.getLocationOnScreen(location)
                        tapX = location[0] + marker.width / 2f
                        tapY = location[1] + marker.height / 2f
                    } else {
                        val tapOffset = item.sizeDp.coerceIn(1, 70) / 2f
                        tapX = step.x + tapOffset
                        tapY = step.y + tapOffset
                    }
                    dispatchTap(tapX, tapY) {
                        if (runId == macroRunId) runStep(index + 1)
                    }
                } else {
                    // Experimental IME bridge: sends the recorded key through the active editor connection.
                    MyKeyInputMethod.sendKeyStroke(step.keyCode, step.modifierMask)
                    if (runId == macroRunId) runStep(index + 1)
                }
            }, step.delayMs)
        }
        runStep(0)
    }

    private fun cancelMacro() {
        if (!macroRunning) return
        macroRunId++
        macroRunning = false
        macroHandler.removeCallbacksAndMessages(null)
        btnStopMacro?.visibility = android.view.View.GONE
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
        cancelMacro()
        clearAllMarkers()
        controlBarView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        controlBarView = null
        super.onDestroy()
    }
}