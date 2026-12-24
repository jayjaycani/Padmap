// Cửa vào trang quản lý: mã quản lý + mã 6 số gửi về mail chủ app. Trình duyệt chỉ giữ một chìa ngẫu nhiên trong cookie mà mã trên trang không đọc được,
// máy chủ chỉ giữ bản băm của chìa đó. Mỗi máy một chìa, đăng xuất từng máy được.
import { DAY, Err, clip, hmac, ipOf, limit, now, rand, same, sha } from './util.js'
import { all, one, run } from './core.js'
import { canMail } from './settings.js'
import { mailHtml, p, sendMail } from './mail.js'

const KEEP = 60 * DAY, LETTERS = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789'
const cookie = (env, v, age) => `pm_ql=${v}; Path=/api/ql; HttpOnly; SameSite=Strict; Max-Age=${age}${env.DEV === '1' ? '' : '; Secure'}`
export const vnTime = (t = now()) => { const s = new Date((t + 7 * 3600) * 1000).toISOString(); return `${s.slice(11, 16)} ngày ${+s.slice(8, 10)}/${+s.slice(5, 7)}/${s.slice(0, 4)}` }
export const log = (env, me, what) => run(env, 'INSERT INTO admin_log(at,who,what) VALUES(?,?,?)', now(), me?.name || '', clip(what, 300))

const nameOf = req => {
  const u = req.headers.get('user-agent') || ''
  const b = /EdgA?\//.test(u) ? 'Edge' : /SamsungBrowser/.test(u) ? 'Samsung Internet' : /Firefox|FxiOS/.test(u) ? 'Firefox' : /Chrome|CriOS/.test(u) ? 'Chrome' : /Safari/.test(u) ? 'Safari' : 'Trình duyệt lạ'
  return b + (/iPhone|iPad/.test(u) ? ', iPhone hoặc iPad' : /Android/.test(u) ? ', điện thoại Android' : /Windows/.test(u) ? ', máy tính Windows' : /Mac OS/.test(u) ? ', máy Mac' : '')
}
const placeOf = req => [req.cf?.city, req.cf?.country].filter(Boolean).join(', ')

/** Mã quản lý: mã chủ app tự đổi, chưa đổi thì là mã nằm trong tệp khóa. */
async function right(env, key) {
  const own = await one(env, "SELECT v FROM settings WHERE k='owner_key'")
  return own ? same(await hmac(env.SALT, 'ql:' + String(key || '')), own.v) : same(String(key || ''), env.ADMIN_KEY)
}

/** Ai đang gọi trang quản lý. Không phải chủ app thì chặn. */
export async function guard(env, req, path) {
  const k = /^Bearer (.+)$/.exec(req.headers.get('authorization') || '')?.[1]
  if (k) { // Quy trình dựng app ghi bản mới vào kho. Khóa này không xem được khách, không phát hành được.
    if ((/^ban(\/giu)?$/.test(path) || env.DEV === '1' && env.QL_THU === '1') && await same(k, env.ADMIN_KEY)) return { id: '', name: 'Quy trình dựng app' }
    await limit(env, 'ql:' + ipOf(req), 20, 900); throw new Err(401, 'sai_khoa', 'Mã quản lý không đúng.')
  }
  sameSite(req)
  const v = /(?:^|;\s*)pm_ql=(\w{40,})/.exec(req.headers.get('cookie') || '')?.[1], t = now()
  const s = v && await one(env, 'SELECT * FROM admin_sessions WHERE hash=?', await sha(v))
  if (!s || s.seen < t - KEEP) throw new Err(401, 'chua_vao', 'Đăng nhập lại nhé.')
  if (s.seen < t - 300) await run(env, 'UPDATE admin_sessions SET seen=?, place=? WHERE id=?', t, placeOf(req) || s.place, s.id)
  return s
}
/** Trang web khác mượn trình duyệt đang đăng nhập để gửi lệnh thì chặn. */
function sameSite(req) {
  const from = req.headers.get('origin'); if (req.method === 'GET' || !from) return
  let ok = false; try { ok = new URL(from).host === new URL(req.url).host } catch {}
  if (!ok) throw new Err(403, 'trang_la', 'Lệnh này không gửi từ trang quản lý.')
}

/** Vào: {key} rồi {key, code}. Trả {body, cookie}. */
export async function enter(env, s, req, b, later) {
  sameSite(req); await limit(env, 'vao:' + ipOf(req), 15, 900) // đếm trước khi so, gõ sai nhiều là bị chặn thật
  if (!await right(env, b.key)) throw new Err(401, 'sai_khoa', 'Mã quản lý không đúng.')
  let note = ''
  if (canMail(s, env)) {
    if (b.code) {
      const c = await one(env, "UPDATE codes SET tries=tries+1 WHERE email='quan-ly' RETURNING *")
      if (!c || c.exp < now() || c.tries > 6) throw new Err(400, 'ma_het_han', 'Mã đã hết hạn. Vào lại từ đầu nhé.')
      if (!await same(c.code, await hmac(env.SALT, 'quan-ly' + String(b.code).replace(/\D/g, '')))) throw new Err(400, 'ma_sai', 'Mã 6 số chưa đúng.')
      await run(env, "DELETE FROM codes WHERE email='quan-ly'")
    } else {
      const code = rand(6, '0123456789')
      await run(env, "INSERT INTO codes(email,code,exp,tries) VALUES('quan-ly',?1,?2,0) ON CONFLICT(email) DO UPDATE SET code=?1,exp=?2,tries=0", await hmac(env.SALT, 'quan-ly' + code), now() + 600)
      if (env.DEV === '1') await run(env, "INSERT INTO settings(k,v) VALUES('dev:quan-ly',?1) ON CONFLICT(k) DO UPDATE SET v=?1", code)
      try {
        await sendMail(env, s, { to: s.owner_email, subject: `${code} là mã vào trang quản lý PadMap`, text: `Mã vào trang quản lý: ${code}\n\nMã dùng được trong 10 phút. Không phải bạn đang vào thì có người biết mã quản lý của bạn: vào trang quản lý › Thêm › Bảo mật để đổi mã.`,
          html: mailHtml('Mã vào trang quản lý', `<div style="font-size:34px;font-weight:700;letter-spacing:8px;background:#fff1e6;color:#b53c06;border-radius:14px;padding:16px;text-align:center;margin:6px 0 16px">${code}</div>` + p('Mã dùng được trong 10 phút. Không phải bạn đang vào thì có người biết mã quản lý của bạn: vào trang quản lý › Thêm › Bảo mật để đổi mã.')) })
        const [u, h] = s.owner_email.split('@'); return { body: { need: 'code', to: u.slice(0, 2) + '•••@' + h } }
      } catch (e) {
        // Mật khẩu ứng dụng Gmail hỏng thì không được nhốt chủ app ở ngoài. Nhưng còn máy khác đang đăng nhập thì sửa ở máy đó, khỏi hạ mức an toàn.
        console.error('mail', e.message)
        if (await one(env, 'SELECT 1 x FROM admin_sessions WHERE seen>?', now() - KEEP)) throw new Err(502, 'mail_loi', 'Chưa gửi được mã về mail. Mở trang quản lý ở máy đang đăng nhập, xem lại mật khẩu ứng dụng Gmail.')
        note = ', không gửi được mã về mail'
      }
    }
  }
  const token = rand(48, LETTERS), me = { id: rand(8), name: nameOf(req) }, place = placeOf(req)
  await run(env, 'INSERT INTO admin_sessions(id,hash,name,place,created,seen) VALUES(?1,?2,?3,?4,?5,?5)', me.id, await sha(token), me.name, place, now())
  await log(env, me, 'Đăng nhập' + (place ? ' từ ' + place : '') + note)
  alarm(env, s, req, later, 'Có máy mới vào trang quản lý', `Máy: ${me.name}${place ? '\nNơi: ' + place : ''}\nLúc: ${vnTime()}`)
  return { body: { ok: true }, cookie: cookie(env, token, 400 * DAY) }
}
/** Báo chuyện quan trọng về mail chủ app. */
export function alarm(env, s, req, later, subject, text) {
  if (!canMail(s, env)) return
  text += `\n\nKhông phải bạn thì mở trang quản lý › Thêm › Bảo mật, bấm Đăng xuất mọi máy khác rồi đổi mã quản lý:\n${new URL(req.url).origin}/quan-ly/#baomat`
  later(sendMail(env, s, { to: s.owner_email, subject: '[PadMap] ' + subject, text }).catch(e => console.error('mail', e.message)))
}

/** Đăng xuất: máy này, một máy khác (b.id), hoặc mọi máy khác (b.others). */
export async function leave(env, me, b) {
  if (b.others) { await run(env, 'DELETE FROM admin_sessions WHERE id!=?', me.id); await log(env, me, 'Đăng xuất mọi máy khác'); return { body: { ok: true } } }
  if (b.id && b.id !== me.id) { const o = await one(env, 'DELETE FROM admin_sessions WHERE id=? RETURNING name', String(b.id)); if (o) await log(env, me, 'Đăng xuất máy: ' + o.name); return { body: { ok: true } } }
  await run(env, 'DELETE FROM admin_sessions WHERE id=?', me.id); await log(env, me, 'Đăng xuất'); return { body: { ok: true }, cookie: cookie(env, '', 0) }
}
export async function safety(env, s, me) {
  return { two: canMail(s, env), to: s.owner_email, own: !!await one(env, "SELECT 1 x FROM settings WHERE k='owner_key'"),
    sessions: (await all(env, 'SELECT id,name,place,created,seen FROM admin_sessions WHERE seen>? ORDER BY seen DESC', now() - KEEP)).map(x => ({ ...x, me: x.id === me.id })), log: await all(env, 'SELECT at,who,what FROM admin_log ORDER BY id DESC LIMIT 60') }
}
export async function changeKey(env, s, me, req, b, later) {
  await limit(env, 'doima:' + ipOf(req), 10, 900)
  if (!await right(env, b.old)) throw new Err(400, 'sai_khoa', 'Mã đang dùng chưa đúng.')
  const k = String(b.key || '').trim(); if (k.length < 12) throw new Err(400, 'ngan', 'Mã mới phải dài ít nhất 12 ký tự.')
  if (/^(.)\1+$/.test(k) || /^\d+$/.test(k)) throw new Err(400, 'de_doan', 'Mã mới dễ đoán quá. Trộn cả chữ và số nhé.')
  await run(env, "INSERT INTO settings(k,v) VALUES('owner_key',?1) ON CONFLICT(k) DO UPDATE SET v=?1", await hmac(env.SALT, 'ql:' + k))
  await run(env, 'DELETE FROM admin_sessions WHERE id!=?', me.id); await log(env, me, 'Đổi mã quản lý')
  alarm(env, s, req, later, 'Mã quản lý vừa được đổi', `Đổi ở: ${me.name}\nLúc: ${vnTime()}`)
  return { ok: true }
}
