#!/bin/bash
# Cất các bản vừa dựng vào kho (bản phát hành "kho" trên GitHub, không phải bản cho khách) và làm mới PadMap Test.
# $1 = số bản (versionCode). Có gì mới: BAN_MOI.txt
set -e
N=$1; NAME="0.$((N-100))"; cd "$(dirname "$0")/.."; mkdir -p /tmp/ra
gh release view kho > /dev/null 2>&1 || gh release create kho --prerelease --title "Kho bản dựng" --notes "Nơi quy trình tự động cất các bản. Khách tải ở trang PadMap, không tải ở đây."
gh release download kho -p ban.json -D /tmp/ra --clobber 2>/dev/null || echo "[]" > /tmp/ra/ban.json
T=app/build/outputs/apk/thu/release/app-thu-release.apk; K=app/build/outputs/apk/khach/release/app-khach-release.apk
if [ -f $T ]; then cp $T /tmp/ra/thu-$N.apk; fi
if [ -f $K ]; then cp $K /tmp/ra/khach-$N.apk; fi
# Bảng đổi tên: để đọc được báo lỗi của bản đã rút gọn
for v in thu khach; do M=app/build/outputs/mapping/${v}Release/mapping.txt; if [ -f $M ]; then gzip -9c $M > /tmp/ra/doi-ten-$v-$N.txt.gz; fi; done
N=$N NAME=$NAME node -e '
const fs=require("fs"),c=require("crypto"),n=+process.env.N,p="/tmp/ra/",l=JSON.parse(fs.readFileSync(p+"ban.json")).filter(b=>b.build!==n)
const f=x=>fs.existsSync(p+x)?{file:x,size:fs.statSync(p+x).size,sha:c.createHash("sha256").update(fs.readFileSync(p+x)).digest("hex")}:undefined
l.unshift({build:n,at:Math.floor(Date.now()/1000),name:process.env.NAME,notes:fs.existsSync("BAN_MOI.txt")?fs.readFileSync("BAN_MOI.txt","utf8").trim():"",main:f(`khach-${n}.apk`),test:f(`thu-${n}.apk`)})
fs.writeFileSync(p+"ban.json",JSON.stringify(l.slice(0,30),null,1))
for (const k of ["main","test"]) if (l[0][k]) { const mb=l[0][k].size/1048576; console.log(k,mb.toFixed(1)+" MB"); if (mb>25) { console.log("::error::Tệp quá 25 MB, Cloudflare không nhận"); process.exit(1) } }'
gh release upload kho /tmp/ra/*-$N.* /tmp/ra/ban.json --clobber
# PadMap Test: luôn là bản mới nhất, đường tải cố định
cp /tmp/ra/thu-$N.apk /tmp/ra/PadMap-Test.apk; TITLE="PadMap Test $NAME ($N)"
if gh release view test > /dev/null 2>&1; then
  gh release upload test /tmp/ra/PadMap-Test.apk --clobber
  gh release edit test --title "$TITLE" --notes-file BAN_MOI.txt --prerelease
else
  gh release create test /tmp/ra/PadMap-Test.apk --prerelease --title "$TITLE" --notes-file BAN_MOI.txt
fi
# Dọn: kho chỉ giữ tệp của 12 bản gần nhất
gh release view kho --json assets -q '.assets[].name' | grep -oE -- '-[0-9]+\.' | tr -dc '0-9\n' | sort -rnu | tail -n +13 | while read -r O; do
  gh release view kho --json assets -q '.assets[].name' | grep -E -- "-$O\." | while read -r A; do gh release delete-asset kho "$A" --yes; done
done || true
