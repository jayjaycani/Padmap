#!/usr/bin/env python3
"""Gửi câu trả lời vào hộp thư trong app PadMap của khách.

  python3 tools/tra_loi.py MÃ_THƯ "nội dung"      thêm một câu trả lời
  python3 tools/tra_loi.py MÃ_THƯ                 xem những gì đã trả lời

Mã thư nằm ở cuối email góp ý, dòng "Mã thư: XXXXXXXXXX.yyyyyyyyyyyyyyyyyyyyyy". Phần trước dấu chấm là tên tệp,
phần sau là khóa: tệp trên GitHub (nhánh tin, thư mục t/) chỉ máy của khách và người có email mới đọc được.
Máy khách tự hỏi lại khi mở app và vài giờ một lần, có trả lời là hiện thông báo.

Chạy trong bản sao của kho PadMap có quyền đẩy (git push). Cần: pip install cryptography.
"""
import base64, json, os, re, subprocess, sys, tempfile, time

BRANCH = "tin"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def git(*a, data=None, env=None, ok=False):
    r = subprocess.run(["git", "-C", ROOT, *a], input=data, capture_output=True, env={**os.environ, **(env or {})})
    if r.returncode and not ok:
        sys.exit("git " + a[0] + ": " + r.stderr.decode().strip())
    return None if r.returncode else r.stdout


def main():
    if len(sys.argv) < 2 or not re.fullmatch(r"[2-9A-HJ-NP-Z]{10}\.[A-Za-z0-9_-]{22}", sys.argv[1].strip()):
        sys.exit(__doc__)
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    id_, key = sys.argv[1].strip().split(".")
    box = AESGCM(base64.urlsafe_b64decode(key + "=="))
    text = sys.argv[2].strip() if len(sys.argv) > 2 else ""
    for lan in range(3):
        git("fetch", "-q", "origin", BRANCH)
        head = git("rev-parse", "FETCH_HEAD").decode().strip()
        old = git("show", f"{head}:t/{id_}", ok=True)
        thread = {"r": []}
        if old:
            raw = base64.b64decode(old)
            thread = json.loads(box.decrypt(raw[:12], raw[12:], None))
        if not text:
            break
        thread["r"].append({"at": int(time.time() * 1000), "t": text})
        iv = os.urandom(12)
        sealed = base64.b64encode(iv + box.encrypt(iv, json.dumps(thread, ensure_ascii=False).encode(), None))
        # Ghi thẳng vào nhánh tin bằng một chỉ mục tạm, không đụng tới thư mục đang làm việc
        with tempfile.TemporaryDirectory() as d:
            env = {"GIT_INDEX_FILE": os.path.join(d, "index")}
            blob = git("hash-object", "-w", "--stdin", data=sealed).decode().strip()
            git("read-tree", head, env=env)
            git("update-index", "--add", "--cacheinfo", f"100644,{blob},t/{id_}", env=env)
            tree = git("write-tree", env=env).decode().strip()
        commit = git("commit-tree", tree, "-p", head, "-m", f"Trả lời {id_} [skip ci]").decode().strip()
        if git("push", "-q", "origin", f"{commit}:refs/heads/{BRANCH}", ok=lan < 2) is not None:
            break
    for m in thread["r"]:
        print(time.strftime("%d/%m/%Y %H:%M", time.localtime(m["at"] / 1000)), "|", m["t"])
    print(f"{len(thread['r'])} câu trả lời" + (", đã gửi" if text else ""))


main()
