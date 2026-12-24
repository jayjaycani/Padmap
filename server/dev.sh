#!/bin/bash
# Chạy máy chủ tại chỗ để thử (máy ảo gọi qua 10.0.2.2:8787). In khóa công khai ra tệp khoa-thu.txt cho app dùng.
# "dev.sh khoa" chỉ tạo khóa rồi thôi.
cd "$(dirname "$0")"
if [ ! -f .dev.vars ]; then
  node -e '
  const {generateKeyPairSync:g}=require("crypto"),fs=require("fs"),k=g("ec",{namedCurve:"P-256"})
  fs.writeFileSync(".dev.vars",`DEV=1\nSALT=muoi-thu\nADMIN_KEY=quan-ly-thu\nQL_THU=1\nTICKET_KEY=${k.privateKey.export({type:"pkcs8",format:"der"}).toString("base64url")}\n`)
  fs.writeFileSync("khoa-thu.txt",k.publicKey.export({type:"spki",format:"der"}).toString("base64"))'
fi
[ "$1" = khoa ] && exit 0
export WRANGLER_SEND_METRICS=false CI=1
npx wrangler d1 migrations apply padmap --local > /tmp/d1.txt 2>&1 || cat /tmp/d1.txt
exec npx wrangler dev --local --ip 0.0.0.0 --port ${1:-8787} --show-interactive-dev-session=false
