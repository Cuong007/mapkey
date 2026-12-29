package com.example.mykeymapper;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class TextPhraseHelper {
    private static final String PREFS = "key_mapper_prefs";
    private static final String PENDING = "text_phrase_pending_value";
    private static final Map<String, Boolean> CONSUMED = new ConcurrentHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private TextPhraseHelper() {}

    private static String profile(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("active_profile", "Mặc định");
    }

    private static String phraseKey(Context c, int keyCode) {
        return "text_phrase_" + profile(c) + "_" + keyCode;
    }

    private static String eventKey(KeyEvent e) {
        return e.getDeviceId() + ":" + e.getKeyCode();
    }

    public static void addButton(final Activity activity, LinearLayout layout) {
        Button button = new Button(activity);
        button.setText("＋ THÊM PHÍM GÕ CỤM TỪ");
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.rgb(46, 125, 50));
        button.setOnClickListener(v -> showPhraseDialog(activity));
        layout.addView(button);
    }

    private static void showPhraseDialog(final Activity activity) {
        final EditText phrase = new EditText(activity);
        phrase.setSingleLine(false);
        phrase.setMinLines(2);
        phrase.setMaxLines(5);
        phrase.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        phrase.setHint("Ví dụ: hello world");
        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(phrase, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(activity)
                .setTitle("Cài đặt phím gõ cụm từ")
                .setMessage("Nhập nội dung cần gõ, sau đó nhấn phím vật lý muốn gán.")
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Tiếp tục chọn phím", (dialog, which) -> {
                    String value = phrase.getText().toString();
                    if (value.trim().isEmpty()) {
                        Toast.makeText(activity, "Vui lòng nhập cụm từ", Toast.LENGTH_LONG).show();
                        return;
                    }
                    activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit().putString(PENDING, value).apply();
                    MAIN.postDelayed(() -> activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit().remove(PENDING).apply(), 120000L);
                    try {
                        Method method = activity.getClass().getDeclaredMethod("showCaptureKeyDialog");
                        method.setAccessible(true);
                        method.invoke(activity);
                    } catch (Exception e) {
                        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(PENDING).apply();
                        Toast.makeText(activity, "Không mở được hộp thoại chọn phím", Toast.LENGTH_LONG).show();
                    }
                }).show();
    }

    public static void onKeyCaptured(Context context, int keyCode) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String pending = prefs.getString(PENDING, null);
        if (pending == null) return;
        prefs.edit().putString(phraseKey(context, keyCode), pending).remove(PENDING).apply();
    }

    // Search the active accessibility tree. Android/WebView editors do not
    // consistently report input focus through findFocus(FOCUS_INPUT), and some
    // expose accessibility focus instead. Prefer focused editable nodes; if the
    // app exposes neither focus flag, use the only available visible editor.
    private static AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node, int depth,
                                                        boolean requireFocus) {
        if (node == null || depth > 40) return null;
        if (node.isEditable() && node.isEnabled() && node.isVisibleToUser()
                && (!requireFocus || node.isFocused() || node.isAccessibilityFocused())) {
            return AccessibilityNodeInfo.obtain(node);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findEditable(child, depth + 1, requireFocus);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    public static boolean handleKeyEvent(Context context, KeyEvent event) {
        String id = eventKey(event);
        if (event.getAction() == KeyEvent.ACTION_UP) {
            return CONSUMED.remove(id) != null;
        }
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

        if (CONSUMED.containsKey(id)) return true;
        String phrase = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(phraseKey(context, event.getKeyCode()), null);
        if (phrase == null) return false;
        if (event.getRepeatCount() != 0) return true;

        // A phrase mapping takes precedence over the ordinary click mapping for
        // the same physical key. Consume it even if the current app refuses text
        // insertion, so it can never fall through and trigger an unrelated click.
        CONSUMED.put(id, Boolean.TRUE);

        AccessibilityService service = (AccessibilityService) context;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return true;
        AccessibilityNodeInfo target = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (target != null && (!target.isEditable() || !target.isEnabled())) {
            target.recycle();
            target = null;
        }
        if (target == null) target = findEditable(root, 0, true);
        if (target == null) target = findEditable(root, 0, false);

        // Some WebView/Chrome editors expose the editable node but reject
        // ACTION_SET_TEXT. Try replacing the selected text first, then paste.
        if (target != null) {
            CharSequence oldSequence = target.getText();
            String oldText = oldSequence == null ? "" : oldSequence.toString();
            int start = target.getTextSelectionStart();
            int end = target.getTextSelectionEnd();
            if (start < 0 || end < 0) {
                start = oldText.length();
                end = start;
            }
            start = Math.max(0, Math.min(start, oldText.length()));
            end = Math.max(0, Math.min(end, oldText.length()));
            int left = Math.min(start, end);
            int right = Math.max(start, end);
            String combined = oldText.substring(0, left) + phrase + oldText.substring(right);

            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, combined);
            boolean changed = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            if (changed) {
                int cursor = left + phrase.length();
                Bundle selection = new Bundle();
                selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor);
                selection.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor);
                target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection);
            } else {
                try {
                    android.content.ClipboardManager clipboard =
                            (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("MyKeyMap", phrase));
                        target.performAction(AccessibilityNodeInfo.ACTION_PASTE);
                    }
                } catch (Exception ignored) {}
            }
            target.recycle();
        }
        root.recycle();
        return true;
    }

    public static void stopAll() {
        CONSUMED.clear();
    }
}
