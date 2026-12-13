package com.example.mykeymapper

import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.TextView

/**
 * Experimental key output bridge. It can send events only through the current
 * editor InputConnection; Android does not provide a general system-wide
 * injection API to ordinary IMEs.
 */
class MyKeyInputMethod : InputMethodService() {
    companion object {
        @Volatile private var activeInstance: MyKeyInputMethod? = null

        fun sendKeyStroke(keyCode: Int, modifierMask: Int): Boolean {
            val service = activeInstance ?: return false
            val connection = service.currentInputConnection ?: return false
            return sendTo(connection, keyCode, modifierMask)
        }

        private fun sendTo(connection: InputConnection, keyCode: Int, modifierMask: Int): Boolean {
            val modifiers = listOf(
                KeyEvent.META_CTRL_ON to KeyEvent.KEYCODE_CTRL_LEFT,
                KeyEvent.META_ALT_ON to KeyEvent.KEYCODE_ALT_LEFT,
                KeyEvent.META_SHIFT_ON to KeyEvent.KEYCODE_SHIFT_LEFT,
                KeyEvent.META_META_ON to KeyEvent.KEYCODE_META_LEFT
            ).filter { modifierMask and it.first != 0 }
            val downTime = SystemClock.uptimeMillis()
            fun event(action: Int, code: Int, meta: Int): Boolean =
                connection.sendKeyEvent(KeyEvent(downTime, SystemClock.uptimeMillis(), action, code, 0, meta))
            for ((_, code) in modifiers) {
                if (!event(KeyEvent.ACTION_DOWN, code, modifierMask)) return false
            }
            val keySent = event(KeyEvent.ACTION_DOWN, keyCode, modifierMask) &&
                event(KeyEvent.ACTION_UP, keyCode, modifierMask)
            for ((_, code) in modifiers.asReversed()) {
                if (!event(KeyEvent.ACTION_UP, code, modifierMask)) return false
            }
            return keySent
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        activeInstance = this
    }

    override fun onFinishInput() {
        if (activeInstance === this) activeInstance = null
        super.onFinishInput()
    }

    override fun onCreateInputView(): View {
        return TextView(this).apply {
            text = "MyKeyMapper • Bàn phím thử nghiệm"
            textSize = 13f
            setPadding(16, 12, 16, 12)
        }
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }
}
