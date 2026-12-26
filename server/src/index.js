// Cổng vào của máy chủ PadMap. App gọi /api/*, trang quản lý gọi /api/ql/*, ngân hàng báo tiền về qua /sepay.
import { DAY, Err, body, clip, count, ipOf, json, limit, netOf, now, rand, same, sha, hmac, unb64u } from './util.js'
import { canMail, settings } from './settings.js'
import { addMessage, all, account, claim, cleanMail, device, isFull, link, markPlaying, one, openThread, price, register, run, startTrial, state, threadOf, touch, unlink, isAnon } from './core.js'
import { buy, orderView, redeem, sepay } from './pay.js'
import { admin, view } from './admin.js'
import { enter, guard, leave } from './owner.js'
import { sendMail, mailHtml, p } from './mail.js'

const jpg = b => b[0] === 0xFF && b[1] === 0xD8, png = b => b[0] === 0x89 && b[1] === 0x50, webp = b => b[0] === 0x52 && b[8] === 0x57

async function google(env, s, token) {
  const [h, pl, sig] = String(token || '').split('.'); if (!sig || !s.google_client_id) throw new Err(400, 'google_sai', 'Đăng nhập Google không được. Thử bằng email nhé.')
  const td = new TextDecoder(), head = JSON.parse(td.decode(unb64u(h))), c = JSON.parse(td.decode(unb64u(pl)))
  const keys = (await (await fetch('https://www.googleapis.com/oauth2/v3/certs', { cf: { cacheTtl: 3600, cacheEverything: true } })).json()).keys
  const k = keys.find(x => x.kid === head.kid), t = now()
  const ok = k && head.alg === 'RS256' && await crypto.subtle.verify('RSASSA-PKCS1-v1_5', await crypto.subtle.importKey('jwk', k, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']), unb64u(sig), new TextEncoder().encode(h + '.' + pl))
  if (!ok || c.aud !== s.google_client_id || !/^(https:\/\/)?accounts\.google\.com$/.test(c.iss) || c.exp < t || !c.email_verified) throw new Err(401, 'google_sai', 'Đăng nhập Google không được. Thử bằng email nhé.')
  return c
}

/** Bản mới cho máy này, null nếu đang là bản mới nhất. */
async function update(env, s, channel, build, id) {
  let r
  if (channel === 'test') r = await one(env, 'SELECT * FROM builds WHERE test IS NOT NULL ORDER BY build DESC LIMIT 1')
  else {
    if (!s.main_build) return null
    // Mở dần: chỉ một phần máy nhận trước, chọn cố định theo mã máy
    if (s.main_percent < 100 && parseInt((await sha('mo:' + s.main_build + id)).slice(0, 6), 16) % 100 >= s.main_percent) return null
    r = await one(env, 'SELECT * FROM builds WHERE build=?', s.main_build)
  }
  if (!r || r.build <= build) return null
  const v = view(r), f = channel === 'test' ? v.test : v.main
  return f ? { build: v.build, name: v.name, notes: v.notes, url: f.url, size: f.size, sha: f.sha, must: channel !== 'test' && build < s.min_build } : null
}

async function api(env, ctx, req, url) {
  const path = url.pathname.slice(5), later = q => ctx.waitUntil(q), get = req.method === 'GET', s = await settings(env)
  if (path.startsWith('ql/')) {
    const reply = r => json(r.body, 200, r.cookie ? { 'set-cookie': r.cookie } : {}), what = path.slice(3)
    if (what === 'vao' && !get) return reply(await enter(env, s, req, await body(req), later))
    const me = await guard(env, req, what), o = get ? Object.fromEntries(url.searchParams) : await body(req)
    if (what === 'ra' && !get) return reply(await leave(env, me, o))
    if (what.startsWith('anh/')) return image(env, what.slice(4))
    return json(await admin(env, s, what, req.method, o, later, me, req))
  }
  if (path === 'may' && !get) return json(await register(env, await body(req), ipOf(req)))
  if (path === 'thong-tin') { // cho trang tải app
    const r = s.main_build ? await one(env, 'SELECT * FROM builds WHERE build=?', s.main_build) : null
    return json({ selling: s.selling, trial_days: s.trial_days, moves: s.moves, price: s.selling ? await price(env, s) : null, build: r ? { name: r.name, at: r.at, size: view(r).main?.size || 0 } : null }, 200, { 'cache-control': 'public, max-age=60' })
  }
  const d = await device(env, req), net = await netOf(req, env)
  if (path === 'tin/anh' && !get) {
    await limit(env, 'anh:' + d.id, 12, DAY)
    const buf = new Uint8Array(await req.arrayBuffer())
    if (buf.length > 900000) throw new Err(413, 'anh_nang', 'Ảnh nặng quá.')
    if (!jpg(buf) && !png(buf) && !webp(buf)) throw new Err(400, 'anh_la', 'Tệp này không phải ảnh.')
    const t = await openThread(env, d), id = rand(20)
    await env.DB.prepare('INSERT INTO images(id,thread_id,type,data,at) VALUES(?,?,?,?,?)').bind(id, t.id, jpg(buf) ? 'image/jpeg' : png(buf) ? 'image/png' : 'image/webp', buf.buffer, now()).run()
    const m = await addMessage(env, t, { mine: true, text: '', image: id }); tell(env, s, t, d, '[gửi ảnh]', later)
    return json({ id: m.id, image: id, at: m.at })
  }
  if (path.startsWith('tin/anh/')) return image(env, path.slice(8), await threadOf(env, d) || { id: -1 })
  const b = get ? {} : await body(req), on = !!b.playing
  await touch(env, d, net, on, b.build | 0)
  const now_ = async extra => json({ ...await state(env, s, d), ...extra })

  switch (path) {
    case 'ping': { // app báo đang mở / đang chơi, nhận lại trạng thái và bản mới
      const o = await state(env, s, d, { withPrice: !on }), u = await update(env, s, d.channel, b.build | 0 || d.build, d.id)
      return json(u ? { ...o, update: u } : o)
    }
    case 'start': { // bấm Bắt đầu
      if (/^[0-9a-f]{64}$/.test(b.sn || '') && !d.sn) { d.sn = await hmac(env.SALT, 's:' + b.sn); await run(env, 'UPDATE devices SET sn=? WHERE id=?', d.sn, d.id) }
      const a = await account(env, d.account_id)
      if (isFull(a) && !a.blocked && !d.blocked) await claim(env, s, a, d, !!b.take)
      else if (s.selling && !d.blocked && !a?.blocked) await startTrial(env, s, d)
      await markPlaying(env, d); return now_()
    }
    case 'login/code': {
      const email = cleanMail(b.email); if (!canMail(s, env)) throw new Err(503, 'chua_co_mail', 'Chưa đăng nhập bằng email được. Nhắn cho PadMap nhé.')
      await limit(env, 'ma:' + email, 5, 3600); await limit(env, 'mam:' + d.id, 8, 3600); await limit(env, 'maip:' + ipOf(req), 80, 3600)
      const code = rand(6, '0123456789')
      await run(env, 'INSERT INTO codes(email,code,exp,tries) VALUES(?1,?2,?3,0) ON CONFLICT(email) DO UPDATE SET code=?2,exp=?3,tries=0', email, await hmac(env.SALT, email + code), now() + 900)
      if (env.DEV === '1') await run(env, 'INSERT INTO settings(k,v) VALUES(?1,?2) ON CONFLICT(k) DO UPDATE SET v=?2', 'dev:' + email, code)
      try {
        await sendMail(env, s, { to: email, subject: `${code} là mã đăng nhập PadMap`, text: `Mã đăng nhập PadMap của bạn: ${code}\n\nMã dùng được trong 15 phút. Đừng đưa mã cho ai, kể cả người tự xưng là PadMap. Không phải bạn yêu cầu thì cứ bỏ qua thư này.`,
          html: mailHtml('Mã đăng nhập của bạn', `<div style="font-size:34px;font-weight:700;letter-spacing:8px;background:#fff1e6;color:#b53c06;border-radius:14px;padding:16px;text-align:center;margin:6px 0 16px">${code}</div>` + p('Mã dùng được trong 15 phút. Đừng đưa mã cho ai, kể cả người tự xưng là PadMap.\nKhông phải bạn yêu cầu thì cứ bỏ qua thư này.')) })
      } catch (e) { console.error('mail', e.message); throw new Err(502, 'mail_loi', 'Chưa gửi được mã. Thử lại sau một phút nhé.') }
      return json({ ok: true })
    }
    case 'login': {
      const email = cleanMail(b.email), c = await one(env, 'UPDATE codes SET tries=tries+1 WHERE email=? RETURNING *', email)
      if (!c || c.exp < now() || c.tries > 6) throw new Err(400, 'ma_het_han', 'Mã đã hết hạn. Bấm gửi lại mã.')
      if (!await same(c.code, await hmac(env.SALT, email + String(b.code || '').replace(/\D/g, '')))) throw new Err(400, 'ma_sai', 'Mã chưa đúng.')
      await run(env, 'DELETE FROM codes WHERE email=?', email)
      await link(env, s, d, email, ''); await count(env, 'dang_nhap'); return now_()
    }
    case 'login/google': { await limit(env, 'gg:' + d.id, 20, 3600); const c = await google(env, s, b.token); await link(env, s, d, cleanMail(c.email), c.name); await count(env, 'dang_nhap'); return now_() }
    case 'logout': await unlink(env, d); return now_()
    case 'logout/other': { // đăng xuất máy kia từ máy này
      const o = await one(env, 'SELECT id FROM devices WHERE id=? AND account_id=?', String(b.id || ''), d.account_id || -1); if (o && o.id !== d.id) await run(env, 'UPDATE devices SET account_id=NULL WHERE id=?', o.id); return now_()
    }
    case 'buy': await limit(env, 'mua:' + d.id, 20, 3600); return json(await buy(env, s, d, String(b.plan || 'life')))
    case 'order': {
      const o = await one(env, 'SELECT * FROM orders WHERE id=? AND account_id=?', String(b.id || ''), d.account_id || -1); if (!o) throw new Err(404, 'khong_co', 'Không thấy đơn này.')
      if (b.told && !o.told && o.status === 'pending') { // khách bấm "Tôi đã chuyển": nhắc chủ app xem khi không có báo tiền tự động
        await run(env, 'UPDATE orders SET told=1 WHERE id=?', o.id); const a = await account(env, o.account_id)
        later(sendMail(env, s, { to: s.owner_email, subject: `[PadMap] ${a.email} báo đã chuyển tiền, đơn ${o.id}`, text: `Số tiền ${o.amount}đ, nội dung ${o.id}.\nKiểm tra tài khoản ngân hàng rồi bấm Đã nhận tiền ở trang quản lý:\n${url.origin}/quan-ly/#don` }).catch(() => {}))
      }
      return json({ ...orderView(s, o), told: o.told || !!b.told })
    }
    case 'redeem': await limit(env, 'doi:' + d.id, 10, 3600); await limit(env, 'doiip:' + ipOf(req), 60, 3600); { const g = await redeem(env, d, b.code); return now_({ gift: g }) }
    case 'messages': { // đọc cuộc trò chuyện; [read] = đang mở màn chat
      const t = await threadOf(env, d); if (!t) return json({ messages: [] })
      const list = await all(env, 'SELECT id,mine,text,image,at,read FROM messages WHERE thread_id=? AND id>? ORDER BY id DESC LIMIT 100', t.id, b.after | 0)
      if (b.read) await run(env, 'UPDATE messages SET read=1 WHERE thread_id=? AND mine=0 AND read=0', t.id)
      return json({ messages: list.reverse() })
    }
    case 'send': {
      const text = clip(b.text, 3000).trim(); if (!text) throw new Err(400, 'trong', 'Bạn chưa gõ gì.')
      await limit(env, 'tin:' + d.id, 30, 3600); await limit(env, 'tinng:' + d.id, 80, DAY)
      const t = await openThread(env, d), m = await addMessage(env, t, { mine: true, text, info: clip(b.info, 6000) || null })
      await count(env, 'tin_nhan'); tell(env, s, t, d, text, later, clip(b.info, 1500), url.origin)
      return json({ id: m.id, at: m.at })
    }
  }
  throw new Err(404, 'khong_co', 'Không có mục này.')
}

/** Báo chủ app có tin mới, mỗi khách tối đa 10 phút một thư. */
function tell(env, s, t, d, text, later, info = '', origin = '') {
  if (!canMail(s, env) || t.mailed > now() - 600) return
  later((async () => {
    await run(env, 'UPDATE threads SET mailed=? WHERE id=?', now(), t.id); const a = await account(env, d.account_id)
    await sendMail(env, s, { to: s.owner_email, subject: `[PadMap] ${!isAnon(a) && a?.email || d.model || 'Khách'}: ${text.replace(/\s+/g, ' ').slice(0, 60)}`, replyTo: isAnon(a) ? undefined : a?.email,
      text: `${text}\n\nTừ: ${isAnon(a) ? 'khách dùng mã, chưa có email' : a?.email || 'chưa đăng nhập'}${isFull(a) ? ' (đã mua)' : ''}\nMáy: ${d.model}, Android ${d.android}, bản ${d.build}\nCuộc số ${t.id}\n\nTrả lời: ${origin}/quan-ly/#tin/${t.id}${info ? '\n\n' + info : ''}` })
  })().catch(e => console.error('mail', e.message)))
}
/** [thr] = cuộc trò chuyện của máy đang hỏi; không truyền = chủ app xem. */
async function image(env, id, thr) {
  const r = await one(env, 'SELECT * FROM images WHERE id=?', id)
  if (!r || thr !== undefined && r.thread_id !== thr.id) throw new Err(404, 'khong_co', 'Ảnh không còn.')
  return new Response(new Uint8Array(r.data), { headers: { 'content-type': r.type, 'cache-control': 'private, max-age=86400', 'x-content-type-options': 'nosniff' } })
}

/** Chỉ có khi chạy thử tại chỗ (DEV=1), không bao giờ bật trên máy chủ thật. */
async function dev(env, url) {
  const q = Object.fromEntries(url.searchParams)
  if (url.pathname === '/dev/ma') return json({ code: (await one(env, 'SELECT v FROM settings WHERE k=?', 'dev:' + q.email))?.v || null })
  if (url.pathname === '/dev/lui') { await run(env, 'UPDATE trials SET start=start-?', Number(q.ngay) * DAY); return json({ ok: true }) }
  if (url.pathname === '/dev/chuyen') { await run(env, 'UPDATE moves SET at=at-?', Number(q.ngay) * DAY); return json({ ok: true }) }
  if (url.pathname === '/dev/xoa') { for (const t of ['settings', 'devices', 'nets', 'trials', 'accounts', 'moves', 'codes', 'orders', 'txs', 'gifts', 'gift_uses', 'threads', 'messages', 'images', 'builds', 'days', 'rate', 'admin_sessions', 'admin_log']) await run(env, 'DELETE FROM ' + t); await settings(env, true); return json({ ok: true }) }
  if (url.pathname === '/dev/mang') { await run(env, 'DELETE FROM nets'); return json({ ok: true }) }
  return json({ error: 'dev' }, 404)
}

export default {
  async fetch(req, env, ctx) {
    const url = new URL(req.url)
    try {
      if (url.pathname.startsWith('/dev/') && env.DEV === '1') return await dev(env, url)
      if (url.pathname.startsWith('/api/')) return await api(env, ctx, req, url)
      if (url.pathname === '/sepay' && req.method === 'POST') return json(await sepay(env, await settings(env, true), req, await body(req), q => ctx.waitUntil(q)))
      if (url.pathname === '/tai') { // nút Tải: luôn ra bản khách đang nhận
        const s = await settings(env), r = s.main_build ? await one(env, 'SELECT * FROM builds WHERE build=?', s.main_build) : null, f = r && view(r).main
        if (f) ctx.waitUntil(count(env, 'tai_ve'))
        return Response.redirect(f ? new URL(f.url, url.origin).href : url.origin + '/#chua-co', 302)
      }
      return env.ASSETS ? env.ASSETS.fetch(req) : new Response('PadMap')
    } catch (e) {
      if (e instanceof Err) return json({ error: e.code, message: e.message, ...(e.extra || {}) }, e.status)
      console.error(e.stack || e); return json({ error: 'loi', message: 'Máy chủ đang trục trặc. Thử lại sau ít phút nhé.' }, 500)
    }
  },
  /** Mỗi đêm dọn rác: mã cũ, bộ đếm cũ, ảnh quá 90 ngày. */
  async scheduled(_, env) {
    const t = now()
    await env.DB.batch([
      env.DB.prepare('DELETE FROM rate WHERE exp<?').bind(t), env.DB.prepare('DELETE FROM codes WHERE exp<?').bind(t),
      env.DB.prepare('DELETE FROM nets WHERE at<?').bind(t - 60 * DAY), env.DB.prepare('DELETE FROM admin_sessions WHERE seen<?').bind(t - 60 * DAY), env.DB.prepare('DELETE FROM admin_log WHERE at<?').bind(t - 365 * DAY), env.DB.prepare('DELETE FROM images WHERE at<?').bind(t - 90 * DAY),
      env.DB.prepare("UPDATE orders SET status='cancelled' WHERE status='pending' AND told=0 AND created<?").bind(t - 30 * DAY)])
  },
}
