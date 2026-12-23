// "Vé": giấy phép có chữ ký của máy chủ. App kiểm tra bằng khóa công khai nên không tự làm giả được, và vẫn chạy khi mất mạng vài ngày.
import { b64u, unb64u } from './util.js'
const te = new TextEncoder()
let key = null
async function priv(env) {
  if (!key) key = await crypto.subtle.importKey('pkcs8', unb64u(env.TICKET_KEY), { name: 'ECDSA', namedCurve: 'P-256' }, false, ['sign'])
  return key
}
/** p = { d: mã máy, h: mã Android đã băm, g: trial | full | free, e: hết hạn, x: ngày hết gói } */
export async function sign(env, p) {
  const m = b64u(te.encode(JSON.stringify(p)))
  const s = await crypto.subtle.sign({ name: 'ECDSA', hash: 'SHA-256' }, await priv(env), te.encode(m))
  return m + '.' + b64u(s)
}
