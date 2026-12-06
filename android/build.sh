#!/usr/bin/env bash
# Builds the Android app for release: a signed app bundle for the Play Store
# and an APK to install directly. The app is native: nothing of the website is
# built into it.
#
#   ./android/build.sh                -> android/thirty.aab and android/thirty.apk
#   ./android/build.sh install        also installs the APK on the phone plugged in (adb)
#   ./android/build.sh sign app.apk   signs an unsigned APK, e.g. CI's android-apk artifact,
#                                     for a machine without the memory to run Gradle
#
# Needs a JDK 21 and the Android SDK (JAVA_HOME and ANDROID_HOME, or
# ~/Android/Sdk), and keystore/thirty.jks with its passwords in
# keystore/keystore.properties, next to this script (android/README.md). The
# version comes from version.sh, or THIRTY_VERSION_CODE and
# THIRTY_VERSION_NAME if they're set.
set -euo pipefail
cd "$(dirname "$0")"

: "${ANDROID_HOME:=$([[ -d ~/Android/Sdk ]] && echo ~/Android/Sdk)}"
: "${JAVA_HOME:?set JAVA_HOME to a JDK 21}" "${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}"
export JAVA_HOME ANDROID_HOME PATH="$JAVA_HOME/bin:$PATH"

[[ -f keystore/thirty.jks && -f keystore/keystore.properties ]] || { echo "keystore/thirty.jks and keystore/keystore.properties must be in android/" >&2; exit 1; }
THIRTY_KEYSTORE_PASSWORD=$(sed -n 's/^storePassword=//p' keystore/keystore.properties)
THIRTY_KEY_PASSWORD=$(sed -n 's/^keyPassword=//p' keystore/keystore.properties)
export THIRTY_KEYSTORE_PASSWORD THIRTY_KEY_PASSWORD
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)

fingerprint() {
  keytool -list -v -keystore keystore/thirty.jks -storepass "$THIRTY_KEYSTORE_PASSWORD" | sed -n 's/^.*SHA256: //p'
}

if [[ ${1:-} == sign ]]; then
  [[ -f ${2:-} ]] || { echo "usage: ./android/build.sh sign <unsigned.apk>" >&2; exit 1; }
  "$tools/zipalign" -f 4 "$2" aligned.apk
  "$tools/apksigner" sign --ks keystore/thirty.jks --ks-key-alias thirty \
    --ks-pass env:THIRTY_KEYSTORE_PASSWORD --key-pass env:THIRTY_KEY_PASSWORD --out thirty.apk aligned.apk
  rm -f aligned.apk thirty.apk.idsig
  echo "Signed android/thirty.apk (key SHA-256: $(fingerprint))"
  exit 0
fi

# The version: one above what the site offers (version.sh), unless given.
: "${THIRTY_VERSION_CODE:=$(./version.sh)}"
: "${THIRTY_VERSION_NAME:=$(sed -n "s/.*THIRTY_VERSION_NAME\") ?: \"\(.*\)\".*/\1/p" app/build.gradle.kts).$THIRTY_VERSION_CODE}"
export THIRTY_VERSION_CODE THIRTY_VERSION_NAME

./gradlew --quiet testDebugUnitTest bundleRelease assembleRelease
cp app/build/outputs/bundle/release/app-release.aab thirty.aab
cp app/build/outputs/apk/release/app-release.apk thirty.apk
# The local stack offers it too (ANDROID_APK, docker-compose.yml).
cp thirty.apk ../downloads/thirty.apk
echo "Built android/thirty.aab (Play Store) and android/thirty.apk: version $THIRTY_VERSION_NAME (versionCode $THIRTY_VERSION_CODE), key SHA-256: $(fingerprint)"

if [[ ${1:-} == install ]]; then
  "$ANDROID_HOME/platform-tools/adb" install -r thirty.apk
fi
