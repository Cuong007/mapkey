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

echo "[1/6] Verify source APK"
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
import pathlib, re, sys
root = pathlib.Path(sys.argv[1])
old, new = sys.argv[2], sys.argv[3]
changed = []
for p in root.rglob("*"):
    if not p.is_file():
        continue
    try:
        data = p.read_bytes()
        text = data.decode("utf-8")
    except (UnicodeDecodeError, OSError):
        continue
    if old in text:
        p.write_text(text.replace(old, new), encoding="utf-8")
        changed.append(str(p.relative_to(root)))

manifest = root / "AndroidManifest.xml"
m = manifest.read_text(encoding="utf-8")
if f'package="{new}"' not in m:
    if f'package="{old}"' not in m:
        raise SystemExit("Could not find expected package name in decoded AndroidManifest.xml")
    m = m.replace(f'package="{old}"', f'package="{new}"')
    manifest.write_text(m, encoding="utf-8")

# Rename only the app's launcher label; leave all feature strings untouched.
for p in (root / "res").glob("values*/strings.xml"):
    s = p.read_text(encoding="utf-8")
    s2 = re.sub(
        r'(<string\\s+name="app_name"[^>]*>).*?(</string>)',
        r'\\1mykeymap_3.0\\2',
        s,
        count=1,
        flags=re.S,
    )
    if s2 != s:
        p.write_text(s2, encoding="utf-8")

# The decoded app must no longer contain the original app ID in text files.
remaining = []
for p in root.rglob("*"):
    if p.is_file():
        try:
            if old in p.read_text(encoding="utf-8"):
                remaining.append(str(p.relative_to(root)))
        except (UnicodeDecodeError, OSError):
            pass
if remaining:
    raise SystemExit("Old package ID remains in: " + ", ".join(remaining[:20]))
print("Updated package references in", len(changed), "files")
print("New application ID:", new)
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
  zip -qr "$(pwd)/decoded-project.zip" decoded
)
cp "$WORK_DIR/decoded-project.zip" "$OUT_DIR/decoded-project.zip"
echo "Built: $OUT_DIR/mykeymap_3.0.apk"
