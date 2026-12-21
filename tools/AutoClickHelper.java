package com.example.mykeymapper;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Path;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class AutoClickHelper {
    private static final String PREFS = "key_mapper_prefs";
    private static final String PENDING = "auto_click_pending_interval";
    // A physical key is identified by both its key code and input device.
    private static final Map<String, Runner> RUNNERS = new ConcurrentHashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static InputManager inputManager;
    private static InputManager.InputDeviceListener deviceListener;

    private AutoClickHelper() {}

    private static String profile(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString("active_profile", "Mặc định");
    }

    private static String intervalKey(Context context, int keyCode) {
        return "auto_click_interval_" + profile(context) + "_" + keyCode;
    }

    private static String runnerKey(int keyCode, int deviceId) {
        return deviceId + ":" + keyCode;
    }

    public static void addButton(final Activity activity, LinearLayout layout) {
        Button button = new Button(activity);
        button.setText("＋ THÊM PHÍM AUTO CLICK");
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.rgb(21, 101, 192));
        button.setOnClickListener(v -> showIntervalDialog(activity));
        layout.addView(button);
    }

    private static void showIntervalDialog(final Activity activity) {
        final EditText interval = new EditText(activity);
        interval.setSingleLine(true);
        interval.setInputType(InputType.TYPE_CLASS_NUMBER);
        interval.setText("100");
        interval.setHint("Thời gian lặp (ms)");
        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(interval, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(activity)
                .setTitle("Cài đặt phím auto click")
                .setMessage("Nhập khoảng thời gian giữa hai lần click (ms). Sau đó nhấn phím cần gán.")
                .setView(box)
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Tiếp tục chọn phím", (dialog, which) -> {
                    int ms;
                    try { ms = Integer.parseInt(interval.getText().toString().trim()); }
                    catch (Exception e) { ms = 100; }
                    if (ms < 50 || ms > 60000) {
                        Toast.makeText(activity, "Thời gian hợp lệ: 50–60000 ms", Toast.LENGTH_LONG).show();
                        return;
                    }
                    activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit().putInt(PENDING, ms).apply();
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

    // Called by the existing key-capture flow after it has saved the new mapping.
    // Capturing a normal key intentionally clears any stale auto-click setting.
    public static void onKeyCaptured(Context context, int keyCode) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = intervalKey(context, keyCode);
        int pending = prefs.getInt(PENDING, 0);
        android.content.SharedPreferences.Editor editor = prefs.edit().remove(PENDING);
        if (pending > 0) editor.putInt(key, pending); else editor.remove(key);
        editor.apply();
    }

    public static boolean handleKeyEvent(Context context, KeyEvent event, View marker) {
        final int keyCode = event.getKeyCode();
        final int deviceId = event.getDeviceId();
        final String id = runnerKey(keyCode, deviceId);

        // Only consume the matching key-up that terminates a runner. This avoids
        // swallowing ordinary typing when an old preference is left behind.
        if (event.getAction() == KeyEvent.ACTION_UP) {
            Runner running = RUNNERS.get(id);
            if (running == null) return false;
            stop(id);
            return true;
        }

        // Ignore ACTION_MULTIPLE and any non-down events. In particular, do not
        // blanket-consume a key just because an interval preference exists.
        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;

        Runner running = RUNNERS.get(id);
        if (running != null) return true; // consume hardware key-repeat while held

        int interval = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(intervalKey(context, keyCode), 0);

        // A stale Auto Click preference must never disable a key whose mapping /
        // overlay marker has been removed. Let Android deliver that key normally.
        if (interval <= 0 || marker == null || marker.getWidth() <= 0 || marker.getHeight() <= 0)
            return false;

        if (event.getRepeatCount() != 0) return false;
        start((AccessibilityService) context, keyCode, interval, marker, deviceId);
        return RUNNERS.containsKey(id);
    }

    private static void start(AccessibilityService service, int keyCode, int interval, View marker, int deviceId) {
        String id = runnerKey(keyCode, deviceId);
        stop(id);
        Runner runner = new Runner(service, id, keyCode, interval, marker, deviceId);
        RUNNERS.put(id, runner);
        registerDeviceListener(service);
        runner.run();
    }

    private static void registerDeviceListener(Context context) {
        if (inputManager != null) return;
        inputManager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
        if (inputManager == null) return;
        deviceListener = new InputManager.InputDeviceListener() {
            @Override public void onInputDeviceAdded(int id) {}
            @Override public void onInputDeviceChanged(int id) {}
            @Override public void onInputDeviceRemoved(int id) {
                for (Map.Entry<String, Runner> entry : RUNNERS.entrySet()) {
                    if (entry.getValue().deviceId == id) stop(entry.getKey());
                }
            }
        };
        inputManager.registerInputDeviceListener(deviceListener, MAIN);
    }

    private static void unregisterDeviceListenerIfIdle() {
        if (!RUNNERS.isEmpty() || inputManager == null || deviceListener == null) return;
        try { inputManager.unregisterInputDeviceListener(deviceListener); } catch (Exception ignored) {}
        inputManager = null;
        deviceListener = null;
    }

    private static void stop(String id) {
        Runner runner = RUNNERS.remove(id);
        if (runner != null) MAIN.removeCallbacks(runner);
        unregisterDeviceListenerIfIdle();
    }

    public static void stopAll() {
        for (String id : RUNNERS.keySet()) stop(id);
    }

    private static final class Runner implements Runnable {
        final AccessibilityService service;
        final String id;
        final int keyCode;
        final int interval;
        final View marker;
        final int deviceId;

        Runner(AccessibilityService service, String id, int keyCode, int interval, View marker, int deviceId) {
            this.service = service;
            this.id = id;
            this.keyCode = keyCode;
            this.interval = interval;
            this.marker = marker;
            this.deviceId = deviceId;
        }

        @Override public void run() {
            if (RUNNERS.get(id) != this) return;
            try {
                if (marker == null || marker.getWidth() <= 0 || marker.getHeight() <= 0) {
                    stop(id);
                    return;
                }
                int[] location = new int[2];
                marker.getLocationOnScreen(location);
                float x = location[0] + marker.getWidth() / 2f;
                float y = location[1] + marker.getHeight() / 2f;
                Path path = new Path();
                path.moveTo(x, y);
                long duration = Math.max(1L, Math.min(40L, interval / 2L));
                GestureDescription gesture = new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(path, 0L, duration)).build();
                service.dispatchGesture(gesture, null, null);
            } catch (Exception ignored) {
                stop(id);
                return;
            }
            if (RUNNERS.get(id) == this) MAIN.postDelayed(this, interval);
        }
    }
}
