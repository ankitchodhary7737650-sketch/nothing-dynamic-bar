#!/usr/bin/env bash
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
SDK_JAR="${ANDROID_JAR:-$PROJ/sdk/android.jar}"
BUILD="$PROJ/build"
OUT_APK="${1:-$BUILD/NothingDynamicBar.apk}"

if [ ! -f "$SDK_JAR" ]; then
  echo "android.jar not found at $SDK_JAR"
  echo "Set ANDROID_JAR=/path/to/android.jar or download Android platform-34 android.jar into sdk/android.jar"
  exit 1
fi

rm -rf "$BUILD/compiled_res.zip" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/unsigned.apk" "$BUILD/withdex.apk" "$BUILD/aligned.apk" "$BUILD/sources.txt"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$(dirname "$OUT_APK")"

echo "[1/6] Compiling resources (aapt2 compile)..."
aapt2 compile --dir "$PROJ/res" -o "$BUILD/compiled_res.zip"

echo "[2/6] Linking resources & manifest (aapt2 link)..."
aapt2 link \
  -I "$SDK_JAR" \
  --manifest "$PROJ/AndroidManifest.xml" \
  -A "$PROJ/assets" \
  -o "$BUILD/unsigned.apk" \
  --java "$BUILD/gen" \
  --auto-add-overlay \
  "$BUILD/compiled_res.zip"

echo "[3/6] Compiling Java sources (javac)..."
find "$PROJ/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
javac --release 11 -classpath "$SDK_JAR" -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "[4/6] Converting bytecode to DEX (d8)..."
# shellcheck disable=SC2046
d8 --min-api 26 --lib "$SDK_JAR" --output "$BUILD/dex" $(find "$BUILD/classes" -name "*.class")

cp "$BUILD/unsigned.apk" "$BUILD/withdex.apk"
(cd "$BUILD/dex" && zip -u -0 "$BUILD/withdex.apk" classes.dex >/dev/null)

echo "[5/6] 4-byte aligning APK (required for Android 11+)..."
if command -v zipalign >/dev/null 2>&1; then
  zipalign -f -p 4 "$BUILD/withdex.apk" "$BUILD/aligned.apk"
else
  python3 - "$BUILD/withdex.apk" "$BUILD/aligned.apk" <<'PY'
import sys, zipfile, struct, zlib
src, dst = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(src, "r") as zin, open(dst, "wb") as out:
    cd = []
    for info in zin.infolist():
        data = zin.read(info.filename)
        nb = info.filename.encode("utf-8")
        ct = zipfile.ZIP_STORED if info.filename == "resources.arsc" else info.compress_type
        if ct == zipfile.ZIP_STORED:
            comp = data
        else:
            c = zlib.compressobj(9, zlib.DEFLATED, -15)
            comp = c.compress(data) + c.flush()
        crc = zlib.crc32(data) & 0xffffffff
        off = out.tell()
        extra = b""
        if ct == zipfile.ZIP_STORED:
            align = 4096 if info.filename.endswith(".so") else 4
            rem = (off + 30 + len(nb)) % align
            if rem != 0:
                extra = b"\x00" * (align - rem)
        dt = (info.date_time[3] << 11) | (info.date_time[4] << 5) | (info.date_time[5] // 2)
        dd = ((info.date_time[0] - 1980) << 9) | (info.date_time[1] << 5) | info.date_time[2]
        out.write(struct.pack("<IHHHHHIIIHH", 0x04034b50, 20, 0, ct, dt, dd, crc, len(comp), len(data), len(nb), len(extra)) + nb + extra + comp)
        cd.append((nb, ct, dt, dd, crc, len(comp), len(data), off))
    cd_start = out.tell()
    for nb, ct, dt, dd, crc, cl, ul, off in cd:
        out.write(struct.pack("<IHHHHHHIIIHHHHHII", 0x02014b50, 20, 20, 0, ct, dt, dd, crc, cl, ul, len(nb), 0, 0, 0, 0, 0, off) + nb)
    cd_size = out.tell() - cd_start
    out.write(struct.pack("<IHHHHIIH", 0x06054b50, 0, 0, len(cd), len(cd), cd_size, cd_start, 0))
PY
fi

echo "[6/6] Signing APK (V2 + V3)..."
KS="${KEYSTORE_PATH:-$BUILD/release.jks}"
KS_ALIAS="${KEYSTORE_ALIAS:-nothingbar}"
KS_PASS="${KEYSTORE_PASS:-nothing123}"

if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=Nothing Dynamic Bar, OU=OpenSource, O=Android, C=IN"
fi

apksigner sign \
  --ks "$KS" \
  --ks-key-alias "$KS_ALIAS" \
  --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KS_PASS" \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$OUT_APK" \
  "$BUILD/aligned.apk"

apksigner verify --verbose "$OUT_APK" | head -n 6
echo "Done! Signed APK: $OUT_APK"
