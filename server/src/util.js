// Mấy thứ dùng chung: lỗi, băm, số ngẫu nhiên, giới hạn lượt gọi.
export const DAY = 86400
export const now = () => Math.floor(Date.now() / 1000)
/** Ngày theo giờ Việt Nam, dạng 2026-12-24. */
export const vnDay = (t = now()) => new Date((t + 7 * 3600) * 1000).toISOString().slice(0, 10)

export class Err extends Error {
  constructor(status, code, message, extra) { super(message); this.status = status; this.code = code; this.extra = extra }
}
export const json = (o, status = 200, headers = {}) =>
  new Response(JSON.stringify(o), { status, headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', ...headers } })

const te = new TextEncoder()
const hex = b => [...new Uint8Array(b)].map(x => x.toString(16).padStart(2, '0')).join('')
export const sha = async s => hex(await crypto.subtle.digest('SHA-256', te.encode(s)))
export async function hmac(key, s) {
  const k = await crypto.subtle.importKey('raw', te.encode(key), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  return hex(await crypto.subtle.sign('HMAC', k, te.encode(s)))
}
/** So hai chuỗi mà không lộ thời gian. */
export async function same(a, b) {
  if (!a || !b) return false
  const [x, y] = await Promise.all([sha(a), sha(b)]); let d = 0
  for (let i = 0; i < x.length; i++) d |= x.charCodeAt(i) ^ y.charCodeAt(i)
  return d === 0
}
/** Chữ và số dễ đọc, bỏ những ký tự hay nhầm (0 O 1 I L). */
export const ABC = '23456789ABCDEFGHJKMNPQRSTUVWXYZ'
export function rand(n, abc = 'abcdefghijklmnopqrstuvwxyz0123456789') {
  let out = ''
  while (out.length < n) for (const b of crypto.getRandomValues(new Uint8Array(n * 2))) if (b < 256 - 256 % abc.length && out.length < n) out += abc[b % abc.length]
  return out
}
export const b64u = b => btoa(String.fromCharCode(...new Uint8Array(b))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
export const unb64u = s => Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0))
export const clip = (s, n) => typeof s === 'string' ? s.slice(0, n) : ''

/** Quá [max] lượt trong [secs] giây thì chặn. */
export async function limit(env, key, max, secs) {
  const w = Math.floor(now() / secs)
  const r = await env.DB.prepare('INSERT INTO rate(k,n,exp) VALUES(?1,1,?2) ON CONFLICT(k) DO UPDATE SET n=n+1 RETURNING n').bind(`${key}|${secs}|${w}`, (w + 2) * secs).first()
  if (r.n > max) throw new Err(429, 'cham_lai', 'Bạn thao tác hơi nhanh. Đợi một lát rồi thử lại nhé.')
}
/** Cộng số đếm trong ngày, để xem ở trang quản lý. */
export const count = (env, k, n = 1) => env.DB.prepare('INSERT INTO days(day,k,n) VALUES(?1,?2,?3) ON CONFLICT(day,k) DO UPDATE SET n=n+?3').bind(vnDay(), k, n).run()

export const ipOf = req => req.headers.get('cf-connecting-ip') || '0.0.0.0'
/** Mạng của người gọi, băm một chiều. IPv6 lấy phần đầu vì phần sau đổi liên tục. */
export const netOf = async (req, env) => { const ip = ipOf(req); return (await hmac(env.SALT, 'net:' + (ip.includes(':') ? ip.split(':').slice(0, 4).join(':') : ip))).slice(0, 24) }

export async function body(req, max = 20000) {
  const s = await req.text()
  if (s.length > max) throw new Err(413, 'qua_dai', 'Nội dung dài quá.')
  try { const o = JSON.parse(s || '{}'); if (o && typeof o === 'object') return o } catch {}
  throw new Err(400, 'sai_dang', 'Dữ liệu gửi lên không đúng.')
}
