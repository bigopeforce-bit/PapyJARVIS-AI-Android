#!/bin/bash
set -e
export PATH="/data/user/0/com.agy/files/usr/bin:/system/bin:/system/xbin:$PATH"
PROJ="/data/user/0/com.agy/files/.gemini/antigravity-app/scratch/JarvisAI"
SDK="/data/user/0/com.agy/files/android-sdk/platforms/android-35/android.jar"
KEYSTORE="/data/user/0/com.agy/files/.gemini/antigravity-app/scratch/debug.keystore"
BUILD="$PROJ/build"

rm -rf "$BUILD"
mkdir -p "$BUILD/res_flat" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" \
         "$BUILD/vault_classes" "$BUILD/vault_dex" "$BUILD/tools_classes" "$BUILD/assets"

# 0. Build & encrypt secondary Vault DEX + photo into assets/neural_cache.bin
javac --release 17 -cp "$SDK" -d "$BUILD/vault_classes" \
  "$PROJ/vault_src/com/jarvis/vault/"*.java
d8 --min-api 26 --lib "$SDK" --output "$BUILD/vault_dex" \
  $(find "$BUILD/vault_classes" -name "*.class")
javac --release 17 -d "$BUILD/tools_classes" "$PROJ/tools/EncryptVault.java"
java -cp "$BUILD/tools_classes" EncryptVault \
  "$BUILD/vault_dex/classes.dex" \
  "$PROJ/tools/creator_pic.jpg" \
  "$BUILD/assets/neural_cache.bin"

# 1. Compile resources
aapt2 compile --dir "$PROJ/res" -o "$BUILD/res_flat/"

# 2. Link resources & assets + generate R.java
aapt2 link \
  -I "$SDK" \
  -A "$BUILD/assets" \
  --manifest "$PROJ/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  -o "$BUILD/unsigned.apk" \
  "$BUILD/res_flat/"*.flat

# 3. Compile main Java sources
javac --release 17 -cp "$SDK" -d "$BUILD/classes" \
  "$BUILD/gen/com/jarvis/ai/R.java" \
  "$PROJ/src/com/jarvis/ai/"*.java

# 4. Dex main classes
d8 --min-api 26 --lib "$SDK" --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name "*.class")

# 5. Add classes.dex to APK
cd "$BUILD/dex"
zip -j "$BUILD/unsigned.apk" classes.dex

# 6. Zipalign & Sign
zipalign -f -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$BUILD/JarvisAI.apk" "$BUILD/aligned.apk"

echo "BUILD_SUCCESS: $BUILD/JarvisAI.apk"
ls -lh "$BUILD/JarvisAI.apk"
