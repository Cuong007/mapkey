#!/usr/bin/env bash
set -euo pipefail

: "${APK_PATH:?APK_PATH is required}"
: "${APKTOOL_JAR:?APKTOOL_JAR is required}"
OUT_DIR="${OUT_DIR:-output}"
OLD_ID="com.example.mykeymapper"
NEW_ID="com.cuong007.mykeymap4"
WORK_DIR="$(pwd)/work-apk43"
DECODED="$WORK_DIR/decoded"
mkdir -p "$WORK_DIR" "$OUT_DIR"
rm -rf "$DECODED"

echo "[1/8] Verify source APK (APK 43 SHA-256 pinned)"
ACTUAL_SHA="$(sha256sum "$APK_PATH" | awk '{print $1}')"
EXPECTED_SHA="895f54f06d903a44fd23c5ad5b3b086398100040bb2aeda0dfc16c8c20cc3c05"
if [[ "$ACTUAL_SHA" != "$EXPECTED_SHA" ]]; then
  echo "Unexpected APK 43 SHA-256: $ACTUAL_SHA" >&2
  exit 1
fi

echo "[2/8] Decode APK 43"
java -jar "$APKTOOL_JAR" d -f "$APK_PATH" -o "$DECODED"

echo "[3/8] Change application ID and visible app name"
python3 - "$DECODED" "$OLD_ID" "$NEW_ID" <<'PY'
import pathlib, re, sys, xml.etree.ElementTree as ET
root = pathlib.Path(sys.argv[1])
old, new = sys.argv[2], sys.argv[3]
changed = []
for p in root.rglob("*"):
    if not p.is_file():
        continue
    try:
        text = p.read_bytes().decode("utf-8")
    except (UnicodeDecodeError, OSError):
        continue
    if old in text:
        p.write_text(text.replace(old, new), encoding="utf-8")
        changed.append(str(p.relative_to(root)))

# Set a unique Android application ID, while keeping component class names in
# their original DEX namespace. This is essential: class descriptors remain
# com.example.mykeymapper even though the installed package becomes new.
manifest = root / "AndroidManifest.xml"
tree = ET.parse(manifest)
app = tree.getroot()
app.set("package", new)
android = "{http://schemas.android.com/apk/res/android}"
app.set(android + "versionCode", "400")
app.set(android + "versionName", "4.0")
for parent in app.iter():
    for attr in ("name", "backupAgent", "appComponentFactory"):
        key = android + attr
        value = parent.get(key)
        if not value:
            continue
        if parent.tag in ("application", "activity", "activity-alias", "service", "receiver", "provider"):
            if value.startswith(new + "."):
                parent.set(key, old + value[len(new):])
            elif value.startswith("."):
                parent.set(key, old + value)
            elif "." not in value:
                parent.set(key, old + "." + value)
    authorities = parent.get(android + "authorities")
    if authorities and old in authorities:
        parent.set(android + "authorities", authorities.replace(old, new))
tree.write(manifest, encoding="utf-8", xml_declaration=True)

# Rename only the launcher label; preserve all other app text.
label_found = False
for p in (root / "res").glob("values*/strings.xml"):
    s = p.read_text(encoding="utf-8")
    s2, n = re.subn(
        r'(<string\s+name="app_name"[^>]*>).*?(</string>)',
        r'\1mykeymap_4.0\2',
        s,
        count=1,
        flags=re.S,
    )
    if n:
        p.write_text(s2, encoding="utf-8")
        label_found = True
if not label_found:
    raise SystemExit("Could not locate app_name string; refusing to build with an unchanged label")

# Confirm manifest identity and ensure the old ID is absent from package-level
# authorities / metadata. Old ID is intentionally retained in component class
# names and DEX descriptors.
check = ET.parse(manifest).getroot()
if check.get("package") != new:
    raise SystemExit("Manifest package ID was not updated")
print("Updated package references in", len(changed), "files")
print("New application ID:", new)
print("Original DEX class namespace retained:", old)

# The phrase helper needs the accessibility window tree to locate the focused
# editable field. APK 43's service config only requested key filtering and did
# not enable window-content retrieval, which makes getRootInActiveWindow()
# return null on devices where that capability is not declared.
xml_ns = "{http://schemas.android.com/apk/res/android}"
service_configs = []
for p in (root / "res").rglob("*.xml"):
    try:
        data = p.read_text(encoding="utf-8")
    except (UnicodeDecodeError, OSError):
        continue
    if "canRequestFilterKeyEvents" in data or "flagRequestFilterKeyEvents" in data:
        tree_cfg = ET.parse(p)
        cfg = tree_cfg.getroot()
        cfg.set(xml_ns + "canRetrieveWindowContent", "true")
        cfg.set(xml_ns + "accessibilityEventTypes", "typeAllMask")
        tree_cfg.write(p, encoding="utf-8", xml_declaration=True)
        service_configs.append(str(p.relative_to(root)))
if not service_configs:
    raise SystemExit("Could not find the APK accessibility-service configuration")
print("Enabled accessibility window-content retrieval in:", service_configs)
PY

echo "[4/8] Patch the existing APK 43 UI and key event flow for auto-click"
python3 - "$DECODED" <<'PY'
from pathlib import Path
import sys
root=Path(sys.argv[1])
main=root/'smali_classes3/com/example/mykeymapper/MainActivity.smali'
service=root/'smali_classes3/com/example/mykeymapper/KeyMapperService.smali'
ms=main.read_text()
ss=service.read_text()
needle='''    invoke-virtual {v1, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;)V

    move-object v4, v7'''
replacement='''    invoke-virtual {v1, v4}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;)V

    invoke-static {p0, v1}, Lcom/example/mykeymapper/AutoClickHelper;->addButton(Landroid/app/Activity;Landroid/widget/LinearLayout;)V
    invoke-static {p0, v1}, Lcom/example/mykeymapper/TextPhraseHelper;->addButton(Landroid/app/Activity;Landroid/widget/LinearLayout;)V

    move-object v4, v7'''
if ms.count(needle)!=1: raise SystemExit(f'MainActivity insertion anchor count={ms.count(needle)}')
ms=ms.replace(needle,replacement,1)
needle='''    invoke-virtual {v3, v4, v2}, Lcom/example/mykeymapper/KeyMappingRepository;->addOrUpdateKey(Landroid/content/Context;Lcom/example/mykeymapper/KeyMapItem;)V

    .line 186'''
replacement='''    invoke-virtual {v3, v4, v2}, Lcom/example/mykeymapper/KeyMappingRepository;->addOrUpdateKey(Landroid/content/Context;Lcom/example/mykeymapper/KeyMapItem;)V

    move/from16 v1, p3
    invoke-static {v0, v1}, Lcom/example/mykeymapper/AutoClickHelper;->onKeyCaptured(Landroid/content/Context;I)V
    invoke-static {v0, v1}, Lcom/example/mykeymapper/TextPhraseHelper;->onKeyCaptured(Landroid/content/Context;I)V

    .line 186'''
if ms.count(needle)!=1: raise SystemExit(f'capture hook anchor count={ms.count(needle)}')
ms=ms.replace(needle,replacement,1)
needle='''    check-cast v0, Landroid/widget/TextView;

    const/4 v1, 0x0

    if-nez v0, :cond_0'''
replacement='''    check-cast v0, Landroid/widget/TextView;

    invoke-static {p0, p1}, Lcom/example/mykeymapper/TextPhraseHelper;->handleKeyEvent(Landroid/content/Context;Landroid/view/KeyEvent;)Z
    move-result v2
    if-eqz v2, :text_phrase_not_handled
    const/4 v2, 0x1
    return v2
    :text_phrase_not_handled

    invoke-static {p0, p1, v0}, Lcom/example/mykeymapper/AutoClickHelper;->handleKeyEvent(Landroid/content/Context;Landroid/view/KeyEvent;Landroid/view/View;)Z
    move-result v2
    if-eqz v2, :auto_click_not_handled
    const/4 v2, 0x1
    return v2
    :auto_click_not_handled
    const/4 v1, 0x0

    if-nez v0, :cond_0'''
if ss.count(needle)!=1: raise SystemExit(f'onKeyEvent anchor count={ss.count(needle)}')
ss=ss.replace(needle,replacement,1)
needle='''    invoke-super {p0}, Landroid/accessibilityservice/AccessibilityService;->onDestroy()V'''
replacement='''    invoke-static {}, Lcom/example/mykeymapper/AutoClickHelper;->stopAll()V
    invoke-static {}, Lcom/example/mykeymapper/TextPhraseHelper;->stopAll()V

    invoke-super {p0}, Landroid/accessibilityservice/AccessibilityService;->onDestroy()V'''
if ss.count(needle)!=1: raise SystemExit(f'onDestroy anchor count={ss.count(needle)}')
ss=ss.replace(needle,replacement,1)
needle='''.method public onInterrupt()V
    .locals 0

    .line 376
    return-void'''
replacement='''.method public onInterrupt()V
    .locals 0

    .line 376
    invoke-static {}, Lcom/example/mykeymapper/AutoClickHelper;->stopAll()V
    invoke-static {}, Lcom/example/mykeymapper/TextPhraseHelper;->stopAll()V
    return-void'''
if ss.count(needle)!=1: raise SystemExit(f'onInterrupt anchor count={ss.count(needle)}')
ss=ss.replace(needle,replacement,1)
main.write_text(ms)
service.write_text(ss)
print('Patched MainActivity and KeyMapperService smali')
PY

echo "[5/8] Compile the auto-click helper into an additional DEX"
ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p "$WORK_DIR/helper-classes" "$WORK_DIR/helper-dex"
javac -source 8 -target 8 -classpath "$ANDROID_JAR" -d "$WORK_DIR/helper-classes" tools/AutoClickHelper.java tools/TextPhraseHelper.java
d8 --lib "$ANDROID_JAR" --min-api 26 --output "$WORK_DIR/helper-dex" $(find "$WORK_DIR/helper-classes" -name '*.class')

echo "[6/8] Rebuild decoded APK resources and original DEX"
java -jar "$APKTOOL_JAR" b "$DECODED" --use-aapt2 -o "$WORK_DIR/mykeymap-unsigned.apk"
cp "$WORK_DIR/helper-dex/classes.dex" "$WORK_DIR/classes4.dex"
(cd "$WORK_DIR" && zip -q "$WORK_DIR/mykeymap-unsigned.apk" classes4.dex)

echo "[7/8] Align and sign with a new debug key"
keytool -genkeypair -v \
  -keystore "$WORK_DIR/mykeymap4-debug.keystore" \
  -storepass android -keypass android \
  -alias mykeymap4 -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=MyKeyMap 4.0, OU=Build, O=MyKeyMap, L=NA, S=NA, C=VN"
zipalign -f -p 4 "$WORK_DIR/mykeymap-unsigned.apk" "$WORK_DIR/mykeymap-aligned.apk"
apksigner sign \
  --ks "$WORK_DIR/mykeymap4-debug.keystore" \
  --ks-key-alias mykeymap4 \
  --ks-pass pass:android --key-pass pass:android \
  --out "$OUT_DIR/mykeymap_4.0.apk" \
  "$WORK_DIR/mykeymap-aligned.apk"
apksigner verify --verbose "$OUT_DIR/mykeymap_4.0.apk"

echo "[8/8] Remove temporary decoded sources; publish APK only"
rm -rf "$DECODED" "$WORK_DIR/helper-classes" "$WORK_DIR/helper-dex"
rm -f "$WORK_DIR/decoded-project.zip" "$OUT_DIR/decoded-project.zip"
echo "Built: $OUT_DIR/mykeymap_4.0.apk"
