#!/usr/bin/env python3
"""Gửi câu trả lời vào hộp thư trong app PadMap của khách.

  python3 tools/tra_loi.py MÃ_THƯ "nội dung"      thêm một câu trả lời
  python3 tools/tra_loi.py MÃ_THƯ                 xem những gì đã trả lời

Mã thư nằm ở cuối email góp ý, dòng "Mã thư: XXXXXXXXXX.yyyyyyyyyyyyyyyyyyyyyy". Phần trước dấu chấm là tên tệp,
phần sau là khóa: tệp trên GitHub (nhánh tin, thư mục t/) chỉ máy của khách và người có email mới đọc được.
Máy khách tự hỏi lại khi mở app và vài giờ một lần, có trả lời là hiện thông báo.

Cần: lệnh gh có quyền ghi kho, và pip install cryptography.
"""
import base64, json, os, re, subprocess, sys, time

REPO, BRANCH = "jayjaycani/Padmap", "tin"


def gh(*a, data=None):
    r = subprocess.run(["gh", "api", *a], input=data, capture_output=True, text=True)
    return r.returncode, r.stdout, r.stderr


def main():
    if len(sys.argv) < 2 or not re.fullmatch(r"[2-9A-HJ-NP-Z]{10}\.[A-Za-z0-9_-]{22}", sys.argv[1].strip()):
        sys.exit(__doc__)
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    id_, key = sys.argv[1].strip().split(".")
    box = AESGCM(base64.urlsafe_b64decode(key + "=="))
    path = f"repos/{REPO}/contents/t/{id_}"
    code, out, err = gh(f"{path}?ref={BRANCH}")
    sha, thread = None, {"r": []}
    if code == 0:
        f = json.loads(out); sha = f["sha"]
        raw = base64.b64decode(base64.b64decode(f["content"]))
        thread = json.loads(box.decrypt(raw[:12], raw[12:], None))
    elif "404" not in out + err:
        sys.exit("Không đọc được GitHub: " + (err or out).strip())
    text = sys.argv[2].strip() if len(sys.argv) > 2 else ""
    if text:
        thread["r"].append({"at": int(time.time() * 1000), "t": text})
        iv = os.urandom(12)
        sealed = base64.b64encode(iv + box.encrypt(iv, json.dumps(thread, ensure_ascii=False).encode(), None))
        body = {"message": f"trả lời {id_} [skip ci]", "branch": BRANCH, "content": base64.b64encode(sealed).decode()}
        if sha:
            body["sha"] = sha
        code, out, err = gh("-X", "PUT", path, "--input", "-", data=json.dumps(body))
        if code:
            sys.exit("Chưa gửi được: " + (err or out).strip())
    for m in thread["r"]:
        print(time.strftime("%d/%m/%Y %H:%M", time.localtime(m["at"] / 1000)), "|", m["t"])
    print(f"{len(thread['r'])} câu trả lời" + (", đã gửi" if text else ""))


main()
