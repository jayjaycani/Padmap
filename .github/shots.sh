#!/bin/bash
# Chạy trong máy ảo: cài app + bộ chụp, chụp hai lượt (chưa có tay cầm / có tay cầm ảo).
set -x
mkdir -p shots
adb root; sleep 3; adb wait-for-device
# Máy ảo vừa mở xong có lúc không báo dịch vụ ADB ra mạng trong máy, app dò không thấy: khởi động lại adbd thêm một lần khi mạng đã sẵn sàng
sleep 5; adb unroot; sleep 4; adb wait-for-device; adb root; sleep 4; adb wait-for-device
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
PKG=vn.padmap.app
adb install -r -g app/build/outputs/apk/khach/debug/app-khach-debug.apk || exit 1
adb install -r app/build/outputs/apk/androidTest/khach/debug/app-khach-debug-androidTest.apk || exit 1
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb logcat -c
pull() { timeout 60 adb pull /data/data/$PKG/files/shots/. shots/ > /dev/null; }
# File .github/only (nếu có) ghi tên các bài cần chạy, để lặp nhanh khi sửa một chỗ
want() { [ ! -s .github/only ] || grep -qw "$1" .github/only; }
run() { want $1 || return 0; timeout 20 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null; date | tee -a shots/run.txt
  timeout ${3:-420} adb shell am instrument -w -e class "com.padmap.ShotsTest#$1" -e tag "${2:-x}" $PKG.test/androidx.test.runner.AndroidJUnitRunner 2>&1 | tail -60 | tee -a shots/run.txt; pull; }
# Trả cỡ màn và chiều xoay về như máy thật (bài trước có thể đã ép màn nằm ngang)
natural() { adb shell wm size 1080x2340; adb shell cmd window user-rotation free; sleep 3; }
# Lấy nhật ký; máy ảo đã sập thì giữ bản lấy lần trước
logs() { timeout 60 adb logcat -d -s padmap > /tmp/act.txt && cp /tmp/act.txt shots/act.txt; timeout 60 adb logcat -d -b crash > /tmp/crash.txt && cp /tmp/crash.txt shots/crash.txt
  timeout 60 adb logcat -d > /tmp/all.txt && grep -E "AndroidRuntime|TestRunner|padmap" /tmp/all.txt | tail -300 > shots/log.txt; }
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
timeout 20 adb shell "pkill -f 'commands.[u]input'"
# Màn mới + động cơ chạy trước: sau e_real hoặc sau khi đổi cỡ màn, máy ảo hay kẹt màn dọc
run f_new x 400
run h_ready x 300
run h_quick x 200
run h_mail x 300
# Có máy chủ chạy tại chỗ: dùng thử, mua, chuyển máy, nhắn tin, bản mới
natural
run k_chat x 400
run k_update x 200
adb shell "nohup uinput /data/local/tmp/pad.json > /data/local/tmp/uinput.log 2>&1 &" &
sleep 4
run k_buy x 500
run k_seat x 400
run k_code x 300
run k_wide x 400
natural
run m_need x 200
run n_pair x 200
natural
timeout 20 adb shell "pkill -f 'commands.[u]input'"
if want h_engine; then
natural; adb push .github/pads /data/local/tmp/ ; adb shell "chmod 777 /data/local/tmp/pads; chmod 666 /data/local/tmp/pads/*"
run h_engine x 200
fi
# Động cơ với tay cầm nhiều hãng: từng tay cầm ảo tự bấm, ghi lại chỗ PadMap chạm
if want g_engine; then
adb shell "ls /system/usr/keylayout /vendor/usr/keylayout /odm/usr/keylayout 2>/dev/null" > shots/kl_list.txt
for v in 054c 057e 045e 2dc8 3537 1532 0f0d; do adb shell "cd /system/usr/keylayout; for f in Vendor_${v}_*.kl; do echo \"== \$f\"; cat \$f; done" >> shots/kl_all.txt 2>/dev/null; done
adb shell cat /system/usr/keylayout/Generic.kl > shots/kl_generic.txt
natural; adb push .github/pads /data/local/tmp/ ; adb shell "chmod 777 /data/local/tmp/pads; chmod 666 /data/local/tmp/pads/*"
run g_engine x 300
fi
# Chạy thật: server quyền shell + tay cầm ảo tự bấm, ghi lại chỗ PadMap chạm
adb shell "pkill -f 'commands.[u]input'"; sleep 2
if want e_real; then
natural; adb push .github/pad_loop.json /data/local/tmp/pad_loop.json; adb shell chmod 666 /data/local/tmp/pad_loop.json
timeout 10 adb shell "ps -ef | grep -i padmap; ss -ltnp | grep 41837" > shots/before.txt
run e_real x 200
timeout 30 adb shell "logcat -d -s ActivityTaskManager" | grep "START u0" | tail -40 > shots/starts.txt # ai mở app nào
timeout 10 adb shell "cat /data/local/tmp/padmap.log | tail -40; ps -ef | grep -i padmap; ss -ltnp | grep 41837" > shots/server.txt
fi
timeout 20 adb shell "pkill -f 'commands.[u]input'"
if want o_ai; then natural; run o_ai x 400; fi
# Chữ to, máy nhỏ, máy tính bảng. Để cuối cùng vì đổi cỡ màn có lúc làm sập máy ảo
if want d_sizes; then
logs; natural
adb shell "nohup uinput /data/local/tmp/pad.json > /data/local/tmp/uinput.log 2>&1 &" &
adb shell settings put system font_scale 1.3; sleep 4; run d_sizes font; adb shell settings put system font_scale 1.0
adb shell wm size 720x1280; adb shell wm density 320; sleep 6; run d_sizes small
adb shell wm size 1600x2560; adb shell wm density 320; sleep 6; run d_sizes tab
adb shell wm size 1080x2340; adb shell wm density 420; sleep 4
timeout 20 adb shell "pkill -f 'commands.[u]input'"
fi
fi
if [ "$API" -lt 31 ]; then run k_chat x 400; run k_update x 200; fi
pull
logs
# Bản rút gọn như khách dùng, bấm từ ngoài vào
# Trả adb về quyền shell thường như máy thật (các bài trên chạy bằng root), dọn tệp do root tạo
if want e2e && [ -f /tmp/thu1.apk ]; then natural; adb shell "pkill -f ^padmap_server; rm -f /data/local/tmp/padmap.log /data/local/tmp/padmap_bright /data/local/tmp/.padmap_tam"; adb unroot; sleep 5; adb wait-for-device; adb shell id | tee shots/e2e_id.txt; timeout 900 python3 -I .github/e2e.py 2>&1 | tee shots/e2e.txt; cp /tmp/may-chu.log shots/may-chu.txt; timeout 60 adb logcat -d -b crash | tail -80 > shots/crash_e2e.txt; fi
ls -la shots
exit 0
