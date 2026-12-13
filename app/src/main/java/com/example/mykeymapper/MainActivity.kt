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
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : AppCompatActivity() {
    private lateinit var listContainer: LinearLayout
    private lateinit var profileButton: Button
    private var pendingExportJson: String? = null
    private val exportDocument = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try {
            contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(pendingExportJson ?: "") }
                ?: error("Không thể mở file để ghi.")
            Toast.makeText(this, "Đã xuất file sao lưu thành công.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) { Toast.makeText(this, "Xuất file thất bại: ${e.message}", Toast.LENGTH_LONG).show() }
        pendingExportJson = null
    }
    private val importDocument = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try {
            val json = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("Không thể đọc file.")
            AlertDialog.Builder(this).setTitle("Khôi phục Profile")
                .setMessage("Nhập file này sẽ thay thế toàn bộ danh sách Profile hiện có. Bạn nên sao lưu trước. Tiếp tục?")
                .setNegativeButton("Hủy", null).setPositiveButton("Khôi phục") { _, _ ->
                    try {
                        val loaded = KeyMappingRepository.importBackup(this, json)
                        notifyServiceToReload(); refreshKeyListUI()
                        Toast.makeText(this, "Đã khôi phục Profile: $loaded", Toast.LENGTH_LONG).show()
                        showProfileManager()
                    } catch (e: Exception) { Toast.makeText(this, "File không hợp lệ: ${e.message}", Toast.LENGTH_LONG).show() }
                }.show()
        } catch (e: Exception) { Toast.makeText(this, "Không đọc được file: ${e.message}", Toast.LENGTH_LONG).show() }
    }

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
        val btnProfiles = Button(this).apply {
            text = "QUẢN LÝ PROFILE: ${KeyMappingRepository.getActiveProfileName(this@MainActivity)}"
            setOnClickListener { showProfileManager() }
        }
        val btnInputMethod = Button(this).apply {
            text = "3. Cài đặt bàn phím thử nghiệm MyKeyMapper"
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "Không mở được cài đặt bàn phím.", Toast.LENGTH_LONG).show()
                }
            }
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
        profileButton = btnProfiles
        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mainLayout.addView(btnOverlay); mainLayout.addView(btnAccessibility)
        mainLayout.addView(btnInputMethod)
        mainLayout.addView(TextView(this).apply {
            text = "Thử nghiệm: bật và chọn MyKeyMapper trong danh sách bàn phím. Gửi phím qua IME chỉ hoạt động khi Android đang có kết nối nhập liệu phù hợp; không bảo đảm gửi phím toàn hệ thống."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(0, 4, 0, 12)
        })
        mainLayout.addView(btnProfiles); mainLayout.addView(btnAddKey); mainLayout.addView(tvHeader); mainLayout.addView(listContainer)
        rootScroll.addView(mainLayout)
        setContentView(rootScroll)
        refreshKeyListUI()
    }


    private fun showProfileManager() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8) }
        KeyMappingRepository.getProfiles(this).forEach { profile ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 8, 0, 8) }
            row.addView(TextView(this).apply {
                text = (if (profile.isActive) "✓ ĐANG DÙNG: " else "") + profile.name + " • ${profile.keyCount} phím"
                textSize = 16f
            })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(Button(this@MainActivity).apply {
                text = if (profile.isActive) "Đang dùng" else "Load"; isEnabled = !profile.isActive
                setOnClickListener {
                    if (KeyMappingRepository.switchProfile(this@MainActivity, profile.name)) {
                        notifyServiceToReload(); refreshKeyListUI(); showProfileManager()
                    }
                }
            })
            actions.addView(Button(this@MainActivity).apply {
                text = "Đổi tên"
                setOnClickListener { promptProfileName("Đổi tên Profile", profile.name) { newName ->
                    if (KeyMappingRepository.renameProfile(this@MainActivity, profile.name, newName)) showProfileManager()
                    else Toast.makeText(this@MainActivity, "Tên không hợp lệ hoặc đã tồn tại.", Toast.LENGTH_SHORT).show()
                } }
            })
            actions.addView(Button(this@MainActivity).apply {
                text = "Xuất"
                setOnClickListener {
                    try {
                        pendingExportJson = KeyMappingRepository.exportProfile(this@MainActivity, profile.name)
                        exportDocument.launch("MyKeyMapper_Profile.json")
                    } catch (e: Exception) { Toast.makeText(this@MainActivity, e.message, Toast.LENGTH_LONG).show() }
                }
            })
            actions.addView(Button(this@MainActivity).apply {
                text = "Xóa"
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity).setMessage("Xóa Profile '${profile.name}'?")
                        .setNegativeButton("Hủy", null).setPositiveButton("Xóa") { _, _ ->
                            if (KeyMappingRepository.deleteProfile(this@MainActivity, profile.name)) {
                                notifyServiceToReload(); refreshKeyListUI(); showProfileManager()
                            } else Toast.makeText(this@MainActivity, "Không thể xóa Profile cuối cùng.", Toast.LENGTH_SHORT).show()
                        }.show()
                }
            })
            row.addView(actions); layout.addView(row)
        }
        layout.addView(Button(this).apply {
            text = "+ TẠO PROFILE MỚI"
            setOnClickListener { promptProfileName("Tạo Profile mới", "") { name ->
                if (KeyMappingRepository.createProfile(this@MainActivity, name)) {
                    notifyServiceToReload(); refreshKeyListUI(); showProfileManager()
                } else Toast.makeText(this@MainActivity, "Tên không hợp lệ hoặc đã tồn tại.", Toast.LENGTH_SHORT).show()
            } }
        })
        layout.addView(Button(this).apply {
            text = "SAO LƯU TẤT CẢ PROFILE"
            setOnClickListener {
                try {
                    pendingExportJson = KeyMappingRepository.exportAllProfiles(this@MainActivity)
                    exportDocument.launch("MyKeyMapper_AllProfiles.json")
                } catch (e: Exception) { Toast.makeText(this@MainActivity, e.message, Toast.LENGTH_LONG).show() }
            }
        })
        layout.addView(Button(this).apply {
            text = "NHẬP / KHÔI PHỤC PROFILE TỪ FILE"
            setOnClickListener { importDocument.launch(arrayOf("application/json", "text/json", "application/octet-stream")) }
        })
        AlertDialog.Builder(this).setTitle("Quản lý Profile")
            .setView(ScrollView(this).apply { addView(layout) }).setNegativeButton("Đóng", null).show()
    }

    private fun promptProfileName(title: String, initial: String, onSave: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(initial); hint = "Tên Profile"; inputType = InputType.TYPE_CLASS_TEXT; setSelection(text.length)
        }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setNegativeButton("Hủy", null).setPositiveButton("Lưu") { _, _ -> onSave(input.text.toString()) }.show()
    }

    private fun showCaptureKeyDialog() {
        val dialog = AlertDialog.Builder(this)
            .setTitle("Ghi một phím kích hoạt")
            .setMessage("Nhấn một phím đơn trên bàn phím Bluetooth. Các tổ hợp phím sẽ được thêm bên trong phần Chuỗi.")
            .setNegativeButton("Hủy", null).create()
        dialog.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                keyCode != KeyEvent.KEYCODE_BACK &&
                keyCode != KeyEvent.KEYCODE_CTRL_LEFT && keyCode != KeyEvent.KEYCODE_CTRL_RIGHT &&
                keyCode != KeyEvent.KEYCODE_SHIFT_LEFT && keyCode != KeyEvent.KEYCODE_SHIFT_RIGHT &&
                keyCode != KeyEvent.KEYCODE_ALT_LEFT && keyCode != KeyEvent.KEYCODE_ALT_RIGHT &&
                keyCode != KeyEvent.KEYCODE_META_LEFT && keyCode != KeyEvent.KEYCODE_META_RIGHT) {
                val label = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
                val count = KeyMappingRepository.getMappings(this).size
                KeyMappingRepository.addOrUpdateKey(this, KeyMapItem(
                    keyCode = keyCode, label = label.take(12),
                    x = 250 + (count * 60) % 400, y = 450 + (count * 60) % 400
                ))
                notifyServiceToReload(); refreshKeyListUI()
                Toast.makeText(this, "Đã thêm phím kích hoạt: $label", Toast.LENGTH_SHORT).show()
                dialog.dismiss(); true
            } else false
        }
        dialog.show()
    }

    private fun showMacroDialog(item: KeyMapItem) {
        val latestItem = KeyMappingRepository.getMappings(this).firstOrNull { it.keyCode == item.keyCode } ?: item
        val steps = latestItem.macroSteps.toMutableList()
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 8) }
        content.addView(TextView(this).apply {
            text = "Mỗi bước chọn Click, Phím đơn hoặc Tổ hợp phím. Kéo các điểm trên màn hình để đặt vị trí click. Mỗi bước có thời gian chờ riêng (ms)."
            textSize = 13f
        })
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(rows)
        val rowFields = mutableListOf<Triple<EditText, android.widget.Spinner, Button>>()
        val actionValues = listOf("CLICK", "KEY", "COMBO")
        val actionLabels = listOf("Click", "Phím đơn", "Tổ hợp phím")

        fun captureActionKey(index: Int, combo: Boolean) {
            val capture = AlertDialog.Builder(this)
                .setTitle(if (combo) "Ghi tổ hợp phím" else "Ghi phím đơn")
                .setMessage(if (combo) "Giữ Ctrl/Alt/Shift/Meta rồi nhấn phím chính, ví dụ Ctrl + F1." else "Nhấn phím muốn thêm vào chuỗi.")
                .setNegativeButton("Hủy", null).create()
            capture.setOnKeyListener { _, code, event ->
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
                    code != KeyEvent.KEYCODE_BACK &&
                    code != KeyEvent.KEYCODE_CTRL_LEFT && code != KeyEvent.KEYCODE_CTRL_RIGHT &&
                    code != KeyEvent.KEYCODE_SHIFT_LEFT && code != KeyEvent.KEYCODE_SHIFT_RIGHT &&
                    code != KeyEvent.KEYCODE_ALT_LEFT && code != KeyEvent.KEYCODE_ALT_RIGHT &&
                    code != KeyEvent.KEYCODE_META_LEFT && code != KeyEvent.KEYCODE_META_RIGHT) {
                    var modifiers = 0
                    if (event.isCtrlPressed) modifiers = modifiers or KeyEvent.META_CTRL_ON
                    if (event.isAltPressed) modifiers = modifiers or KeyEvent.META_ALT_ON
                    if (event.isShiftPressed) modifiers = modifiers or KeyEvent.META_SHIFT_ON
                    if (event.isMetaPressed) modifiers = modifiers or KeyEvent.META_META_ON
                    val keyName = KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
                    val label = buildList {
                        if (modifiers and KeyEvent.META_CTRL_ON != 0) add("Ctrl")
                        if (modifiers and KeyEvent.META_ALT_ON != 0) add("Alt")
                        if (modifiers and KeyEvent.META_SHIFT_ON != 0) add("Shift")
                        if (modifiers and KeyEvent.META_META_ON != 0) add("Meta")
                        add(keyName)
                    }.joinToString(" + ")
                    steps[index] = steps[index].copy(actionType = if (combo || modifiers != 0) "COMBO" else "KEY",
                        keyCode = code, modifierMask = modifiers, keyLabel = label)
                    if (index < rowFields.size) rowFields[index].third.text = label
                    capture.dismiss()
                    true
                } else false
            }
            capture.show()
        }

        fun renderRows() {
            rows.removeAllViews()
            rowFields.clear()
            steps.forEachIndexed { index, step ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, 8, 0, 8)
                }
                val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                top.addView(TextView(this).apply { text = "Bước ${index + 1}"; textSize = 15f })
                val typeSpinner = android.widget.Spinner(this)
                typeSpinner.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, actionLabels)
                typeSpinner.setSelection(actionValues.indexOf(step.actionType).coerceAtLeast(0))
                top.addView(typeSpinner, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(top)

                val actionButton = Button(this).apply {
                    text = if (step.keyLabel.isNotBlank()) step.keyLabel else "Chọn phím / tổ hợp"
                    setOnClickListener {
                        val combo = typeSpinner.selectedItemPosition == 2
                        captureActionKey(index, combo)
                    }
                }
                if (step.actionType == "CLICK") actionButton.visibility = android.view.View.GONE
                row.addView(actionButton)

                val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val delay = EditText(this).apply {
                    setText(step.delayMs.toString()); hint = "Chờ (ms)"
                    inputType = InputType.TYPE_CLASS_NUMBER; setSingleLine(true); textSize = 15f
                }
                bottom.addView(delay, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                bottom.addView(Button(this).apply {
                    text = "Xóa"
                    setOnClickListener { steps.removeAt(index); renderRows() }
                })
                row.addView(bottom)
                typeSpinner.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                        val selected = actionValues[position]
                        steps[index] = steps[index].copy(actionType = selected)
                        actionButton.visibility = if (selected == "CLICK") android.view.View.GONE else android.view.View.VISIBLE
                        if (selected == "CLICK") {
                            steps[index] = steps[index].copy(keyCode = 0, modifierMask = 0, keyLabel = "")
                        }
                    }
                })
                rows.addView(row)
                rowFields.add(Triple(delay, typeSpinner, actionButton))
            }
        }

        content.addView(Button(this).apply {
            text = "+ THÊM BƯỚC"
            setOnClickListener {
                if (steps.size >= 20) {
                    Toast.makeText(this@MainActivity, "Mỗi phím tối đa 20 bước", Toast.LENGTH_SHORT).show()
                } else {
                    val previous = steps.lastOrNull()
                    steps.add(MacroStep(previous?.x?.plus(10) ?: latestItem.x, previous?.y?.plus(10) ?: latestItem.y))
                    renderRows()
                }
            }
        })
        renderRows()
        val dialog = AlertDialog.Builder(this).setTitle("Chuỗi hành động - phím ${item.label}")
            .setView(ScrollView(this).apply { addView(content) })
            .setNegativeButton("Hủy", null).setNeutralButton("Xóa chuỗi", null)
            .setPositiveButton("Lưu", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val updated = mutableListOf<MacroStep>()
                rowFields.forEachIndexed { index, fields ->
                    val delay = fields.first.text.toString().toLongOrNull()
                    if (delay == null || delay !in 0L..60000L) {
                        Toast.makeText(this, "Thời gian chờ bước ${index + 1} không hợp lệ (0–60000 ms)", Toast.LENGTH_LONG).show()
                        fields.first.requestFocus()
                        return@setOnClickListener
                    }
                    val original = steps[index]
                    val type = actionValues[fields.second.selectedItemPosition]
                    if (type != "CLICK" && original.keyCode == 0) {
                        Toast.makeText(this, "Hãy chọn phím cho bước ${index + 1}", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                    updated.add(original.copy(delayMs = delay, actionType = type))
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
        if (::profileButton.isInitialized) profileButton.text = "QUẢN LÝ PROFILE: ${KeyMappingRepository.getActiveProfileName(this)}"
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
                text = "Phím: ${item.label}  (X:${item.x}, Y:${item.y})\nCỡ: ${item.sizeDp}px • Mờ nền: ${(item.opacity * 100).toInt()}%"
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
        // Mở lại giao diện nổi nếu trước đó người dùng đã nhấn Close.
        notifyServiceToReload()
    }
}