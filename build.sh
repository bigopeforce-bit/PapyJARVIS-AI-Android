#!/bin/bash
# Build PapyJARVIS-Al-Android on this phone (Buddy's Linux/Alpine) without Gradle.
# Usage:
#   bash build.sh
# Output:
#   build/PapyJARVIS-Al-Android.apk
#
# Prereqs (first time): bash $HOME/.agents/skills/android-app/setup-toolchain.sh
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
BUILD="$PROJ/build"

# Android platform jar (prefer 36, fall back to 35)
SDK_JAR="${SDK_JAR:-$HOME/android-sdk/android-36/android.jar}"
if [ ! -f "$SDK_JAR" ] && [ -f "$HOME/android-sdk/android-35/android.jar" ]; then
  SDK_JAR="$HOME/android-sdk/android-35/android.jar"
fi

# Signing key (same debug-style key used for Buddy-built apps)
KEYDIR="$HOME/.buddy/keys"
KEYSTORE="$KEYDIR/apps.jks"
KEYPASS_FILE="$KEYDIR/password"

echo "==> PapyJARVIS-Al-Android build"
echo "    project: $PROJ"
echo "    sdk:     $SDK_JAR"

# --- tool checks ---
for t in javac java d8 aapt2 apksigner keytool python3; do
  command -v "$t" >/dev/null 2>&1 || {
    echo "Missing tool: $t" >&2
    echo "Run: bash \$HOME/.agents/skills/android-app/setup-toolchain.sh" >&2
    exit 1
  }
done
[ -f "$SDK_JAR" ] || {
  echo "Missing android.jar at $SDK_JAR" >&2
  echo "Run: bash \$HOME/.agents/skills/android-app/setup-toolchain.sh" >&2
  exit 1
}

rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" \
         "$BUILD/vault_classes" "$BUILD/vault_dex" "$BUILD/tools_classes" "$BUILD/assets"

# --- 1. Build encrypted vault (secondary DEX + creator photo) ---
echo "1/6 Vault"
javac --release 17 -classpath "$SDK_JAR" -d "$BUILD/vault_classes" \
  "$PROJ"/vault_src/com/papyjarvis/vault/*.java

d8 --min-api 26 --lib "$SDK_JAR" --output "$BUILD/vault_dex" \
  $(find "$BUILD/vault_classes" -name '*.class')

javac --release 17 -d "$BUILD/tools_classes" "$PROJ/tools/EncryptVault.java"
java -cp "$BUILD/tools_classes" EncryptVault \
  "$BUILD/vault_dex/classes.dex" \
  "$PROJ/tools/creator_pic.jpg" \
  "$BUILD/assets/neural_cache.bin"

# --- 2. Compile resources ---
echo "2/6 Resources"
RES_ZIP=()
if [ -d "$PROJ/res" ] && [ -n "$(ls -A "$PROJ/res" 2>/dev/null)" ]; then
  mkdir -p "$BUILD/res_flat"
  aapt2 compile --dir "$PROJ/res" -o "$BUILD/res_flat/res.zip"
  RES_ZIP=("$BUILD/res_flat/res.zip")
fi

ASSETS=()
[ -d "$BUILD/assets" ] && ASSETS=(-A "$BUILD/assets")

aapt2 link \
  -I "$SDK_JAR" \
  --manifest "$PROJ/AndroidManifest.xml" \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  "${ASSETS[@]}" \
  --java "$BUILD/gen" \
  -o "$BUILD/base.apk" \
  "${RES_ZIP[@]}"

# --- 3. Compile main Java sources ---
echo "3/6 Java"
javac --release 17 -classpath "$SDK_JAR" -encoding UTF-8 -Xlint:-options -nowarn \
  -d "$BUILD/classes" \
  $(find "$BUILD/gen" "$PROJ/src" -name '*.java')

# --- 4. Dex ---
echo "4/6 Dex"
d8 --min-api 26 --lib "$SDK_JAR" --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class')

# --- 5. Package APK (add classes.dex; align stored entries) ---
echo "5/6 Package"
python3 - "$BUILD/base.apk" "$BUILD/dex/classes.dex" "$BUILD/unsigned.apk" <<'PY'
import sys, zipfile
src, dex, dst = sys.argv[1:]
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, 'w') as zout:
    items = [(i, zin.read(i.filename)) for i in zin.infolist()]
    dex_info = zipfile.ZipInfo('classes.dex')
    dex_info.compress_type = zipfile.ZIP_DEFLATED
    items.append((dex_info, open(dex, 'rb').read()))
    for info, data in items:
        out = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        out.compress_type = info.compress_type
        out.external_attr = info.external_attr
        if out.compress_type == zipfile.ZIP_STORED:
            # align stored entry data to 4 bytes
            start = zout.fp.tell() + 30 + len(out.filename.encode('utf-8')) + len(out.extra)
            pad = (-start) % 4
            out.extra = (out.extra or b'') + (b'\x00' * pad)
        zout.writestr(out, data)
PY

# --- 6. Sign ---
echo "6/6 Sign"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$KEYDIR"
  chmod 700 "$KEYDIR"
  head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24 > "$KEYPASS_FILE"
  chmod 600 "$KEYPASS_FILE"
  keytool -genkeypair -keystore "$KEYSTORE" -alias apps -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$(cat "$KEYPASS_FILE")" -keypass "$(cat "$KEYPASS_FILE")" \
    -dname "CN=Buddy apps" >/dev/null 2>&1
fi

apksigner sign \
  --ks "$KEYSTORE" \
  --ks-key-alias apps \
  --ks-pass "file:$KEYPASS_FILE" \
  --out "$BUILD/PapyJARVIS-Al-Android.apk" \
  "$BUILD/unsigned.apk"

apksigner verify "$BUILD/PapyJARVIS-Al-Android.apk" >/dev/null
echo "BUILD SUCCESS: $BUILD/PapyJARVIS-Al-Android.apk"
ls -lh "$BUILD/PapyJARVIS-Al-Android.apk"
