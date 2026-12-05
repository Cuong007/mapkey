package com.example.mykeymapper

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var listContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val rootScroll = ScrollView(this)
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 64)
        }
        val btnOverlay = Button(this).apply {
            text = "1. Quyền hiển thị trên ứng dụng khác"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }
        val btnAccessibility = Button(this).apply {
            text = "2. Bật dịch vụ MyKeyMapper trong Trợ năng"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val btnAddKey = Button(this).apply {
            text = "+ THÊM PHÍM MỚI"
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            setOnClickListener { showCaptureKeyDialog() }
        }
        val tvHeader = TextView(this).apply {
            text = "\nDanh sách phím đang hoạt động:"
            textSize = 16f; setPadding(0, 24, 0, 16)
        }
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mainLayout.addView(btnOverlay); mainLayout.addView(btnAccessibility)
        mainLayout.addView(btnAddKey); mainLayout.addView(tvHeader); mainLayout.addView(listContainer)
        rootScroll.addView(mainLayout)
        setContentView(rootScroll)
        refreshKeyListUI()
    }

    private fun showCaptureKeyDialog() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("Đang chờ nhận phím...")
            .setMessage("Hãy nhấn 1 phím bất kỳ trên bàn phím rời, tay cầm hoặc nút âm lượng điện thoại để gán.")
            .setNegativeButton("Hủy", null).create()
        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode != KeyEvent.KEYCODE_BACK) {
                val rawName = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
                val shortLabel = if (rawName.length > 4) rawName.take(4) else rawName
                val count = KeyMappingRepository.getMappings(this).size
                val defaultX = 250 + (count * 60) % 400
                val defaultY = 450 + (count * 60) % 400
                KeyMappingRepository.addOrUpdateKey(
                    this, KeyMapItem(keyCode = keyCode, label = shortLabel, x = defaultX, y = defaultY)
                )
                notifyServiceToReload(); refreshKeyListUI()
                Toast.makeText(this, "Đã thêm phím: $rawName", Toast.LENGTH_SHORT).show()
                dialog.dismiss(); true
            } else false
        }
        dialog.show()
    }

    private fun showMacroDialog(item: KeyMapItem) {
        // Always start from the latest persisted data: overlay dragging writes positions
        // directly to SharedPreferences while the activity's list item may be stale.
        val latestItem = KeyMappingRepository.getMappings(this).firstOrNull { it.keyCode == item.keyCode } ?: item
        // Keep each step's saved coordinates; editing the delay must not recreate its point.
        val steps = latestItem.macroSteps.toMutableList()
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 8) }
        content.addView(TextView(this).apply {
            text = "Thêm bước để tạo các điểm ${latestItem.label}1, ${item.label}2... Sau khi lưu, kéo từng điểm đến vị trí muốn click. Thời gian chờ tính bằng mili giây."
            textSize = 13f
        })
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(rows)
        fun persistPreview() {
            KeyMappingRepository.updateMacro(this, item.keyCode, steps)
            notifyServiceToReload()
        }
        fun delayField(value: String): EditText = EditText(this).apply {
            setText(value)
            hint = "Chờ (ms)"
            inputType = InputType.TYPE_CLASS_NUMBER
            isFocusable = true
            isFocusableInTouchMode = true
            showSoftInputOnFocus = true
            textSize = 16f
            setSingleLine(true)
            minWidth = 180
        }
        fun renderRows() {
            rows.removeAllViews()
            steps.forEachIndexed { index, step ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                row.addView(TextView(this).apply {
                    text = "${item.label}${index + 1}  "
                    textSize = 16f
                    setTextColor(Color.BLACK)
                })
                val delay = delayField(step.delayMs.toString())
                delay.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                row.addView(delay)
                row.tag = delay
                row.addView(Button(this).apply {
                    text = "Xóa"
                    setOnClickListener {
                        steps.removeAt(index)
                        persistPreview()
                        renderRows()
                    }
                })
                rows.addView(row)
            }
        }
        renderRows()
        content.addView(Button(this).apply {
            text = "+ THÊM BƯỚC"
            setOnClickListener {
                if (steps.size >= 20) {
                    Toast.makeText(this@MainActivity, "Mỗi phím tối đa 20 bước", Toast.LENGTH_SHORT).show()
                } else {
                    val next = if (steps.isEmpty()) {
                        MacroStep(latestItem.x, latestItem.y, 0L)
                    } else {
                        val previous = steps.last()
                        MacroStep(previous.x + 10, previous.y + 10, 0L)
                    }
                    steps.add(next)
                    persistPreview()
                    renderRows()
                }
            }
        })
        val scroll = ScrollView(this).apply { addView(content) }
        val dialog = AlertDialog.Builder(this).setTitle("Chuỗi click - phím ${item.label}")
            .setView(scroll).setNegativeButton("Hủy", null)
            .setNeutralButton("Xóa chuỗi", null).setPositiveButton("Lưu", null).create()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updated = mutableListOf<MacroStep>()
                for (i in 0 until rows.childCount) {
                    val row = rows.getChildAt(i)
                    val delay = (row.tag as? EditText)?.text?.toString()?.toLongOrNull()
                    if (delay == null || delay !in 0L..60000L) {
                        Toast.makeText(this, "Thời gian chờ ở bước ${i + 1} không hợp lệ (0–60000 ms)", Toast.LENGTH_LONG).show()
                        (row.tag as? EditText)?.requestFocus()
                        return@setOnClickListener
                    }
                    val position = steps[i]
                    updated.add(MacroStep(position.x, position.y, delay))
                }
                KeyMappingRepository.updateMacro(this, item.keyCode, updated)
                notifyServiceToReload()
                refreshKeyListUI()
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                steps.clear()
                KeyMappingRepository.updateMacro(this, item.keyCode, emptyList())
                notifyServiceToReload()
                refreshKeyListUI()
                dialog.dismiss()
            }
        }
        dialog.show()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    private fun showAppearanceDialog(item: KeyMapItem) {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 8) }
        val sizeLabel = TextView(this)
        val sizeSeek = SeekBar(this).apply { max = 69; progress = item.sizeDp.coerceIn(1, 70) - 1 }
        val opacityLabel = TextView(this)
        val opacitySeek = SeekBar(this).apply { max = 90; progress = (item.opacity * 100).toInt().coerceIn(10, 100) - 10 }
        fun updateLabels() {
            sizeLabel.text = "Kích thước nút: ${sizeSeek.progress + 1} px"
            opacityLabel.text = "Độ trong suốt: ${opacitySeek.progress + 10}%"
        }
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) = updateLabels()
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
        sizeSeek.setOnSeekBarChangeListener(listener); opacitySeek.setOnSeekBarChangeListener(listener)
        updateLabels()
        content.addView(sizeLabel); content.addView(sizeSeek); content.addView(opacityLabel); content.addView(opacitySeek)
        var backgroundColor = item.backgroundColor
        var textColor = item.textColor
        var activeColor = item.activeColor
        fun addColorOption(title: String, initial: Int, update: (Int) -> Unit) {
            val button = Button(this).apply {
                text = "$title: Chọn màu"
                setOnClickListener {
                    val names = arrayOf("Đỏ", "Xanh lá", "Xanh dương", "Vàng", "Tím", "Trắng", "Đen", "Cam")
                    val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.MAGENTA, Color.WHITE, Color.BLACK, 0xFFFF9800.toInt())
                    AlertDialog.Builder(this@MainActivity).setTitle(title)
                        .setSingleChoiceItems(names, colors.indexOf(initial).coerceAtLeast(0)) { dialog, which ->
                            update(colors[which]); text = "$title: ${names[which]}"; dialog.dismiss()
                        }.setNegativeButton("Hủy", null).show()
                }
            }
            content.addView(button)
        }
        addColorOption("Màu nền", backgroundColor) { backgroundColor = it }
        addColorOption("Màu chữ", textColor) { textColor = it }
        addColorOption("Màu khi kích hoạt", activeColor) { activeColor = it }

        AlertDialog.Builder(this).setTitle("Tùy chỉnh nút ${item.label}").setView(content)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu") { _, _ ->
                KeyMappingRepository.updateAppearance(this, item.keyCode, sizeSeek.progress + 1, (opacitySeek.progress + 10) / 100f, backgroundColor, textColor, activeColor)
                notifyServiceToReload(); refreshKeyListUI()
            }.show()
    }

    private fun refreshKeyListUI() {
        listContainer.removeAllViews()
        val mappings = KeyMappingRepository.getMappings(this)
        if (mappings.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "Chưa có phím nào. Hãy bấm '+ THÊM PHÍM MỚI'."
                setTextColor(Color.GRAY)
            })
            return
        }
        mappings.forEach { item ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 12, 0, 12)
            }
            val keyName = KeyEvent.keyCodeToString(item.keyCode).removePrefix("KEYCODE_")
            row.addView(TextView(this).apply {
                text = "Phím: $keyName  (X:${item.x}, Y:${item.y})\nCỡ: ${item.sizeDp}px • Mờ nền: ${(item.opacity * 100).toInt()}%"
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(Button(this).apply {
                text = "Chuỗi"
                setOnClickListener { showMacroDialog(item) }
            })
            row.addView(Button(this).apply {
                text = "Tùy chỉnh"
                setOnClickListener { showAppearanceDialog(item) }
            })
            row.addView(Button(this).apply {
                text = "Xóa"; setBackgroundColor(Color.parseColor("#C62828")); setTextColor(Color.WHITE)
                setOnClickListener {
                    KeyMappingRepository.removeKey(this@MainActivity, item.keyCode)
                    notifyServiceToReload(); refreshKeyListUI()
                }
            })
            listContainer.addView(row)
        }
    }

    private fun notifyServiceToReload() {
        sendBroadcast(Intent(KeyMapperService.ACTION_RELOAD_OVERLAYS).setPackage(packageName))
    }

    override fun onResume() {
        super.onResume()
        refreshKeyListUI()
    }
}