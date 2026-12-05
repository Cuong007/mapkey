package com.mapkey.mapper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private val bg = Color.rgb(10, 16, 34)
    private val panel = Color.rgb(22, 31, 55)
    private val accent = Color.rgb(63, 142, 255)
    private val muted = Color.rgb(157, 174, 204)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showDashboard()
    }

    override fun onResume() {
        super.onResume()
    }

    private fun showDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(bg)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(root) }
        root.addView(TextView(this).apply {
            text = "MAPKEY"
            textSize = 27f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = .12f
        })
        root.addView(TextView(this).apply {
            text = "KEYBOARD MAPPER  •  v1.0"
            textSize = 11f
            setTextColor(muted)
            letterSpacing = .12f
            setPadding(0, dp(3), 0, dp(22))
        })
        root.addView(card {
            addView(TextView(this@MainActivity).apply {
                text = "BẮT ĐẦU"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(112, 177, 255))
            })
            addView(TextView(this@MainActivity).apply {
                text = "Biến bàn phím thành thao tác chạm"
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                setPadding(0, dp(7), 0, dp(5))
            })
            addView(TextView(this@MainActivity).apply {
                text = "Tạo sơ đồ phím cho game, kéo thả vị trí nút và bật lớp điều khiển nổi khi chơi."
                textSize = 13f
                setTextColor(muted)
            })
            addView(actionButton("MỞ TRÌNH CHỈNH SỬA", true) { openEditor() },
                LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(18) })
        })
        root.addView(sectionTitle("TRẠNG THÁI DỊCH VỤ"))
        root.addView(card {
            val enabled = isAccessibilityEnabled()
            addView(statusRow("Accessibility Service", if (enabled) "ĐÃ BẬT" else "CHƯA BẬT", enabled))
            addView(actionButton(if (enabled) "MỞ CÀI ĐẶT ACCESSIBILITY" else "BẬT ACCESSIBILITY", false) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(12) })
            addView(View(this@MainActivity).apply { setBackgroundColor(Color.rgb(47, 60, 86)) },
                LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(14); bottomMargin = dp(12) })
            val overlay = Settings.canDrawOverlays(this@MainActivity)
            addView(statusRow("Display over other apps", if (overlay) "ĐÃ CẤP QUYỀN" else "CHƯA CẤP", overlay))
            if (!overlay) addView(actionButton("CẤP QUYỀN OVERLAY", false) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(12) })
        })
        root.addView(sectionTitle("GAME PROFILES"))
        root.addView(card {
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = "🎮"
                    textSize = 25f
                    setPadding(0, 0, dp(12), 0)
                })
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(this@MainActivity).apply {
                        text = "Default Profile"
                        textSize = 16f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.WHITE)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = "${MappingStore.all(this@MainActivity).size} phím đã cấu hình"
                        textSize = 12f
                        setTextColor(muted)
                        setPadding(0, dp(4), 0, 0)
                    })
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(TextView(this@MainActivity).apply {
                    text = "●"
                    textSize = 13f
                    setTextColor(Color.rgb(74, 211, 151))
                })
            })
            addView(actionButton("QUẢN LÝ ÁNH XẠ PHÍM", false) { showMappings() },
                LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(15) })
        })
        root.addView(sectionTitle("TÍNH NĂNG"))
        root.addView(card {
            listOf("•  Tap / Double Tap / Hold / Swipe", "•  Floating overlay và editor kéo-thả", "•  Bàn phím USB / Bluetooth", "•  Profile riêng cho từng trò chơi").forEach {
                addView(TextView(this@MainActivity).apply {
                    text = it
                    textSize = 13f
                    setTextColor(muted)
                    setPadding(0, dp(5), 0, dp(5))
                })
            }
        })
        root.addView(TextView(this).apply {
            text = "Mapkey_v1.0  •  Android phone / TV Box"
            textSize = 11f
            setTextColor(Color.rgb(104, 120, 151))
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, 0)
        })
        setContentView(scroll)
    }

    private fun openEditor() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Hãy cấp quyền hiển thị trên ứng dụng khác rồi mở lại Editor.", Toast.LENGTH_LONG).show()
            return
        }
        startService(Intent(this, OverlayService::class.java))
        Toast.makeText(this, "Mapkey overlay đã khởi động", Toast.LENGTH_SHORT).show()
    }

    private fun showMappings() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(bg)
        }
        root.addView(TextView(this).apply {
            text = "KEY MAPPINGS"
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        root.addView(actionButton("←  QUAY LẠI", false) { showDashboard() })
        MappingStore.all(this).forEach { m ->
            root.addView(card {
                addView(TextView(this@MainActivity).apply {
                    text = "${m.key}     ${m.action}     ${m.xPercent.toInt()}%, ${m.yPercent.toInt()}%"
                    textSize = 15f
                    setTextColor(Color.WHITE)
                })
            })
        }
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = "$packageName/${MapperAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(expected, true) }
    }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = .08f
        setTextColor(muted)
        setPadding(dp(2), dp(22), 0, dp(10))
    }

    private fun card(build: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = rounded(panel, 18)
        build()
        val p = layoutParams as? LinearLayout.LayoutParams
        if (p == null) layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) }
    }

    private fun statusRow(label: String, value: String, ok: Boolean) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(TextView(this@MainActivity).apply {
            text = value
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (ok) Color.rgb(74, 211, 151) else Color.rgb(255, 190, 95))
        })
    }

    private fun actionButton(label: String, primary: Boolean, click: () -> Unit) = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        background = rounded(if (primary) accent else Color.rgb(39, 54, 83), 12)
        setOnClickListener { click() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
