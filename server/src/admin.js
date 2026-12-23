// Việc của chủ app: xem khách, trả lời tin, xác nhận đơn, đổi giá, phát hành bản mới.
import { ABC, DAY, Err, now, vnDay, rand, clip, ipOf, limit, same } from './util.js'
import { all, one, run, account, addMessage, extendTrial, isFull, moves, trial } from './core.js'
import { SECRET, missing, save } from './settings.js'
import { grant, paid } from './pay.js'
import { mailHtml, p, sendMail } from './mail.js'

export async function guard(env, req) {
  const k = /^Bearer (.+)$/.exec(req.headers.get('authorization') || '')?.[1]
  if (await same(k, env.ADMIN_KEY)) return
  await limit(env, 'ql:' + ipOf(req), 20, 900)
  throw new Err(401, 'sai_khoa', 'Mã quản lý không đúng.')
}
const show = s => { const o = { ...s }; for (const k of SECRET) o[k] = s[k] ? '••••' : ''; return o }

export async function admin(env, s, path, method, b, later) {
  const m = (re) => re.exec(path)
  let x
  if (path === 'tong-quan') {
    const days = []; for (let i = 13; i >= 0; i--) days.push(vnDay(now() - i * DAY))
    const r = await all(env, 'SELECT day,k,n FROM days WHERE day>=?', days[0]), by = {}
    for (const q of r) (by[q.day] ||= {})[q.k] = q.n
    const [todo, wait, dev, acc, life, money] = await Promise.all([
      one(env, 'SELECT COUNT(*) n FROM threads WHERE todo=1'), one(env, "SELECT COUNT(*) n FROM orders WHERE status IN ('pending','short') AND (told=1 OR status='short')"),
      one(env, 'SELECT COUNT(*) n, SUM(seen>?) week, SUM(playing>?) live FROM devices', now() - 7 * DAY, now() - 900), one(env, 'SELECT COUNT(*) n FROM accounts'),
      one(env, "SELECT COUNT(*) n FROM accounts WHERE plan='life'"), one(env, "SELECT COUNT(*) n, SUM(amount) vnd FROM orders WHERE status='paid'")])
    const tr = (await one(env, "SELECT COUNT(*) n FROM trials WHERE k LIKE 'a:%'")).n
    return { todo: todo.n, wait: wait.n, devices: dev.n, week: dev.week || 0, live: dev.live || 0, accounts: acc.n, life: life.n, sold: money.n, vnd: money.vnd || 0, trials: tr, selling: s.selling, missing: missing(s, env),
      main_build: s.main_build, days: days.map(d => ({ day: d, ...(by[d] || {}) })) }
  }
  // --- Tin nhắn ---
  if (path === 'tin' && method === 'GET') return { list: await all(env, `SELECT t.id,t.last_at,t.last_text,t.last_mine,t.todo,a.email,a.plan,a.until,d.model FROM threads t LEFT JOIN accounts a ON a.id=t.account_id LEFT JOIN devices d ON d.id=t.device_id
    WHERE t.last_text IS NOT NULL ORDER BY t.todo DESC, t.last_at DESC LIMIT 200`) }
  if ((x = m(/^tin\/(\d+)$/))) {
    const id = Number(x[1]), t = await one(env, 'SELECT * FROM threads WHERE id=?', id); if (!t) throw new Err(404, 'khong_co', 'Không thấy cuộc này.')
    if (method === 'POST') {
      const text = clip(b.text, 4000).trim()
      if (text) {
        await addMessage(env, t, { mine: false, text })
        // Khách đang không mở app thì gửi thêm một mail, để không phải đợi app tự hỏi
        const a = await account(env, t.account_id), d = await one(env, 'SELECT seen FROM devices WHERE id=?', t.device_id)
        if (a && (d?.seen || 0) < now() - 600) later(sendMail(env, s, { to: a.email, subject: 'PadMap trả lời bạn', text: text + '\n\nTrả lời tiếp: mở PadMap › Cài đặt › Nhắn cho PadMap.', html: mailHtml('PadMap trả lời bạn', p(text) + p('Muốn hỏi tiếp thì mở PadMap › Cài đặt › Nhắn cho PadMap.')) }).catch(() => {}))
      }
      else await run(env, 'UPDATE threads SET todo=? WHERE id=?', b.todo ? 1 : 0, id)
    }
    const d = await one(env, 'SELECT id,model,android,build,channel,seen,account_id,aid,sn FROM devices WHERE id=?', t.device_id), a = await account(env, t.account_id)
    return { id, todo: (await one(env, 'SELECT todo FROM threads WHERE id=?', id)).todo, messages: await all(env, 'SELECT id,mine,text,image,info,at,read FROM messages WHERE thread_id=? ORDER BY id DESC LIMIT 200', id).then(r => r.reverse()),
      device: d && { id: d.id, model: d.model, android: d.android, build: d.build, channel: d.channel, seen: d.seen, trial: await trial(env, d) }, account: a && { id: a.id, email: a.email, plan: isFull(a) ? a.plan : '', until: a.until } }
  }
  // --- Đơn hàng ---
  if (path === 'don' && method === 'GET') return {
    list: await all(env, "SELECT o.*, a.email FROM orders o LEFT JOIN accounts a ON a.id=o.account_id WHERE o.status!='pending' OR o.told=1 OR o.created>? ORDER BY (o.status IN ('short') OR (o.status='pending' AND o.told=1)) DESC, o.created DESC LIMIT 200", now() - 3 * DAY),
    loose: await all(env, 'SELECT id,at,amount,content,bank FROM txs WHERE order_id IS NULL ORDER BY at DESC LIMIT 50') }
  if ((x = m(/^don\/(PM\w{6})\/(nhan|huy|hoan)$/)) && method === 'POST') {
    const o = await one(env, 'SELECT * FROM orders WHERE id=?', x[1]); if (!o) throw new Err(404, 'khong_co', 'Không thấy đơn này.')
    if (x[2] === 'nhan') { await paid(env, s, o.id, 'tay', b.tx || null, later); if (b.tx) await run(env, 'UPDATE txs SET order_id=? WHERE id=?', o.id, String(b.tx)) }
    if (x[2] === 'huy' && o.status !== 'paid') await run(env, "UPDATE orders SET status='cancelled' WHERE id=?", o.id)
    if (x[2] === 'hoan' && o.status === 'paid') { await run(env, "UPDATE orders SET status='refunded' WHERE id=?", o.id); await run(env, 'UPDATE accounts SET plan=NULL, until=NULL WHERE id=?', o.account_id) }
    return { ok: true }
  }
  // --- Khách ---
  if (path === 'khach' && method === 'GET') {
    const q = '%' + String(b.q || '').toLowerCase().replace(/[%_]/g, '') + '%'
    return { list: await all(env, 'SELECT id,email,plan,until,created,seen,source,blocked FROM accounts WHERE email LIKE ? ORDER BY COALESCE(paid_at,0) DESC, seen DESC LIMIT 100', q) }
  }
  if ((x = m(/^khach\/(\d+)$/))) {
    const a = await account(env, Number(x[1])); if (!a) throw new Err(404, 'khong_co', 'Không thấy khách này.')
    if (method === 'POST') {
      if (b.do === 'life') await grant(env, a.id, 'life', 0, 'tang')
      else if (b.do === 'days') await grant(env, a.id, 'days', Math.min(3650, Math.max(1, b.days | 0)), 'tang')
      else if (b.do === 'revoke') await run(env, 'UPDATE accounts SET plan=NULL, until=NULL WHERE id=?', a.id)
      else if (b.do === 'moves') await run(env, 'UPDATE moves SET counted=0 WHERE account_id=?', a.id)
      else if (b.do === 'block') await run(env, 'UPDATE accounts SET blocked=1-blocked WHERE id=?', a.id)
      else if (b.do === 'note') await run(env, 'UPDATE accounts SET note=? WHERE id=?', clip(b.note, 1000), a.id)
      else throw new Err(400, 'viec_la', 'Không rõ việc cần làm.')
    }
    const c = await account(env, a.id)
    return { ...c, full: isFull(c), moves: await moves(env, s, c), devices: await all(env, 'SELECT id,model,android,build,seen,playing FROM devices WHERE account_id=? ORDER BY seen DESC', a.id),
      orders: await all(env, 'SELECT * FROM orders WHERE account_id=? ORDER BY created DESC LIMIT 20', a.id), thread: (await one(env, 'SELECT id FROM threads WHERE account_id=?', a.id))?.id || 0 }
  }
  if ((x = m(/^may\/(m\w{11})$/)) && method === 'POST') {
    const d = await one(env, 'SELECT * FROM devices WHERE id=?', x[1]); if (!d) throw new Err(404, 'khong_co', 'Không thấy máy này.')
    if (b.do === 'trial') await extendTrial(env, d, Math.min(365, Math.max(1, b.days | 0)))
    else if (b.do === 'block') await run(env, 'UPDATE devices SET blocked=1-blocked WHERE id=?', d.id)
    return { ok: true, trial: await trial(env, d) }
  }
  // --- Mã kích hoạt ---
  if (path === 'ma') {
    if (method === 'POST') {
      if (b.off) { await run(env, 'UPDATE gifts SET off=1 WHERE code=?', String(b.off)); return { ok: true } }
      const n = Math.min(200, Math.max(1, b.n | 0)), life = b.plan === 'life', days = life ? 0 : Math.min(3650, Math.max(1, b.days | 0)), out = []
      const max = Math.min(100000, Math.max(1, b.max | 0 || 1))
      const own = String(b.code || '').toUpperCase().replace(/[^0-9A-Z]/g, '').slice(0, 20)
      if (own && await one(env, 'SELECT 1 x FROM gifts WHERE code=?', own)) throw new Err(409, 'trung', 'Mã này có rồi.')
      for (let i = 0; i < (own ? 1 : n); i++) out.push(own || rand(12, ABC))
      await env.DB.batch(out.map(c => env.DB.prepare('INSERT INTO gifts(code,plan,days,max,created,note) VALUES(?,?,?,?,?,?)').bind(c, life ? 'life' : 'days', days, max, now(), clip(b.note, 200))))
      return { codes: out }
    }
    return { list: await all(env, 'SELECT * FROM gifts ORDER BY created DESC LIMIT 300') }
  }
  // --- Bản phát hành ---
  if (path === 'ban' && method === 'GET') return { list: (await all(env, 'SELECT * FROM builds ORDER BY build DESC LIMIT 30')).map(view), main_build: s.main_build, main_percent: s.main_percent, min_build: s.min_build }
  if (path === 'ban' && method === 'POST') { // CI ghi bản vừa build
    if (!(b.build > 0)) throw new Err(400, 'sai_dang', 'Thiếu số bản.')
    await run(env, 'INSERT INTO builds(build,name,notes,at,main,test) VALUES(?1,?2,?3,?4,?5,?6) ON CONFLICT(build) DO UPDATE SET name=?2,notes=?3,main=COALESCE(?5,main),test=COALESCE(?6,test)',
      b.build | 0, clip(b.name, 20), clip(b.notes, 4000), b.at > 0 ? b.at | 0 : now(), b.main ? JSON.stringify(b.main) : null, b.test ? JSON.stringify(b.test) : null)
    return { ok: true, main_build: s.main_build }
  }
  if (path === 'ban/giu' && method === 'POST') { // CI báo những bản còn tệp để tải; bản cũ không còn tệp thì bỏ khỏi danh sách
    const keep = (Array.isArray(b.builds) ? b.builds : []).map(Number).filter(n => n > 0); if (!keep.length) throw new Err(400, 'sai_dang', 'Thiếu danh sách bản.')
    if (s.main_build) keep.push(s.main_build)
    await run(env, `DELETE FROM builds WHERE build NOT IN (${keep.map(() => '?').join(',')})`, ...keep); return { ok: true }
  }
  if ((x = m(/^ban\/(\d+)\/phat-hanh$/)) && method === 'POST') {
    const n = Number(x[1]), r = await one(env, 'SELECT * FROM builds WHERE build=?', n)
    if (!r?.main) throw new Err(409, 'chua_co_tep', 'Bản này chưa có tệp cho khách.')
    const q = Math.min(100, Math.max(1, b.percent | 0 || 100)); await save(env, { main_build: n, main_percent: q })
    return { ok: true, main_build: n, percent: q }
  }
  // --- Cài đặt ---
  if (path === 'cai-dat') {
    if (method === 'POST') {
      const o = { ...b }; for (const k of SECRET) if (o[k] === '••••') delete o[k]
      if (o.notice_title !== undefined || o.notice_text !== undefined) o.notice_id = now()
      s = await save(env, o)
      if (s.selling && missing(s, env).length) { s = await save(env, { selling: false }); throw new Err(409, 'thieu', missing(s, env).includes('bank') ? 'Điền tài khoản ngân hàng trước rồi mới bật bán.' : 'Điền mật khẩu ứng dụng Gmail trước, để khách đăng nhập được.') }
    }
    return { ...show(s), missing: missing(s, env) }
  }
  throw new Err(404, 'khong_co', 'Không có mục này.')
}
export const view = r => ({ build: r.build, name: r.name, notes: r.notes, at: r.at, main: r.main ? JSON.parse(r.main) : null, test: r.test ? JSON.parse(r.test) : null })
