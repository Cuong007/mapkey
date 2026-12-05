package com.mapkey.mapper

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var keyInput: EditText
    private lateinit var xInput: EditText
    private lateinit var yInput: EditText
    private lateinit var actionSpinner: Spinner

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFFF4F6FC.toInt())
        }
        root.addView(TextView(this).apply {
            text = "MAPKEY  /  v1.0"
            textSize = 26f
            setTextColor(0xFF172554.toInt())
        })
        root.addView(TextView(this).apply {
            text = "Gán phím USB / Bluetooth thành thao tác chạm trên màn hình"
            textSize = 14f
            setPadding(0, 6, 0, 20)
        })
        root.addView(button("1. Bật quyền Accessibility") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        root.addView(button("2. Cấp quyền hiển thị nổi") {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else Toast.makeText(this, "Đã cấp quyền hiển thị nổi", Toast.LENGTH_SHORT).show()
        })
        root.addView(TextView(this).apply {
            text = "THÊM ÁNH XẠ PHÍM"
            textSize = 16f
            setPadding(0, 22, 0, 8)
            setTextColor(0xFF172554.toInt())
        })
        keyInput = field("Phím (W, A, S, D...)")
        xInput = field("Tọa độ X (%) 0 - 100")
        yInput = field("Tọa độ Y (%) 0 - 100")
        root.addView(keyInput)
        root.addView(xInput)
        root.addView(yInput)
        actionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("TAP", "HOLD"))
        }
        root.addView(actionSpinner)
        root.addView(button("Lưu ánh xạ") { saveMapping() })
        root.addView(TextView(this).apply {
            text = "DANH SÁCH ÁNH XẠ"
            textSize = 16f
            setPadding(0, 20, 0, 8)
            setTextColor(0xFF172554.toInt())
        })
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        root.addView(TextView(this).apply {
            text = "Lưu ý: cần bật dịch vụ Mapkey trong Accessibility. Một số game có thể chặn thao tác giả lập hoặc bàn phím ngoài."
            textSize = 12f
            setPadding(0, 20, 0, 0)
        })
        setContentView(ScrollView(this).apply { addView(root) })
        refreshList()
    }

    private fun field(hintText: String) = EditText(this).apply {
        hint = hintText
        textSize = 14f
        singleLine = true
        setPadding(12, 8, 12, 8)
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun saveMapping() {
        val key = keyInput.text.toString().trim().uppercase()
        val x = xInput.text.toString().toFloatOrNull()
        val y = yInput.text.toString().toFloatOrNull()
        if (key.length != 1 || x == null || y == null || x !in 0f..100f || y !in 0f..100f) {
            Toast.makeText(this, "Nhập 1 ký tự và tọa độ X/Y từ 0 đến 100", Toast.LENGTH_LONG).show()
            return
        }
        MappingStore.save(this, KeyMapping(key, x, y, actionSpinner.selectedItem.toString()))
        keyInput.text.clear(); xInput.text.clear(); yInput.text.clear()
        refreshList()
    }

    private fun refreshList() {
        list.removeAllViews()
        MappingStore.all(this).forEach { mapping ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = "${mapping.key}  →  ${mapping.action}  @ ${mapping.xPercent.toInt()}%, ${mapping.yPercent.toInt()}%"
                textSize = 14f
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Button(this).apply {
                text = "Xóa"
                setOnClickListener { MappingStore.remove(this@MainActivity, mapping.key); refreshList() }
            })
            list.addView(row)
        }
        if (list.childCount == 0) list.addView(TextView(this).apply { text = "Chưa có ánh xạ. Hãy thêm phím ở phía trên." })
    }
}
