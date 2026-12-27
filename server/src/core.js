// Phần lõi: máy, dùng thử, tài khoản, một tài khoản một máy.
import { DAY, Err, hmac, now, sha, limit, rand, clip, count } from './util.js'
import { canLogin } from './settings.js'
import { sign } from './ticket.js'

const one = (env, q, ...a) => env.DB.prepare(q).bind(...a).first()
const run = (env, q, ...a) => env.DB.prepare(q).bind(...a).run()
const all = async (env, q, ...a) => (await env.DB.prepare(q).bind(...a).all()).results
export { one, run, all }

const HEX = /^[0-9a-f]{64}$/

/** App cài lần đầu hoặc cài lại: cùng một máy thì vẫn là máy cũ. */
export async function register(env, b, ip) {
  if (!HEX.test(b.aid || '')) throw new Err(400, 'sai_dang', 'Thiếu mã máy.')
  await limit(env, 'reg:' + ip, 300, 3600)
  // tag: dấu của máy ghi vào vé, app tự tính lại được để biết vé có phải của chính máy này không
  const aid = await hmac(env.SALT, 'a:' + b.aid), tag = (await sha('ve:' + b.aid)).slice(0, 16), key = rand(32), kh = await sha(key), t = now()
  const f = [clip(b.model, 60), clip(b.android, 12), b.build | 0, b.channel === 'test' ? 'test' : 'main', clip(b.cert, 64)]
  const d = await one(env, 'SELECT id FROM devices WHERE aid=?', aid)
  if (d) { await run(env, 'UPDATE devices SET key=?,model=?,android=?,build=?,channel=?,cert=?,seen=? WHERE id=?', kh, ...f, t, d.id); return { id: d.id, key } }
  const id = 'm' + rand(11)
  await run(env, 'INSERT INTO devices(id,key,aid,tag,model,android,build,channel,cert,created,seen) VALUES(?,?,?,?,?,?,?,?,?,?,?)', id, kh, aid, tag, ...f, t, t)
  await count(env, 'cai_dat')
  return { id, key }
}

export async function device(env, req) {
  const m = /^Bearer (m\w{11})\.(\w{32})$/.exec(req.headers.get('authorization') || '')
  const d = m && await one(env, 'SELECT * FROM devices WHERE id=?', m[1])
  if (!d || d.key !== await sha(m[2])) throw new Err(401, 'may_la', 'Máy chủ chưa nhận ra máy này.')
  d.net = null
  return d
}
/** Nhớ mạng của máy, mỗi mạng ghi lại nhiều nhất 6 tiếng một lần. */
export async function touch(env, d, net, playing, build) {
  const t = now(); d.net = net
  const st = []
  if (t - (d.seen || 0) > 300 || playing || (build && build !== d.build)) st.push(env.DB.prepare('UPDATE devices SET seen=?, playing=?, build=? WHERE id=?').bind(t, playing ? t : d.playing || 0, build || d.build, d.id))
  if (d.account_id) st.push(env.DB.prepare('INSERT INTO nets(device_id,net,at) VALUES(?1,?2,?3) ON CONFLICT(device_id,net) DO UPDATE SET at=?3 WHERE at<?3-21600').bind(d.id, net, t))
  if (st.length) await env.DB.batch(st)
  if (playing) d.playing = t
}

// ---------- Dùng thử: tính theo máy ----------

const SAME_SN = 4 // máy rẻ tiền có khi cả lô chung một số máy: quá chừng này mã Android khác nhau thì bỏ qua số máy
async function trialRows(env, d) {
  const ks = ['a:' + d.aid]; if (d.sn) ks.push('s:' + d.sn)
  const r = await all(env, `SELECT * FROM trials WHERE k IN (${ks.map(() => '?').join(',')})`, ...ks)
  return r.filter(x => x.k[0] === 'a' || x.n <= SAME_SN)
}
export async function trial(env, d) {
  const r = await trialRows(env, d); if (!r.length) return null
  const x = r.reduce((p, q) => q.start + q.days * DAY > p.start + p.days * DAY && q.days > p.days ? q : p.start <= q.start ? p : q)
  return { start: x.start, end: x.start + x.days * DAY, days: x.days }
}
export async function startTrial(env, s, d) {
  const had = await trial(env, d), t = now()
  const start = had?.start ?? t, days = had?.days ?? s.trial_days
  const own = await one(env, 'SELECT k FROM trials WHERE k=?', 'a:' + d.aid)
  if (!own) {
    const st = [env.DB.prepare('INSERT OR IGNORE INTO trials(k,start,days) VALUES(?,?,?)').bind('a:' + d.aid, start, days)]
    if (d.sn) st.push(env.DB.prepare('INSERT INTO trials(k,start,days) VALUES(?1,?2,?3) ON CONFLICT(k) DO UPDATE SET n=n+1').bind('s:' + d.sn, start, days))
    await env.DB.batch(st)
    if (!had) await count(env, 'dung_thu')
  } else if (d.sn) await run(env, 'INSERT OR IGNORE INTO trials(k,start,days) VALUES(?,?,?)', 's:' + d.sn, start, days)
  return { start, end: start + days * DAY, days }
}
/** Chủ app cho thêm ngày thử. */
export async function extendTrial(env, d, days) {
  const cur = await trial(env, d), t = now()
  const base = cur ? cur.start : t, total = (cur ? Math.max(cur.days, Math.ceil((t - cur.start) / DAY)) : 0) + days
  for (const k of ['a:' + d.aid, ...(d.sn ? ['s:' + d.sn] : [])])
    await run(env, 'INSERT INTO trials(k,start,days) VALUES(?1,?2,?3) ON CONFLICT(k) DO UPDATE SET start=?2, days=?3', k, base, total)
}

// ---------- Tài khoản ----------

export const isFull = (a, t = now()) => !!a && (a.plan === 'life' || a.plan === 'days' && a.until > t)
export const account = (env, id) => id ? one(env, 'SELECT * FROM accounts WHERE id=?', id) : null
export const cleanMail = e => {
  const m = String(e || '').trim().toLowerCase()
  if (m.length > 100 || !/^[^\s@<>,;"']+@[^\s@<>,;"']+\.[a-z]{2,}$/.test(m)) throw new Err(400, 'mail_sai', 'Địa chỉ email chưa đúng.')
  return m
}

/** Tài khoản của riêng một máy, có khi khách nhập mã mà không đăng nhập. "Email" dạng may:<máy>, không trùng được với email thật. */
export const isAnon = a => !!a?.email?.startsWith('may:')
export async function ownAccount(env, d) {
  const e = 'may:' + d.id
  await run(env, 'INSERT INTO accounts(email,created,seen) VALUES(?1,?2,?2) ON CONFLICT(email) DO NOTHING', e, now())
  const a = await one(env, 'SELECT * FROM accounts WHERE email=?', e)
  await run(env, 'UPDATE devices SET account_id=? WHERE id=?', a.id, d.id); d.account_id = a.id
  return a
}
/** Khách nhập mã rồi mới thêm email: dồn quyền dùng, tin nhắn sang tài khoản email, bỏ tài khoản tạm. */
async function mergeInto(env, from, to) {
  const t = now(), q = (s, ...a) => env.DB.prepare(s).bind(...a), st = []
  if (from.plan === 'life') st.push(q("UPDATE accounts SET plan='life', until=NULL, paid_at=COALESCE(paid_at,?), source=CASE WHEN plan='life' THEN source ELSE ? END WHERE id=?", from.paid_at || t, from.source, to.id))
  else if (isFull(from, t) && to.plan !== 'life') st.push(q("UPDATE accounts SET until=?, plan='days', paid_at=COALESCE(paid_at,?), source=? WHERE id=?", (isFull(to, t) ? to.until : t) + from.until - t, from.paid_at || t, from.source, to.id))
  await env.DB.batch([...st, q('UPDATE OR IGNORE gift_uses SET account_id=? WHERE account_id=?', to.id, from.id), q('DELETE FROM gift_uses WHERE account_id=?', from.id), q('UPDATE threads SET account_id=NULL WHERE account_id=?', from.id),
    q('DELETE FROM moves WHERE account_id=?', from.id), q('UPDATE devices SET account_id=? WHERE account_id=?', to.id, from.id), q('DELETE FROM accounts WHERE id=?', from.id)])
}

/** Đăng nhập xong: gắn máy vào tài khoản. Quá số máy thì máy lâu không dùng nhất bị đăng xuất. */
export async function link(env, s, d, email, name) {
  const t = now(), tmp = await account(env, d.account_id)
  if (isAnon(tmp) && tmp.blocked) throw new Err(403, 'bi_khoa', 'Máy này đang bị khóa. Nhắn cho PadMap để được giúp.')
  await run(env, 'INSERT INTO accounts(email,name,created,seen) VALUES(?1,?2,?3,?3) ON CONFLICT(email) DO UPDATE SET seen=?3, name=COALESCE(NULLIF(?2,\'\'),name)', email, clip(name, 80), t)
  let a = await one(env, 'SELECT * FROM accounts WHERE email=?', email)
  if (a.blocked) throw new Err(403, 'bi_khoa', 'Tài khoản này đang bị khóa. Nhắn cho PadMap để được giúp.')
  if (isAnon(tmp)) { await mergeInto(env, tmp, a); d.account_id = a.id; a = await account(env, a.id) }
  if (d.account_id !== a.id) await run(env, 'UPDATE devices SET account_id=? WHERE id=?', a.id, d.id)
  d.account_id = a.id
  if (d.net) await run(env, 'INSERT INTO nets(device_id,net,at) VALUES(?1,?2,?3) ON CONFLICT(device_id,net) DO UPDATE SET at=?3', d.id, d.net, t)
  const extra = (await all(env, 'SELECT id FROM devices WHERE account_id=? AND id!=? ORDER BY (id=?) DESC, seen DESC', a.id, d.id, a.active_device || '')).slice(Math.max(0, s.max_devices - 1))
  for (const x of extra) await run(env, 'UPDATE devices SET account_id=NULL WHERE id=?', x.id)
  // Cuộc trò chuyện lúc chưa đăng nhập nhập vào cuộc của tài khoản
  const mine = await one(env, 'SELECT id FROM threads WHERE device_id=? AND account_id IS NULL', d.id)
  if (mine) {
    const main = await one(env, 'SELECT id FROM threads WHERE account_id=?', a.id)
    if (!main) await run(env, 'UPDATE threads SET account_id=? WHERE id=?', a.id, mine.id)
    else await env.DB.batch([
      env.DB.prepare('UPDATE messages SET thread_id=? WHERE thread_id=?').bind(main.id, mine.id),
      env.DB.prepare('UPDATE images SET thread_id=? WHERE thread_id=?').bind(main.id, mine.id),
      env.DB.prepare('UPDATE threads SET todo=MAX(todo,(SELECT todo FROM threads WHERE id=?1)), last_at=MAX(last_at,(SELECT last_at FROM threads WHERE id=?1)) WHERE id=?2').bind(mine.id, main.id),
      env.DB.prepare('DELETE FROM threads WHERE id=?').bind(mine.id)])
  }
  return a
}
export async function unlink(env, d) { if (isAnon(await account(env, d.account_id))) return; await run(env, 'UPDATE devices SET account_id=NULL WHERE id=?', d.id); d.account_id = null }

/** Những lần chuyển sang máy khác đã tính trong 30 ngày qua. */
export async function moves(env, s, a) {
  const r = await all(env, 'SELECT at FROM moves WHERE account_id=? AND counted=1 AND at>? ORDER BY at', a.id, now() - 30 * DAY)
  return { used: r.length, left: Math.max(0, s.moves - r.length), next: r.length >= s.moves ? r[r.length - s.moves].at + 30 * DAY : 0 }
}

/**
 * Giành chỗ chơi cho máy [d]. Một tài khoản chỉ một máy được chơi.
 * Không tính lượt khi: máy đầu tiên, vẫn là máy cũ (đăng xuất rồi vào lại), hoặc hai máy từng dùng chung một mạng (điện thoại và máy tính bảng ở nhà).
 */
export async function claim(env, s, a, d, take) {
  if (a.active_device === d.id) return
  const t = now(), old = a.active_device ? await one(env, 'SELECT * FROM devices WHERE id=?', a.active_device) : null
  let counted = 0
  if (old) {
    const free = d.net && await one(env, 'SELECT 1 x FROM nets WHERE device_id=? AND at>? AND net IN (SELECT net FROM nets WHERE device_id=? AND at>? UNION SELECT ?)', old.id, t - 30 * DAY, d.id, t - 30 * DAY, d.net)
    const busy = (old.playing || 0) > t - 900, m = await moves(env, s, a), name = old.model || 'máy kia'
    if (!free && !m.left) throw new Err(409, 'het_luot', `Tài khoản đã chuyển máy ${s.moves} lần trong 30 ngày. Cứ chơi tiếp ở ${name}, hoặc nhắn cho PadMap nếu bạn vừa đổi điện thoại.`, { other: name, next: m.next })
    if (!take) throw new Err(409, 'may_khac', busy ? `Tài khoản đang chơi ở ${name}. Chơi ở đây thì máy kia sẽ dừng.` : `Lần trước tài khoản chơi ở ${name}.`, { other: name, busy, free: !!free, left: m.left })
    counted = free ? 0 : 1
  }
  const r = await run(env, 'UPDATE accounts SET active_device=?1, active_at=?2 WHERE id=?3 AND active_device IS ?4', d.id, t, a.id, a.active_device ?? null)
  if (!r.meta.changes) throw new Err(409, 'may_khac', 'Vừa có máy khác vào chơi. Thử lại nhé.', { other: '', busy: true, free: false, left: 0 })
  await run(env, 'INSERT INTO moves(account_id,from_device,to_device,at,counted) VALUES(?,?,?,?,?)', a.id, old?.id ?? null, d.id, t, counted)
  a.active_device = d.id
}

// ---------- Trạng thái gửi về app ----------

// Số suất đã bán: nhớ một phút cho đỡ đọc cả bảng đơn mỗi lần khách mở app. Lúc tạo đơn thì đếm lại cho chắc.
let sold0 = { n: 0, at: 0 }
export async function price(env, s, sure = false) {
  if (sure || Date.now() - sold0.at > 60000) sold0 = { n: (await one(env, "SELECT COUNT(*) n FROM orders WHERE status='paid' AND plan='life'")).n, at: Date.now() }
  const sold = sold0.n
  const left = Math.max(0, s.early_slots - sold)
  return { life: left ? s.price_early : s.price_life, full: s.price_life, left: left && s.price_early < s.price_life ? left : 0, week: s.week_on ? s.price_week : 0 }
}

/** Máy này đang chơi từ lúc này, để máy khác hỏi vào thì biết là đang bận. */
export async function markPlaying(env, d) { d.playing = now(); await run(env, 'UPDATE devices SET playing=?1, seen=?1 WHERE id=?2', d.playing, d.id) }

export async function state(env, s, d, { withPrice = true } = {}) {
  const t = now(), a = await account(env, d.account_id)
  let plan, end = 0, seat = true, tr = null
  const tester = d.channel === 'test' && s.testers && a && s.testers.toLowerCase().split(/[,\s]+/).includes(a.email)
  if (d.blocked || a?.blocked) plan = 'blocked'
  else if (isFull(a, t)) { plan = 'full'; end = a.plan === 'days' ? a.until : 0; seat = a.active_device === d.id }
  else if (!s.selling || tester) plan = 'free'
  else { tr = await trial(env, d); plan = !tr ? 'new' : tr.end > t ? 'trial' : 'over'; end = tr ? tr.end : 0 }
  if (plan !== 'trial' && plan !== 'over' && plan !== 'new' && s.selling) tr = await trial(env, d)
  const ok = plan === 'free' || plan === 'trial' || plan === 'full' && seat
  // Vé sống đủ lâu để máy chủ có trục trặc vài ngày thì khách vẫn chơi được
  const exp = plan === 'trial' ? end : plan === 'full' ? Math.min(end || Infinity, t + 7 * DAY) : t + 30 * DAY
  const ticket = ok ? await sign(env, { d: d.id, h: d.tag, g: plan, e: exp, x: end }) : null
  const thr = await threadOf(env, d)
  const unread = thr ? (await one(env, 'SELECT COUNT(*) n FROM messages WHERE thread_id=? AND mine=0 AND read=0', thr.id)).n : 0
  const reply = unread ? await one(env, 'SELECT id,text,at FROM messages WHERE thread_id=? AND mine=0 AND read=0 ORDER BY id DESC LIMIT 1', thr.id) : null
  const o = { now: t, plan, end, seat, ticket, unread, login: canLogin(s, env), selling: s.selling, trial: { days: s.trial_days, end: tr?.end || 0 }, free_ai: s.free_ai, min_build: s.min_build }
  if (reply) o.reply = { id: reply.id, text: reply.text.slice(0, 400), at: reply.at }
  if (s.google_client_id) o.google = s.google_client_id
  if (s.notice_id && s.notice_title) o.notice = { id: s.notice_id, title: s.notice_title, text: s.notice_text }
  if (withPrice && s.selling && plan !== 'full') o.price = await price(env, s)
  if (a) {
    const m = await moves(env, s, a)
    const list = await all(env, 'SELECT id,model,seen,playing FROM devices WHERE account_id=? ORDER BY seen DESC', a.id)
    o.account = { email: isAnon(a) ? '' : a.email, anon: isAnon(a), plan: isFull(a, t) ? a.plan : '', until: a.until || 0, moves: s.moves, left: m.left, next: m.next,
      devices: list.map(x => ({ id: x.id, name: x.model, me: x.id === d.id, active: x.id === a.active_device, seen: x.seen })) }
  }
  return o
}

// ---------- Tin nhắn ----------

export const threadOf = (env, d) => d.account_id
  ? one(env, 'SELECT * FROM threads WHERE account_id=?1 OR (device_id=?2 AND account_id IS NULL) ORDER BY account_id IS NULL LIMIT 1', d.account_id, d.id)
  : one(env, 'SELECT * FROM threads WHERE device_id=? AND account_id IS NULL', d.id)
export async function openThread(env, d) {
  const t = await threadOf(env, d); if (t) return t
  await run(env, 'INSERT INTO threads(device_id,account_id,created,last_at) VALUES(?,?,?,?)', d.id, d.account_id ?? null, now(), now())
  return threadOf(env, d)
}
export async function addMessage(env, thr, { mine, text, image = null, info = null }) {
  const t = now(), short = image && !text ? '[ảnh]' : text.replace(/\s+/g, ' ').slice(0, 140)
  const r = await run(env, 'INSERT INTO messages(thread_id,mine,text,image,info,at) VALUES(?,?,?,?,?,?)', thr.id, mine ? 1 : 0, text, image, info, t)
  await run(env, 'UPDATE threads SET last_at=?, last_text=?, last_mine=?, todo=? WHERE id=?', t, short, mine ? 1 : 0, mine ? 1 : 0, thr.id)
  return { id: r.meta.last_row_id, at: t }
}
