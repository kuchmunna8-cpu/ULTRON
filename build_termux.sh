#!/data/data/com.termux/files/usr/bin/bash
# ULTRON AI 2.0 - Termux build helper
set -e
: "${ANDROID_HOME:=$HOME/android-sdk}"
if [ ! -d "$ANDROID_HOME/platforms/android-34" ]; then
  echo "ERROR: $ANDROID_HOME/platforms/android-34 nahi mila. README.md ka 'Android SDK' step dekho."; exit 1
fi
AAPT2=$(command -v aapt2 || true)
if [ -z "$AAPT2" ]; then echo "ERROR: pkg install aapt2"; exit 1; fi
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle --no-daemon -Pandroid.aapt2FromMavenOverride="$AAPT2" assembleDebug
echo
echo "APK ready: $(pwd)/app/build/outputs/apk/debug/app-debug.apk"
echo "Install: cp app/build/outputs/apk/debug/app-debug.apk ~/storage/downloads/ && file manager se install karo"
