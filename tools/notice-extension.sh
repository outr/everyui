#!/usr/bin/env bash
# An app's notification service extension built into its bundle: run ON the Mac, with Xcode's command line tools alone
# (swiftc, codesign; no Xcode project), once the app's own bundle is put together and before that is signed, since a
# bundle is signed over what is in it.
#
#   notice-extension.sh <bundle> <dir> <sdk> <target>
#
#   <bundle>   the app, EveryUI.app
#   <dir>      what AppleApp.noticeExtension wrote: extension/, its Swift and its Info.plist
#   <sdk>      iphonesimulator, or iphoneos for a device
#   <target>   arm64-apple-ios15.0-simulator, or arm64-apple-ios15.0
#
# Environment: SIGN, the identity it is signed with (default "-", which a simulator takes); ENTITLEMENTS, a file of them
# (the app group it shares with the app); PROFILE, the provisioning profile of its own bundle id, which a device asks for.
#
# An extension has no main of its own: it is linked to start at Foundation's NSExtensionMain, which makes the class its
# Info.plist names, and compiled as one (-application-extension), so that a call an extension may not make fails here.
set -euo pipefail

BUNDLE=$1
SRC=$2
SDK=$3
TARGET=$4
OUT="$BUNDLE/PlugIns/Notices.appex"

rm -rf "$OUT"
mkdir -p "$OUT"
xcrun -sdk "$SDK" swiftc -O -suppress-warnings -parse-as-library -application-extension -module-name Notices \
  -target "$TARGET" -framework Foundation -framework UserNotifications -Xlinker -e -Xlinker _NSExtensionMain \
  "$SRC"/*.swift -o "$OUT/Notices"
cp "$SRC/Info.plist" "$OUT/Info.plist"
[ -n "${PROFILE:-}" ] && cp "$PROFILE" "$OUT/embedded.mobileprovision"
if [ -n "${ENTITLEMENTS:-}" ]; then
  codesign --force --sign "${SIGN:--}" --entitlements "$ENTITLEMENTS" "$OUT"
else
  codesign --force --sign "${SIGN:--}" "$OUT"
fi
