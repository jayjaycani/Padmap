#!/bin/bash
# Cài đúng bản khách đang dùng, tạo dữ liệu, cài đè bản mới: dữ liệu còn nguyên, app không văng. Bản cũ hơn thì phải tự thấy bản mới.
mkdir -p kq; KQ=kq/kq.txt; : > $KQ; HONG=0; P=com.padmap
ok() { if [ "$1" = 0 ]; then echo "ĐẠT  $2" | tee -a $KQ; else echo "HỎNG $2" | tee -a $KQ; HONG=1; fi; }
chup() { adb exec-out screencap -p > kq/$1.png; adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb shell cat /sdcard/u.xml > kq/$1.xml; }
quyen() { adb shell appops set $P SYSTEM_ALERT_WINDOW allow; adb shell pm grant $P android.permission.POST_NOTIFICATIONS; }
mo() { adb shell am start -W -n $P/com.padmap.MainActivity > /dev/null; sleep 9; }
F=/data/data/$P/shared_prefs/padmap.xml
# Chèn thêm mục vào tệp cài đặt của app (app phải đang tắt)
chen() { adb pull $F /tmp/p.xml > /dev/null; python3 .github/chen.py /tmp/p.xml "$@"; adb push /tmp/p.xml /data/local/tmp/p.xml > /dev/null; adb shell "cat /data/local/tmp/p.xml > $F"; }

adb root; sleep 4; adb wait-for-device
adb install /tmp/dang-dung.apk; ok $? "cài bản khách đang dùng"
quyen; mo; chup 1_cu
adb shell am force-stop $P; sleep 1
chen dau_rieng=con-nguyen introSeen=true tipDone=true; adb shell cat $F > kq/truoc.xml
grep -q dau_rieng kq/truoc.xml; ok $? "bản cũ có dữ liệu để giữ ($(wc -c < kq/truoc.xml) byte)"
adb logcat -c; adb install -r /tmp/thu.apk; ok $? "cài đè bản mới lên bản cũ"
adb shell dumpsys package $P | grep -m1 versionName | tee -a $KQ
mo; chup 2_moi; adb shell pidof $P > /dev/null; ok $? "bản mới mở được sau khi cài đè"
adb shell am force-stop $P; sleep 1; adb shell cat $F > kq/sau.xml; grep -q con-nguyen kq/sau.xml; ok $? "dữ liệu cũ còn nguyên"
python3 .github/chen.py --so kq/truoc.xml kq/sau.xml | tee -a $KQ
mo; chup 3_mo_lai; adb shell pidof $P > /dev/null; ok $? "mở lại lần nữa vẫn chạy"
adb logcat -d -b crash > kq/vang.txt; ! grep -q "$P" kq/vang.txt; ok $? "không văng"

adb uninstall $P; adb install /tmp/thap.apk; quyen; mo; adb shell am force-stop $P; sleep 1
chen introSeen=true tipDone=true coach_main=true newsSeen=99 updAt=
mo; sleep 6; chup 4_co_ban_moi; grep -q "Có bản mới 0" kq/4_co_ban_moi.xml; ok $? "bản chính thức cũ hơn thì tự báo: $(grep -o 'Có bản mới 0[0-9.]*' kq/4_co_ban_moi.xml | head -1)"
exit $HONG
