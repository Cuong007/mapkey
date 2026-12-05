package com.example.mykeymapper

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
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
                text = "Phím: $keyName  (X:${item.x}, Y:${item.y})"
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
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