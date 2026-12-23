// Cài đặt chỉnh từ trang quản lý. Mặc định là CHƯA BÁN: app dùng miễn phí cho tới khi chủ app bật bán hàng.
export const DEFAULTS = {
  selling: false,            // bật bán hàng (khi tắt: ai cũng dùng đủ tính năng)
  trial_days: 3,
  price_life: 99000,         // giá chính thức, mua một lần dùng mãi
  price_early: 49000,        // giá mở bán
  early_slots: 100,          // số suất giá mở bán, hết thì về giá chính thức
  week_on: false, price_week: 15000,
  moves: 5,                  // số lần chuyển sang máy khác trong 30 ngày
  max_devices: 2,            // số máy đăng nhập cùng lúc (chỉ một máy được chơi)
  bank_bin: '', bank_name: '', bank_no: '', bank_owner: '',
  sepay_key: '',
  owner_email: 'padmap.hotro@gmail.com',
  gmail_user: 'padmap.hotro@gmail.com', gmail_pass: '',
  google_client_id: '',
  notice_id: 0, notice_title: '', notice_text: '',   // thông báo hiện trong app của mọi người
  main_build: 0, main_percent: 100, min_build: 0,    // bản khách nhận, % máy nhận, bản cũ nhất còn được dùng
  testers: '',               // email được dùng app PadMap Test, cách nhau bằng dấu phẩy
}
export const SECRET = new Set(['sepay_key', 'gmail_pass'])

let cache = null, at = 0
export async function settings(env, fresh = false) {
  if (!fresh && cache && Date.now() - at < 15000) return cache
  const { results } = await env.DB.prepare('SELECT k,v FROM settings').all()
  const s = { ...DEFAULTS }
  for (const r of results) if (r.k in DEFAULTS) try { s[r.k] = JSON.parse(r.v) } catch {}
  cache = s; at = Date.now(); return s
}
export async function save(env, o) {
  const st = []
  for (const [k, v] of Object.entries(o)) {
    if (!(k in DEFAULTS)) continue
    const d = DEFAULTS[k]
    let x = v
    if (typeof d === 'number') { x = Math.round(Number(v)); if (!Number.isFinite(x) || x < 0 || x > 1e9) continue }
    else if (typeof d === 'boolean') x = !!v
    else x = String(v ?? '').trim().slice(0, 2000)
    st.push(env.DB.prepare('INSERT INTO settings(k,v) VALUES(?1,?2) ON CONFLICT(k) DO UPDATE SET v=?2').bind(k, JSON.stringify(x)))
  }
  if (st.length) await env.DB.batch(st)
  cache = null
  return settings(env, true)
}
/** Còn thiếu gì thì chưa bán được. */
export function missing(s, env) {
  const m = []
  if (!s.bank_bin || !s.bank_no || !s.bank_owner) m.push('bank')
  if (!canLogin(s, env)) m.push('login')
  return m
}
export const canMail = (s, env) => !!(s.gmail_user && s.gmail_pass) || env.DEV === '1'
export const canLogin = (s, env) => canMail(s, env) || !!s.google_client_id
