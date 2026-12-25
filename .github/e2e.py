"""Thử bản đã rút gọn mã (đúng thứ khách cài), bấm từ ngoài vào bằng adb: mở lần đầu, kích hoạt, mang bộ phím từ app cũ,
dùng thử, nhắn tin, tự cập nhật. Không đụng vào mã bên trong app."""
import json, re, subprocess, time, urllib.request, xml.etree.ElementTree as ET
PKG = 'vn.padmap.test'; OLD = 'com.padmap'; API = 'http://127.0.0.1:8787'

def adb(*a, t=60, raw=False):
    r = subprocess.run(['adb', *a], capture_output=True, timeout=t); return r.stdout if raw else r.stdout.decode('utf8', 'replace')
def sh(c, t=60): return adb('shell', c, t=t)
def check(ok, s): print(('  ĐẠT ' if ok else '  HỎNG ') + s, flush=True); return ok
def ql(p, body=None):
    q = urllib.request.Request(f'{API}/api/ql/{p}', headers={'authorization': 'Bearer quan-ly-thu', 'content-type': 'application/json'}, data=json.dumps(body).encode() if body is not None else None)
    return json.load(urllib.request.urlopen(q, timeout=20))
def nodes():
    for _ in range(5):
        sh('uiautomator dump /sdcard/u.xml'); x = sh('cat /sdcard/u.xml')
        if '<?xml' in x:
            try: return [n.attrib for n in ET.fromstring(x[x.index('<?xml'):].strip()).iter('node')]
            except ET.ParseError: pass
        time.sleep(1)
    return []
def look(t, exact=False):
    for n in nodes():
        for s in (n.get('text', ''), n.get('content-desc', '')):
            if (s == t) if exact else (t.lower() in s.lower()): return n
def wait(t, secs=20, exact=False):
    end = time.time() + secs
    while True:
        n = look(t, exact)
        if n is not None or time.time() > end: return n
        time.sleep(.7)
def tap(t, secs=10, exact=False):
    n = wait(t, secs, exact)
    if n is None: print('  không thấy để bấm:', t, '| đang có:', ' / '.join(x['text'] for x in nodes() if x.get('text'))[:500], flush=True); return False
    a, b, c, d = map(int, re.findall(r'-?\d+', n['bounds'])); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); time.sleep(1); return True
def shot(n): open(f'shots/{n}.png', 'wb').write(adb('exec-out', 'screencap', '-p', raw=True))
def ver(): return int((re.search(r'versionCode=(\d+)', sh(f'dumpsys package {PKG}')) or [0, 0])[1])

sh('settings put global animator_duration_scale 0'); sh('pkill -f ^padmap_server')
urllib.request.urlopen(API + '/dev/xoa').read(); ql('cai-dat', {'selling': True, 'bank_bin': '970422', 'bank_name': 'MB Bank', 'bank_no': '0123456789', 'bank_owner': 'NGUYEN VAN A'})

print('== app cũ có sẵn bộ phím', flush=True)
print(adb('install', '-r', '/tmp/cu.apk', t=180).strip()[-60:])
xml = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="games">[{&quot;id&quot;:&quot;g_cu1&quot;,&quot;name&quot;:&quot;Trò cũ của tôi&quot;}]</string><string name="activeGame">efootball</string><int name="theme" value="1" /><boolean name="labels" value="true" /></map>"""
open('/tmp/padmap.xml', 'w').write(xml); adb('push', '/tmp/padmap.xml', '/data/local/tmp/padmap_cu.xml'); sh('chmod 644 /data/local/tmp/padmap_cu.xml'); sh(f"run-as {OLD} sh -c 'mkdir -p shared_prefs files; cat /data/local/tmp/padmap_cu.xml > shared_prefs/padmap.xml'")
print('  ghi vào app cũ:', len(sh(f'run-as {OLD} cat shared_prefs/padmap.xml')), 'chữ')

print('== mở lần đầu', flush=True)
r = adb('install', '-r', '-g', '/tmp/thu1.apk', t=180); check('Success' in r, 'cài bản rút gọn: ' + r.strip()[-80:]); sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow'); v1 = ver()
sh(f'am start -W -n {PKG}/com.padmap.MainActivity'); check(wait('Chào mừng sang app mới', 25) is not None, 'có app cũ thì bỏ phần giới thiệu, nói đúng việc cần làm'); shot('e1_hello'); time.sleep(6); tap('Kích hoạt', exact=True)
ok = wait('Mang bộ phím cũ sang đây?', 40) is not None; shot('e2_old'); print(sh('ps -ef | grep padmap_server | grep -v grep').strip()[:200]); print(sh('tail -n 5 /data/local/tmp/padmap.log').strip()); check(ok, 'bản rút gọn tự kích hoạt được qua ADB rồi mời chép bộ phím')
if ok:
    tap('Mang sang', exact=True); time.sleep(5); shot('e3_news')
    if look('Có gì mới'): tap('Đã hiểu', exact=True)
    check(wait('Đã kích hoạt', 15) is not None, 'về Trang chủ, đã kích hoạt'); tap('Trò chơi', exact=True); check(wait('Trò cũ của tôi', 10) is not None, 'trò của app cũ đã sang app mới'); shot('e5_games'); tap('Trang chủ', exact=True)
print('== dùng thử', flush=True)
check(wait('Dùng thử 3 ngày', 10) is not None, 'chưa chơi thì ghi có 3 ngày dùng thử'); tap('Bắt đầu', exact=True); shot('e6_hint')
if wait('Đã hiểu', 6): tap('Đã hiểu', exact=True)
ok = wait('Dừng', 15, exact=True) is not None; shot('e6_run'); check(ok, 'bấm Bắt đầu là chạy (vé kiểm tra được trong bản rút gọn)')
o = ql('tong-quan'); check(o['trials'] == 1, f"máy chủ ghi 1 máy dùng thử: {o['trials']}"); print(sh('tail -n 4 /data/local/tmp/padmap.log').strip()); tap('Dừng', exact=True)
print('== nhắn tin', flush=True)
tap('Cài đặt', exact=True); time.sleep(1); sh('input swipe 500 1700 500 500 300'); time.sleep(1); tap('Nhắn cho PadMap'); check(wait('Vướng chỗ nào cứ nhắn', 10) is not None, 'mở màn nhắn tin');
time.sleep(1); n = next((x for x in nodes() if x.get('class', '').endswith('EditText')), None)
if n: a, b, c, d = map(int, re.findall(r'-?\d+', n['bounds'])); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); time.sleep(1.5); sh('input text khong%skich%shoat%sduoc'); time.sleep(1); tap('Gửi', exact=True); time.sleep(9); shot('e7_chat')
l = ql('tin')['list']; info = ql(f"tin/{l[0]['id']}")['messages'][0] if l else {}; check('khong kich hoat duoc' in info.get('text', ''), 'chủ app nhận được tin'); ocr = next((x for x in (info.get('info') or '').splitlines() if 'Đọc chữ' in x), ''); check('chạy tốt' in ocr, 'bộ đọc chữ chạy trong bản rút gọn: ' + ocr)
print('== tự cập nhật', flush=True)
import hashlib, os
f = 'server/public/apk/thu2.apk'; ql('ban', {'build': 302, 'name': '0.202', 'notes': 'Bản thử tự cập nhật', 'test': {'url': '/apk/thu2.apk', 'size': os.path.getsize(f), 'sha': hashlib.sha256(open(f, 'rb').read()).hexdigest()}})
sh('input keyevent 4'); time.sleep(1); sh(f'am force-stop {PKG}'); sh(f'am start -W -n {PKG}/com.padmap.MainActivity'); wait('Đã kích hoạt', 40); ok = wait('Có bản mới 0.202', 20) is not None; check(ok, 'PadMap Test thấy bản mới'); shot('e8_update')
if ok:
    sh('svc wifi disable; settings put global adb_wifi_enabled 0'); time.sleep(4)
    tap('Cập nhật', exact=True); t0 = time.time()
    while ver() == v1 and time.time() - t0 < 90: time.sleep(1)
    check(ver() == 302, f'tự tải, tự cài: {v1} thành {ver()} sau {time.time() - t0:.0f} giây'); wait('PadMap', 20); shot('e9_reopen')
    ok = wait('Đã kích hoạt', 25) is not None; shot('e9_after'); check(ok, 'cài xong tự mở lại, dùng được ngay dù không có Wi-Fi'); check(look('Có bản mới') is None, 'hết báo bản mới')
    print(sh('ps -ef | grep padmap_server | grep -v grep').strip()[:200]); print(sh('tail -n 3 /data/local/tmp/padmap.log').strip())
print('== cài đè bằng đường khác, không có Wi-Fi', flush=True)
r = adb('install', '-r', '/tmp/thu0.apk', t=180); check('Success' in r and ver() == 303, 'cài đè từ ngoài'); sh(f'am start -W -n {PKG}/com.padmap.MainActivity'); ok = wait('Đã kích hoạt', 25) is not None; shot('e10_over'); check(ok, 'phần chạy nền cũ tự đổi sang mã mới, không phải kích hoạt lại'); print(sh('tail -n 3 /data/local/tmp/padmap.log').strip()); print(sh('ps -ef | grep padmap_server | grep -v grep').strip()[:200]); print(sh('logcat -d -s padmap | tail -n 14').strip()); print(sh(f'pm path {PKG}').strip()); sh('svc wifi enable'); time.sleep(8)
print('== bản chưa có máy chủ, máy chưa từng có PadMap', flush=True)
adb('uninstall', PKG); adb('uninstall', OLD); r = adb('install', '-r', '-g', '/tmp/thu0.apk', t=180); check('Success' in r, 'cài bản không có máy chủ'); sh(f'appops set {PKG} SYSTEM_ALERT_WINDOW allow')
sh(f'am start -W -n {PKG}/com.padmap.MainActivity'); check(wait('Chơi game cảm', 25) is not None, 'người mới: thấy phần giới thiệu'); shot('f1_intro'); tap('Bỏ qua', exact=True)
check(wait('Chào mừng đến PadMap', 12) is not None and look('Có gì mới') is None, 'sau giới thiệu chỉ hiện hướng dẫn từng bước, không chồng hộp khác'); shot('f2_coach'); tap('Bỏ qua tất cả', exact=True)
if wait('Allow wireless debugging', 6): tap('Allow', exact=True)
check(wait('Đã kích hoạt', 60) is not None, 'tự kích hoạt'); check(look('dùng thử') is None, 'không có máy chủ thì không nói gì về dùng thử'); shot('f3_home'); tap('Bắt đầu', exact=True)
if wait('Đã hiểu', 6): tap('Đã hiểu', exact=True)
check(wait('Dừng', 15, exact=True) is not None, 'chơi được, không cần tài khoản'); shot('f4_run'); tap('Cài đặt', exact=True); time.sleep(1); check(look('Tài khoản', exact=True) is None and look('Mua PadMap') is None, 'Cài đặt không có mục mua'); sh('input swipe 500 1700 500 400 300'); time.sleep(1)
tap('Hỗ trợ và góp ý'); check(wait('Bạn cần gì?', 8) is not None, 'góp ý đi đường email như bản cũ'); shot('f5_support')
sh('settings put global animator_duration_scale 1')
