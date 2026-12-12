#!/usr/bin/env bash
# Drives the real SeekerScan APK on the emulator and records the screen.
set -x
OUT=out
UI="python3 .github/scripts/ui.py"
shot() { adb exec-out screencap -p > "$OUT/$1"; }
dumpui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml "$OUT/ui-$1.xml" >/dev/null; }

adb wait-for-device
adb shell settings put global window_animation_scale 1
adb install -r -g apks/fakewallet.apk
adb install -r -g apks/seekerscan.apk
adb shell pm grant com.seekerscan android.permission.POST_NOTIFICATIONS || true
adb shell pm grant com.seekerscan android.permission.CAMERA || true
adb shell settings put system screen_off_timeout 600000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true

# Open Fake Wallet once so it initialises its keypair
adb shell monkey -p com.solana.mobilewalletadapter.fakewallet -c android.intent.category.LAUNCHER 1 || true
sleep 6; dumpui fakewallet
adb shell input keyevent KEYCODE_HOME; sleep 2

adb shell screenrecord --bit-rate 6000000 --time-limit 170 /sdcard/demo.mp4 &
REC=$!
sleep 2
adb shell am start -n com.seekerscan/.MainActivity
sleep 6

# ---- Scan tab: BONK ----
$UI tap BONK
$UI wait "risk "
sleep 3
shot screenshot-scan.png
adb shell input swipe 540 1900 540 900 600; sleep 3
adb shell input swipe 540 1900 540 900 600; sleep 3
shot screenshot-scan-safety.png
dumpui scan

# ---- Radar tab ----
$UI tap Radar
$UI wait "Tap for safety scan"
sleep 3
shot screenshot-radar.png
$UI tapc "Tap for safety scan"
$UI wait "risk "
sleep 4
dumpui radar-scan

# ---- Alerts tab ----
$UI tap Alerts
sleep 3
$UI tapc "Above"
sleep 1; adb shell input text "0.000001"; adb shell input keyevent 4; sleep 2
$UI tap "Save alert"
sleep 2
$UI tapc "Test alert now"
$UI wait "Notification sent" 
sleep 2
shot screenshot-alerts.png
adb shell cmd statusbar expand-notifications; sleep 5
shot screenshot-notification.png
adb shell cmd statusbar collapse; sleep 2

# ---- Wallet tab ----
$UI tap Wallet
sleep 3
dumpui wallet-before
$UI tapc "Connect with Seeker"
sleep 4
dumpui connect-1
$UI approve
sleep 4
dumpui connect-2
$UI wait "Connected" 
sleep 4
ADDR=$($UI texts | grep -E '^[1-9A-HJ-NP-Za-km-z]{32,44}$' | head -1)
echo "ADDR=$ADDR"
if [ -n "$ADDR" ]; then
  curl -s -X POST https://api.devnet.solana.com -H 'Content-Type: application/json' \
    -d "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"requestAirdrop\",\"params\":[\"$ADDR\",1000000000]}" || true
  sleep 12
  $UI tap Refresh; sleep 4
fi
$UI tapc "Sign with wallet"
sleep 4
dumpui sign-1
$UI approve
sleep 4
$UI wait "Signature (base58)"
sleep 3
adb shell input swipe 540 1900 540 1100 600; sleep 3
shot screenshot-wallet.png
dumpui wallet-after
sleep 4

kill -INT $REC 2>/dev/null; sleep 1
adb shell pkill -INT screenrecord || true
sleep 5
adb pull /sdcard/demo.mp4 $OUT/demo.mp4
ls -la $OUT
exit 0
