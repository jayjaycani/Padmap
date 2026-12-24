// Đưa máy chủ PadMap lên Cloudflare. Chạy trong GitHub Actions (server.yml), không cần làm gì trên trang Cloudflare ngoài tạo token.
// Tự lo: cơ sở dữ liệu D1, địa chỉ workers.dev, khóa, tệp APK cho khách tải, ghi các bản mới vào trang quản lý.
// Không đổi bản khách đang nhận: việc đó chủ app bấm ở trang quản lý.
import { execFileSync } from 'node:child_process'
import fs from 'node:fs'
const T = process.env.CLOUDFLARE_API_TOKEN, root = new URL('..', import.meta.url).pathname, srv = root + 'server/'
const key = JSON.parse(fs.readFileSync(root + 'khoa/mo/bi-mat.json')), sleep = ms => new Promise(r => setTimeout(r, ms))
const die = m => { console.log('::error::' + m); process.exit(1) }
const run = (cmd, args, o = {}) => execFileSync(cmd, args, { stdio: ['ignore', 'inherit', 'inherit'], env: { ...process.env, WRANGLER_SEND_METRICS: 'false', CI: '1' }, ...o })
async function cf(path, method = 'GET', body) {
  const r = await fetch('https://api.cloudflare.com/client/v4' + path, { method, headers: { authorization: 'Bearer ' + T, 'content-type': 'application/json' }, body: body && JSON.stringify(body) })
  const j = await r.json().catch(() => ({})); return { ok: r.ok && j.success !== false, status: r.status, result: j.result, why: (j.errors || []).map(e => `${e.code} ${e.message}`).join('; ') }
}

// 1. Tài khoản
const acc = await cf('/accounts')
if (!acc.ok || !acc.result?.length) die('Token Cloudflare chưa dùng được (' + (acc.why || acc.status) + '). Tạo lại token bằng đường dẫn có sẵn rồi dán lại vào secret CLOUDFLARE_API_TOKEN.')
const id = acc.result[0].id
// 2. Cơ sở dữ liệu
let db = (await cf(`/accounts/${id}/d1/database?name=padmap`)).result?.find(d => d.name === 'padmap')
if (!db) {
  const r = await cf(`/accounts/${id}/d1/database`, 'POST', { name: 'padmap', primary_location_hint: 'apac' })
  if (!r.ok) die('Không tạo được cơ sở dữ liệu D1: ' + r.why); db = r.result; console.log('Đã tạo cơ sở dữ liệu')
}
// 3. Địa chỉ workers.dev (tài khoản mới chưa có)
let sub = (await cf(`/accounts/${id}/workers/subdomain`)).result?.subdomain
for (const s of ['padmap', 'padmapvn', 'padmap-app', 'padmap-' + Math.random().toString(36).slice(2, 7)]) {
  if (sub) break
  const r = await cf(`/accounts/${id}/workers/subdomain`, 'PUT', { subdomain: s })
  if (r.ok) sub = r.result?.subdomain || s; else console.log(`Tên ${s} không dùng được: ${r.why}`)
}
if (!sub) die('Chưa đặt được địa chỉ workers.dev. Mở Cloudflare, vào Workers một lần rồi chạy lại.')
const url = `https://padmap.${sub}.workers.dev`
const cfg = JSON.parse(fs.readFileSync(srv + 'wrangler.jsonc', 'utf8').replace(/^\s*\/\/.*$/gm, ''))
cfg.account_id = id; cfg.d1_databases[0].database_id = db.uuid || db.id
fs.writeFileSync(srv + 'wrangler.deploy.json', JSON.stringify(cfg))
fs.writeFileSync(srv + 'bi-mat.tmp.json', JSON.stringify({ TICKET_KEY: key.TICKET_KEY, ADMIN_KEY: key.ADMIN_KEY, SALT: key.SALT }), { mode: 0o600 })
const ql = async (path, body) => {
  const r = await fetch(`${url}/api/ql/${path}`, { method: body ? 'POST' : 'GET', headers: { authorization: 'Bearer ' + key.ADMIN_KEY }, body: body && JSON.stringify(body) })
  if (!r.ok) throw new Error(`${path}: ${r.status} ${(await r.text()).slice(0, 200)}`); return r.json()
}

// 4. Tệp APK: 3 bản mới nhất và bản khách đang nhận, lấy từ kho (bản phát hành "kho" trên GitHub)
let builds = []; const tmp = fs.mkdtempSync('/tmp/kho-'); fs.mkdirSync(srv + 'public/apk', { recursive: true })
try { execFileSync('gh', ['release', 'download', 'kho', '-p', 'ban.json', '-D', tmp], { stdio: 'pipe' }); builds = JSON.parse(fs.readFileSync(tmp + '/ban.json')) } catch { console.log('Kho chưa có bản nào') }
let live = 0; try { live = (await ql('ban')).main_build || 0 } catch { console.log('Máy chủ chưa chạy lần nào') }
builds.sort((a, b) => b.build - a.build); const pick = builds.filter((b, i) => i < 3 || b.build === live)
for (const b of pick) for (const k of ['main', 'test']) if (b[k]) {
  run('gh', ['release', 'download', 'kho', '-p', b[k].file, '-D', srv + 'public/apk', '--clobber'])
  // Tên tải về dễ nhìn: PadMap-0.80.apk
  const nice = `${k === 'main' ? 'PadMap' : 'PadMap-Test'}-${b.name}.apk`
  fs.renameSync(srv + 'public/apk/' + b[k].file, srv + 'public/apk/' + nice); b[k] = { url: '/apk/' + nice, size: b[k].size, sha: b[k].sha }
}
// 5. Đưa lên
run('npx', ['wrangler', 'd1', 'migrations', 'apply', 'padmap', '--remote', '-c', 'wrangler.deploy.json'], { cwd: srv })
// Chủ app quên mã tự đặt: nhận lại Khóa 2, mọi máy đăng nhập lại (chạy quy trình này bằng tay và chọn "co")
if (process.env.DAT_LAI_MA === 'co') run('npx', ['wrangler', 'd1', 'execute', 'padmap', '--remote', '-y', '-c', 'wrangler.deploy.json', '--command', "DELETE FROM settings WHERE k='owner_key'; DELETE FROM admin_sessions;"], { cwd: srv })
run('npx', ['wrangler', 'deploy', '-c', 'wrangler.deploy.json', '--secrets-file', 'bi-mat.tmp.json'], { cwd: srv }); fs.rmSync(srv + 'bi-mat.tmp.json')
// 6. Chờ địa chỉ mở được (lần đầu Cloudflare cần vài phút để cấp chứng chỉ)
let up = false
for (let i = 0; i < 60 && !up; i++) { try { up = (await fetch(url + '/api/thong-tin')).ok } catch {} if (!up) await sleep(10000) }
if (!up) die('Đã đưa lên nhưng chưa mở được ' + url + '. Đợi mười phút rồi chạy lại.')
for (const b of pick) await ql('ban', b)
if (pick.length) await ql('ban/giu', { builds: pick.map(b => b.build) })
fs.writeFileSync('/tmp/may-chu.txt', url + '\n'); console.log(`::notice::Máy chủ đang chạy ở ${url}. Trang quản lý: ${url}/quan-ly/`)
