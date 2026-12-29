# MyKeyMap 4.0 reconstruction from APK 43

This branch builds an independent MyKeyMap 4.0 APK from the verified APK 43 baseline.
The Android application ID is `com.cuong007.mykeymap4`, so it can be installed beside
the original app and MyKeyMap 3.0.

## Added text phrase mapping

The main screen includes **THÊM PHÍM GÕ CỤM TỪ**. Enter a phrase, capture a physical
keyboard key, then press that key while an editable text field is focused. The helper
inserts the phrase at the current selection/cursor using Android Accessibility text
actions. It does not emulate an on-screen keyboard or use Shizuku.

Android apps vary in their accessibility support. Phrase insertion may not work in
non-editable controls, custom editors, secure fields, or apps that reject
`ACTION_SET_TEXT`. When insertion cannot be performed, the physical key is allowed
to continue through the existing key handling path.

The original APK 43 features and the Auto Click helper are retained. The workflow
publishes only `mykeymap_4.0.apk`; temporary decoded files are not uploaded.

This is a reconstructed APK project using decoded resources and smali, not the
original Kotlin/Android Studio source. The build verifies the APK 43 SHA-256 before
rebuilding. The current CI creates a fresh debug signing key per build, so later
updates may require uninstalling the previous 4.0 build first (back up profiles).
