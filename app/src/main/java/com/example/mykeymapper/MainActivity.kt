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
        val steps = item.macroSteps.toMutableList()
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 8) }
        content.addView(TextView(this).apply {
            text = "Nhập tọa độ X/Y (pixel) và thời gian chờ trước khi click (ms). Tối đa 20 bước."
            textSize = 13f
        })
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(rows)
        fun field(value: String, hintText: String): EditText = EditText(this).apply {
            setText(value); hint = hintText; inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 14f; setSingleLine(true)
        }
        fun renderRows() {
            rows.removeAllViews()
            steps.forEachIndexed { index, step ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val xField = field(step.x.toString(), "X")
                val yField = field(step.y.toString(), "Y")
                val delayField = field(step.delayMs.toString(), "Chờ ms")
                xField.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                yField.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                delayField.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f)
                row.addView(TextView(this).apply { text = "${index + 1}." })
                row.addView(xField); row.addView(yField); row.addView(delayField)
                row.tag = Triple(xField, yField, delayField)
                row.addView(Button(this).apply {
                    text = "×"
                    setOnClickListener {
                        steps[index] = MacroStep(
                            xField.text.toString().toIntOrNull() ?: step.x,
                            yField.text.toString().toIntOrNull() ?: step.y,
                            delayField.text.toString().toLongOrNull() ?: step.delayMs
                        )
                        steps.removeAt(index)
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
                if (steps.size >= 20) Toast.makeText(this@MainActivity, "Mỗi phím tối đa 20 bước", Toast.LENGTH_SHORT).show()
                else { steps.add(MacroStep(item.x, item.y, 0L)); renderRows() }
            }
        })
        val scroll = ScrollView(this).apply { addView(content) }
        val dialog = AlertDialog.Builder(this).setTitle("Chuỗi click - phím ${item.label}")
            .setView(scroll).setNegativeButton("Hủy", null)
            .setNeutralButton("Xóa chuỗi", null).setPositiveButton("Lưu", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updated = mutableListOf<MacroStep>()
                for (i in 0 until rows.childCount) {
                    val row = rows.getChildAt(i)
                    @Suppress("UNCHECKED_CAST")
                    val fields = row.tag as? Triple<EditText, EditText, EditText> ?: continue
                    val x = fields.first.text.toString().toIntOrNull()
                    val y = fields.second.text.toString().toIntOrNull()
                    val delay = fields.third.text.toString().toLongOrNull()
                    if (x == null || y == null || delay == null || x < 0 || y < 0 || delay !in 0L..60000L) {
                        Toast.makeText(this, "Kiểm tra tọa độ và thời gian ở bước ${i + 1}", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    updated.add(MacroStep(x, y, delay))
                }
                KeyMappingRepository.updateMacro(this, item.keyCode, updated)
                notifyServiceToReload(); refreshKeyListUI(); dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                KeyMappingRepository.updateMacro(this, item.keyCode, emptyList())
                notifyServiceToReload(); refreshKeyListUI(); dialog.dismiss()
            }
        }
        dialog.show()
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