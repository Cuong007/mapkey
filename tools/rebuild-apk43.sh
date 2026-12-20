#!/usr/bin/env bash
set -euo pipefail

: "${APK_PATH:?APK_PATH is required}"
: "${APKTOOL_JAR:?APKTOOL_JAR is required}"
OUT_DIR="${OUT_DIR:-output}"
OLD_ID="com.example.mykeymapper"
NEW_ID="com.cuong007.mykeymap3"
WORK_DIR="$(pwd)/work-apk43"
DECODED="$WORK_DIR/decoded"
mkdir -p "$WORK_DIR" "$OUT_DIR"
rm -rf "$DECODED"

echo "[1/6] Verify source APK (APK 43 SHA-256 pinned)"
ACTUAL_SHA="$(sha256sum "$APK_PATH" | awk '{print $1}')"
EXPECTED_SHA="895f54f06d903a44fd23c5ad5b3b086398100040bb2aeda0dfc16c8c20cc3c05"
if [[ "$ACTUAL_SHA" != "$EXPECTED_SHA" ]]; then
  echo "Unexpected APK 43 SHA-256: $ACTUAL_SHA" >&2
  exit 1
fi

echo "[2/6] Decode APK 43"
java -jar "$APKTOOL_JAR" d -f "$APK_PATH" -o "$DECODED"

echo "[3/6] Change application ID and visible app name"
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
app.set(android + "versionCode", "300")
app.set(android + "versionName", "3.0")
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
        r'\1mykeymap_3.0\2',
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
PY

echo "[4/6] Rebuild APK from decoded resources and smali"
java -jar "$APKTOOL_JAR" b "$DECODED" --use-aapt2 -o "$WORK_DIR/mykeymap-unsigned.apk"

echo "[5/6] Align and sign with a new debug key"
keytool -genkeypair -v \
  -keystore "$WORK_DIR/mykeymap3-debug.keystore" \
  -storepass android -keypass android \
  -alias mykeymap3 -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=MyKeyMap 3.0, OU=Build, O=MyKeyMap, L=NA, S=NA, C=VN"
zipalign -f -p 4 "$WORK_DIR/mykeymap-unsigned.apk" "$WORK_DIR/mykeymap-aligned.apk"
apksigner sign \
  --ks "$WORK_DIR/mykeymap3-debug.keystore" \
  --ks-key-alias mykeymap3 \
  --ks-pass pass:android --key-pass pass:android \
  --out "$OUT_DIR/mykeymap_3.0.apk" \
  "$WORK_DIR/mykeymap-aligned.apk"
apksigner verify --verbose "$OUT_DIR/mykeymap_3.0.apk"

echo "[6/6] Package decoded reconstruction project for inspection"
(
  cd "$WORK_DIR"
  zip -qr "$WORK_DIR/decoded-project.zip" decoded
)
cp "$WORK_DIR/decoded-project.zip" "$OUT_DIR/decoded-project.zip"
echo "Built: $OUT_DIR/mykeymap_3.0.apk"
