package com.mapkey.mapper

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max
import kotlin.math.min

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var editor: View? = null
    private val keys = mutableListOf("W", "A", "S", "D", "J", "K")
    private val markerViews = mutableMapOf<String, TextView>()
    private val markerPositions = mutableMapOf<String, Pair<Float, Float>>()
    private var canvas: FrameLayout? = null
    private val blue = Color.rgb(65, 145, 255)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        MappingStore.all(this).forEach { markerPositions[it.key] = it.xPercent to it.yPercent }
        if (markerPositions.isEmpty()) {
            markerPositions["W"] = 50f to 35f
            markerPositions["A"] = 40f to 48f
            markerPositions["S"] = 50f to 48f
            markerPositions["D"] = 60f to 48f
            markerPositions["J"] = 82f to 72f
        }
        showBubble()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun type() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun showBubble() {
        if (bubble != null) return
        val size = dp(58)
        val view = TextView(this).apply {
            text = "MK"
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0xDD246BCE.toInt())
                cornerRadius = dp(29).toFloat()
                setStroke(dp(2), Color.WHITE)
            }
            elevation = dp(8).toFloat()
            setOnClickListener { showEditor() }
        }
        val lp = WindowManager.LayoutParams(size, size, type(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(18); y = dp(150)
        }
        wm.addView(view, lp)
        bubble = view
    }

    private fun showEditor() {
        if (editor != null) return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(18), dp(14), dp(14))
            setBackgroundColor(0xD9081020.toInt())
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "MAPKEY  /  LAYOUT EDITOR"
            textSize = 15f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(smallButton("SAVE") { saveAll() })
        header.addView(smallButton("×") { closeEditor() })
        root.addView(header)
        root.addView(TextView(this).apply {
            text = "Kéo các nút đến vị trí điều khiển trong game. Chạm + để thêm phím."
            textSize = 11f
            setTextColor(0xFFB8C7DF.toInt())
            setPadding(0, dp(7), 0, dp(10))
        })
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(smallButton("+ KEY") { addKey() })
            addView(smallButton("RESET") { resetPositions() })
            addView(TextView(this@OverlayService).apply {
                text = "   TAP mapping"
                textSize = 11f
                setTextColor(0xFF9EB4D4.toInt())
                gravity = Gravity.CENTER_VERTICAL
            })
        }
        root.addView(toolbar)
        val area = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(0x332E5A91)
                setStroke(dp(1), 0x667CA9E8)
                cornerRadius = dp(12).toFloat()
            }
        }
        canvas = area
        root.addView(area, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) })
        editor = root
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT, type(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }
        wm.addView(root, lp)
        area.post { renderMarkers() }
    }

    private fun renderMarkers() {
        val area = canvas ?: return
        area.removeAllViews()
        markerViews.clear()
        val w = max(1, area.width)
        val h = max(1, area.height)
        markerPositions.forEach { (key, pos) ->
            val marker = TextView(this).apply {
                text = key
                textSize = 16f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(0xCC1768C7.toInt())
                    cornerRadius = dp(28).toFloat()
                    setStroke(dp(2), Color.WHITE)
                }
                elevation = dp(5).toFloat()
                setOnTouchListener { view, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> true
                        MotionEvent.ACTION_MOVE -> {
                            val x = (event.rawX - dp(28)).coerceIn(0f, (area.width - dp(56)).toFloat())
                            val y = (event.rawY - dp(115)).coerceIn(0f, (area.height - dp(56)).toFloat())
                            val p = view.layoutParams as FrameLayout.LayoutParams
                            p.leftMargin = x.toInt(); p.topMargin = y.toInt()
                            view.layoutParams = p
                            markerPositions[key] = (x / max(1, area.width) * 100f) to (y / max(1, area.height) * 100f)
                            true
                        }
                        MotionEvent.ACTION_UP -> true
                        else -> false
                    }
                }
                setOnLongClickListener {
                    markerPositions.remove(key)
                    renderMarkers()
                    true
                }
            }
            val x = (w * pos.first / 100f).toInt().coerceIn(0, max(0, w - dp(56)))
            val y = (h * pos.second / 100f).toInt().coerceIn(0, max(0, h - dp(56)))
            area.addView(marker, FrameLayout.LayoutParams(dp(56), dp(56)).apply {
                leftMargin = x; topMargin = y
            })
            markerViews[key] = marker
        }
    }

    private fun addKey() {
        val candidates = listOf("W", "A", "S", "D", "J", "K", "L", "U", "I", "Q", "E", "R", "F", "G")
        val key = candidates.firstOrNull { !markerPositions.containsKey(it) } ?: "X"
        markerPositions[key] = 50f to 50f
        renderMarkers()
    }

    private fun resetPositions() {
        markerPositions.clear()
        markerPositions["W"] = 50f to 35f
        markerPositions["A"] = 40f to 48f
        markerPositions["S"] = 50f to 48f
        markerPositions["D"] = 60f to 48f
        markerPositions["J"] = 82f to 72f
        renderMarkers()
    }

    private fun saveAll() {
        markerPositions.forEach { (key, pos) ->
            MappingStore.save(this, KeyMapping(key, pos.first, pos.second, "TAP"))
        }
        Toast.makeText(this, "Đã lưu ${markerPositions.size} vị trí phím", Toast.LENGTH_SHORT).show()
    }

    private fun closeEditor() {
        editor?.let { wm.removeView(it) }
        editor = null
        canvas = null
    }

    private fun smallButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 10f
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(blue)
            cornerRadius = dp(8).toFloat()
        }
        setPadding(dp(8), 0, dp(8), 0)
        setOnClickListener { action() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        closeEditor()
        bubble?.let { wm.removeView(it) }
        bubble = null
        super.onDestroy()
    }
}
