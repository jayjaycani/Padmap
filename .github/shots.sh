#!/bin/bash
# Chạy trong máy ảo: cài app + bộ chụp, chụp hai lượt (chưa có tay cầm / có tay cầm ảo).
set -x
mkdir -p shots
adb root; sleep 3; adb wait-for-device
adb shell wm size 1080x2340
adb shell wm density 420
adb shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global sysui_demo_allowed 1
# Máy ảo chậm hay báo "Launcher isn't responding": tắt hộp báo đó
adb shell settings put global hide_error_dialogs 1
adb shell am force-stop com.google.android.apps.nexuslauncher
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" > /dev/null; }
sleep 4
demo enter
demo clock -e hhmm 0910
demo battery -e level 82 -e plugged false
demo network -e wifi show -e level 4 -e fully true
demo network -e mobile hide
demo notifications -e visible false
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell appops set com.padmap SYSTEM_ALERT_WINDOW allow
adb logcat -c
pull() { timeout 60 adb pull /data/data/com.padmap/files/shots/. shots/ > /dev/null; }
# File .github/only (nếu có) ghi tên các bài cần chạy, để lặp nhanh khi sửa một chỗ
want() { [ ! -s .github/only ] || grep -qw "$1" .github/only; }
run() { want $1 || return 0; timeout 20 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null; date | tee -a shots/run.txt
  timeout ${3:-420} adb shell am instrument -w -e class "com.padmap.ShotsTest#$1" -e tag "${2:-x}" com.padmap.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tail -60 | tee -a shots/run.txt; pull; }
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
run a_noPad
if [ "$API" -ge 31 ]; then
adb push .github/pad.json /data/local/tmp/pad.json
adb shell "nohup uinput /data/local/tmp/pad.json > /data/local/tmp/uinput.log 2>&1 &" &
sleep 4
adb shell dumpsys input | grep -i -A3 gamesir | head -8 | tee shots/pad.txt
adb shell cat /data/local/tmp/uinput.log | tee -a shots/pad.txt
fi
run b_withPad
if [ "$API" -ge 31 ]; then
run c_overlay
# Chữ to, máy nhỏ, máy tính bảng
adb shell settings put system font_scale 1.3; sleep 3; run d_sizes font; adb shell settings put system font_scale 1.0
adb shell wm size 720x1280; adb shell wm density 320; sleep 6; run d_sizes small
adb shell wm size 1600x2560; adb shell wm density 320; sleep 6; run d_sizes tab
adb shell wm size 1080x2340; adb shell wm density 420; sleep 4
# Chạy thật: server quyền shell + tay cầm ảo tự bấm, ghi lại chỗ PadMap chạm
adb shell pkill uinput
if want e_real; then
adb push .github/pad_loop.json /data/local/tmp/pad_loop.json; adb shell chmod 666 /data/local/tmp/pad_loop.json
APK=$(adb shell pm path com.padmap | head -1 | tr -d '\r' | sed 's/package://'); LIB=$(dirname "$APK")/lib/x86_64
# Chạy với uid shell (2000) như ngoài đời, không phải root
printf 'export CLASSPATH=%s\nexec app_process /system/bin --nice-name=padmap_server com.padmap.Server ci %s\n' "$APK" "$LIB" > /tmp/pm_server.sh
adb push /tmp/pm_server.sh /data/local/tmp/pm_server.sh; adb shell chmod 755 /data/local/tmp/pm_server.sh
(timeout 170 adb shell su 2000 sh /data/local/tmp/pm_server.sh > shots/server.txt 2>&1 &)
sleep 5; timeout 10 adb shell "ss -ltnp | head -20; id" > shots/ports.txt
run e_real x 150
fi
timeout 20 adb shell pkill uinput
fi
pull
timeout 60 adb logcat -d -b crash > shots/crash.txt
timeout 60 adb logcat -d | grep -E "AndroidRuntime|TestRunner|padmap" | tail -300 > shots/log.txt
ls -la shots
exit 0
