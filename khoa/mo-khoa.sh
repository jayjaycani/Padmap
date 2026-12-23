#!/bin/bash
# Mở gói khóa vào khoa/mo (cần biến PADMAP_KHOA). Thiếu khóa thì thôi, chỉ dựng được PadMap Test.
set -e
cd "$(dirname "$0")"
[ -n "$PADMAP_KHOA" ] || { echo "Chưa có PADMAP_KHOA: bỏ qua bản khách"; exit 0; }
umask 077; mkdir -p mo
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 -md sha256 -in bi-mat.enc -pass env:PADMAP_KHOA -out mo/bi-mat.json || { rm -rf mo; echo "::error::PADMAP_KHOA không đúng, chép lại từ tệp khóa"; exit 1; }
node -e '
const fs=require("fs"),b=JSON.parse(fs.readFileSync("mo/bi-mat.json"))
fs.writeFileSync("mo/padmap-khach.keystore",Buffer.from(b.KEYSTORE,"base64")); fs.writeFileSync("mo/mat-khau.txt",b.KEYSTORE_PASS)
for (const k of ["TICKET_KEY","ADMIN_KEY","SALT"]) console.log("::add-mask::"+b[k])
console.log("::add-mask::"+b.KEYSTORE_PASS)'
echo "Đã mở khóa"
