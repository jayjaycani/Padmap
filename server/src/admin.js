// Việc của chủ app: xem khách, trả lời tin, xác nhận đơn, đổi giá, phát hành bản mới.
import { ABC, DAY, Err, now, vnDay, rand, clip } from './util.js'
import { all, one, run, account, addMessage, cleanMail, extendTrial, isAnon, isFull, moves, trial } from './core.js'
import { SECRET, missing, save } from './settings.js'
import { grant, paid } from './pay.js'
import { mailHtml, p, sendMail } from './mail.js'
import { alarm, changeKey, leave, log, safety, vnTime } from './owner.js'

const show = s => { const o = { ...s }; for (const k of SECRET) o[k] = s[k] ? '••••' : ''; return o }

const vnd = n => String(n).replace(/\B(?=(\d{3})+$)/g, '.') + 'đ'

/** [me] = máy đang đăng nhập, ghi vào nhật ký. */
export async function admin(env, s, path, method, b, later, me, req) {
  const m = (re) => re.exec(path), did = what => log(env, me, what)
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
        if (a && !isAnon(a) && (d?.seen || 0) < now() - 600) later(sendMail(env, s, { to: a.email, subject: 'PadMap trả lời bạn', text: text + '\n\nTrả lời tiếp: mở PadMap › Cài đặt › Nhắn cho PadMap.', html: mailHtml('PadMap trả lời bạn', p(text) + p('Muốn hỏi tiếp thì mở PadMap › Cài đặt › Nhắn cho PadMap.')) }).catch(() => {}))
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
    const o = await one(env, 'SELECT * FROM orders WHERE id=?', x[1]); if (!o?.account_id) throw new Err(404, 'khong_co', o ? 'Khách của đơn này đã bị xóa.' : 'Không thấy đơn này.')
    const who = (await account(env, o.account_id))?.email || ''
    if (x[2] === 'nhan') { if (await paid(env, s, o.id, 'tay', b.tx || null, later)) await did(`Đã nhận ${vnd(o.amount)} của ${who}, đơn ${o.id}`); if (b.tx) await run(env, 'UPDATE txs SET order_id=? WHERE id=?', o.id, String(b.tx)) }
    if (x[2] === 'huy' && o.status !== 'paid') await run(env, "UPDATE orders SET status='cancelled' WHERE id=?", o.id)
    if (x[2] === 'hoan' && o.status === 'paid') { await run(env, "UPDATE orders SET status='refunded' WHERE id=?", o.id); await run(env, 'UPDATE accounts SET plan=NULL, until=NULL WHERE id=?', o.account_id); await did(`Hoàn tiền ${vnd(o.amount)} cho ${who}, đơn ${o.id}`) }
    return { ok: true }
  }
  // --- Khách ---
  if (path === 'khach' && method === 'GET') {
    const q = '%' + String(b.q || '').toLowerCase().replace(/[%_]/g, '') + '%', full = "(plan='life' OR plan='days' AND until>" + now() + ')'
    const kind = { mua: ` AND ${full} AND source='mua'`, tang: ` AND ${full} AND source!='mua'`, chua: ` AND (plan IS NULL OR NOT ${full})`, khoa: ' AND blocked=1' }[b.loai] || ''
    return { list: await all(env, `SELECT id,email,plan,until,created,seen,source,blocked,note,(SELECT g.shop FROM gift_uses u JOIN gifts g ON g.code=u.code WHERE u.account_id=accounts.id AND g.shop IS NOT NULL LIMIT 1) shop FROM accounts WHERE email LIKE ?${kind} ORDER BY COALESCE(paid_at,0) DESC, seen DESC LIMIT 100`, q) }
  }
  // Tặng bằng email: người đó chưa cài app cũng được, đăng nhập đúng email là có luôn
  if (path === 'khach/tang' && method === 'POST') {
    const list = [...new Set(String(b.emails || '').split(/[\s,;]+/).filter(Boolean))], life = b.plan !== 'days', days = Math.min(3650, Math.max(1, b.days | 0)), t = now(), good = [], bad = []
    if (!list.length) throw new Err(400, 'trong', 'Gõ ít nhất một email.')
    if (list.length > 10) throw new Err(400, 'nhieu', 'Mỗi lần tặng nhiều nhất 10 người.')
    for (const x of list) try { const e = cleanMail(x); if (!good.includes(e)) good.push(e) } catch { bad.push(x.slice(0, 100)) }
    const qs = good.map(() => '?').join(','), had = good.length ? (await all(env, `SELECT email FROM accounts WHERE plan='life' AND email IN (${qs})`, ...good)).map(a => a.email) : []
    const give = good.filter(e => !had.includes(e)), note = clip(b.note, 1000).trim() || null
    if (give.length) {
      await env.DB.batch(give.map(e => life
        ? env.DB.prepare("INSERT INTO accounts(email,plan,paid_at,source,note,created) VALUES(?1,'life',?2,'tang',?3,?2) ON CONFLICT(email) DO UPDATE SET plan='life', until=NULL, paid_at=COALESCE(paid_at,?2), source='tang', note=COALESCE(?3,note)").bind(e, t, note)
        : env.DB.prepare("INSERT INTO accounts(email,plan,until,paid_at,source,note,created) VALUES(?1,'days',?2+?4,?2,'tang',?3,?2) ON CONFLICT(email) DO UPDATE SET until=CASE WHEN plan='days' AND until>?2 THEN until ELSE ?2 END+?4, plan='days', paid_at=COALESCE(paid_at,?2), source='tang', note=COALESCE(?3,note)").bind(e, t, note, days * DAY)))
      await did(`Tặng ${life ? 'trọn đời' : days + ' ngày'} cho ${give.join(', ')}`)
      if (b.mail) later((async () => { for (const e of give) try { await sendMail(env, s, gift(e, life, days, new URL(req.url).origin)) } catch (er) { console.error('mail', er.message) } })())
    }
    return { done: give, had, bad }
  }
  if ((x = m(/^khach\/(\d+)$/))) {
    const a = await account(env, Number(x[1])); if (!a) throw new Err(404, 'khong_co', 'Không thấy khách này.')
    if (method === 'POST') {
      let said = ''
      if (b.do === 'life') { await grant(env, a.id, 'life', 0, 'tang'); said = 'Tặng trọn đời cho ' }
      else if (b.do === 'days') { const n = Math.min(3650, Math.max(1, b.days | 0)); await grant(env, a.id, 'days', n, 'tang'); said = `Tặng ${n} ngày cho ` }
      else if (b.do === 'revoke') { await run(env, 'UPDATE accounts SET plan=NULL, until=NULL WHERE id=?', a.id); said = 'Thu hồi bản quyền của ' }
      else if (b.do === 'moves') { await run(env, 'UPDATE moves SET counted=0 WHERE account_id=?', a.id); said = 'Trả lại lượt chuyển máy cho ' }
      else if (b.do === 'block') { await run(env, 'UPDATE accounts SET blocked=1-blocked WHERE id=?', a.id); said = a.blocked ? 'Mở khóa ' : 'Khóa ' }
      else if (b.do === 'note') await run(env, 'UPDATE accounts SET note=? WHERE id=?', clip(b.note, 1000), a.id)
      else if (b.do === 'email') { // khách mất email cũ: chuyển cả bản quyền, máy, tin nhắn sang email mới
        const e = cleanMail(b.email); if (await one(env, 'SELECT 1 x FROM accounts WHERE email=? AND id!=?', e, a.id)) throw new Err(409, 'trung', 'Email này đang là một khách khác.')
        await run(env, 'UPDATE accounts SET email=? WHERE id=?', e, a.id); said = `Đổi email sang ${e} cho `
      } else if (b.do === 'delete') { // xóa hẳn theo yêu cầu của khách; đơn hàng giữ lại để còn tính tiền, nhưng không còn tên ai
        const th = 'SELECT id FROM threads WHERE account_id=?'
        await env.DB.batch([`DELETE FROM images WHERE thread_id IN (${th})`, `DELETE FROM messages WHERE thread_id IN (${th})`, 'DELETE FROM threads WHERE account_id=?', 'UPDATE devices SET account_id=NULL WHERE account_id=?', 'DELETE FROM moves WHERE account_id=?', 'DELETE FROM gift_uses WHERE account_id=?', "UPDATE orders SET status=CASE WHEN status IN ('pending','short') THEN 'cancelled' ELSE status END, account_id=NULL WHERE account_id=?", 'DELETE FROM accounts WHERE id=?'].map(q => env.DB.prepare(q).bind(a.id)))
        await did('Xóa hẳn một khách'); return { gone: true }
      } else throw new Err(400, 'viec_la', 'Không rõ việc cần làm.')
      if (said) await did(said + (isAnon(a) ? 'khách dùng mã' : a.email))
    }
    const c = await account(env, a.id)
    return { ...c, full: isFull(c), moves: await moves(env, s, c), devices: await all(env, 'SELECT id,model,android,build,seen,playing FROM devices WHERE account_id=? ORDER BY seen DESC', a.id),
      orders: await all(env, 'SELECT * FROM orders WHERE account_id=? ORDER BY created DESC LIMIT 20', a.id), thread: (await one(env, 'SELECT id FROM threads WHERE account_id=?', a.id))?.id || 0 }
  }
  if ((x = m(/^may\/(m\w{11})$/)) && method === 'POST') {
    const d = await one(env, 'SELECT * FROM devices WHERE id=?', x[1]); if (!d) throw new Err(404, 'khong_co', 'Không thấy máy này.')
    if (b.do === 'trial') { const n = Math.min(365, Math.max(1, b.days | 0)); await extendTrial(env, d, n); await did(`Thêm ${n} ngày thử cho máy ${d.model}`) }
    else if (b.do === 'block') { await run(env, 'UPDATE devices SET blocked=1-blocked WHERE id=?', d.id); await did((d.blocked ? 'Mở khóa máy ' : 'Khóa máy ') + d.model) }
    return { ok: true, trial: await trial(env, d) }
  }
  // --- Mã kích hoạt ---
  if (path === 'ma') {
    if (method === 'POST') {
      if (b.off) { await run(env, 'UPDATE gifts SET off=1 WHERE code=?', String(b.off)); await did('Tắt mã kích hoạt ' + String(b.off).slice(0, 4) + '…'); return { ok: true } }
      if (b.shop_off) { const r = await run(env, 'UPDATE gifts SET off=1 WHERE shop=? AND used<max AND off=0', String(b.shop_off)); await did(`Tắt ${r.meta.changes} mã chưa dùng của shop ${b.shop_off}`); return { off: r.meta.changes } }
      const n = Math.min(200, Math.max(1, b.n | 0)), life = b.plan === 'life', days = life ? 0 : Math.min(3650, Math.max(1, b.days | 0)), out = []
      const shop = clip(b.shop, 60).trim().replace(/\s+/g, ' ')
      if (shop) { // mỗi mã một người: lộ một mã thì cũng chỉ mất một lượt
        const head = shop.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/gi, 'd').toUpperCase().replace(/[^0-9A-Z]/g, '').slice(0, 8) || 'SHOP'
        const had = (await all(env, 'SELECT DISTINCT shop FROM gifts WHERE shop IS NOT NULL')).find(x => x.shop.toLowerCase() === shop.toLowerCase())?.shop || shop
        for (let i = 0; i < n; i++) out.push(head + rand(6, ABC))
        await env.DB.batch(out.map(c => env.DB.prepare('INSERT INTO gifts(code,plan,days,max,created,note,shop) VALUES(?,?,?,1,?,NULL,?)').bind(c, life ? 'life' : 'days', days, now(), had)))
        await did(`Tạo ${n} mã ${life ? 'trọn đời' : days + ' ngày'} cho shop ${had}`)
        return { codes: out, shop: had }
      }
      const max = Math.min(100000, Math.max(1, b.max | 0 || 1))
      const own = String(b.code || '').toUpperCase().replace(/[^0-9A-Z]/g, '').slice(0, 20)
      if (own && await one(env, 'SELECT 1 x FROM gifts WHERE code=?', own)) throw new Err(409, 'trung', 'Mã này có rồi.')
      for (let i = 0; i < (own ? 1 : n); i++) out.push(own || rand(12, ABC))
      await env.DB.batch(out.map(c => env.DB.prepare('INSERT INTO gifts(code,plan,days,max,created,note) VALUES(?,?,?,?,?,?)').bind(c, life ? 'life' : 'days', days, max, now(), clip(b.note, 200))))
      await did(`Tạo ${out.length} mã kích hoạt ${life ? 'trọn đời' : days + ' ngày'}, mỗi mã ${max} người`)
      return { codes: out }
    }
    return { list: await all(env, 'SELECT * FROM gifts WHERE shop IS NULL ORDER BY created DESC LIMIT 300'),
      // bought = khách của shop sau đó tự bỏ tiền mua
      shops: await all(env, `SELECT g.shop, COUNT(*) n, SUM(g.used) used, SUM(g.used<g.max AND g.off=0) con, MAX(g.created) at,
        (SELECT COUNT(DISTINCT o.account_id) FROM orders o JOIN gift_uses u ON u.account_id=o.account_id JOIN gifts x ON x.code=u.code WHERE o.status='paid' AND x.shop=g.shop) bought
        FROM gifts g WHERE g.shop IS NOT NULL GROUP BY g.shop ORDER BY at DESC LIMIT 200`),
      free: await all(env, 'SELECT code,shop,plan,days FROM gifts WHERE shop IS NOT NULL AND used<max AND off=0 ORDER BY created DESC LIMIT 2000') }
  }
  // --- Bản phát hành ---
  if (path === 'ban' && method === 'GET') return { list: (await all(env, 'SELECT * FROM builds ORDER BY build DESC LIMIT 30')).map(view), main_build: s.main_build, main_percent: s.main_percent, min_build: s.min_build }
  if (path === 'ban' && method === 'POST') { // CI ghi bản vừa build
    if (!(b.build > 0)) throw new Err(400, 'sai_dang', 'Thiếu số bản.')
    // Tệp chỉ được nằm trên chính máy chủ này, không trỏ ra ngoài
    for (const f of [b.main, b.test]) if (f && !/^\/apk\/[\w.-]+\.apk$/.test(f.url)) throw new Err(400, 'sai_dang', 'Địa chỉ tệp không đúng.')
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
    const q = Math.min(100, Math.max(1, b.percent | 0 || 100)); await save(env, { main_build: n, main_percent: q }); await did(`Phát hành bản ${r.name}${q < 100 ? ` cho ${q}% khách` : ''}`)
    return { ok: true, main_build: n, percent: q }
  }
  // --- Cài đặt ---
  if (path === 'cai-dat') {
    if (method === 'POST') {
      const o = { ...b }; for (const k of SECRET) if (o[k] === '••••') delete o[k]
      if (o.notice_title !== undefined || o.notice_text !== undefined) o.notice_id = now()
      const old = s; s = await save(env, o)
      const NAMES = { selling: 'bật bán hàng', trial_days: 'số ngày thử', free_ai: 'số trận Đá AI miễn phí', price_life: 'giá chính thức', price_early: 'giá mở bán', early_slots: 'số suất mở bán', week_on: 'gói 7 ngày', price_week: 'giá 7 ngày', moves: 'số lần chuyển máy', max_devices: 'số máy', bank_bin: 'ngân hàng', bank_no: 'số tài khoản', bank_owner: 'tên chủ tài khoản', sepay_key: 'khóa SePay', owner_email: 'mail báo tin', gmail_user: 'Gmail gửi', gmail_pass: 'mật khẩu ứng dụng', notice_title: 'thông báo', min_build: 'bản cũ nhất', testers: 'email dùng bản Test', google_client_id: 'mã Google' }
      const diff = Object.keys(NAMES).filter(k => old[k] !== s[k]); if (diff.length) await did('Đổi cài đặt: ' + diff.map(k => NAMES[k]).join(', '))
      // Đổi chỗ nhận tiền hay chỗ nhận mã là chuyện lớn: báo về mail đang dùng TRƯỚC khi đổi
      if (['bank_bin', 'bank_no', 'bank_owner', 'owner_email'].some(k => old[k] && diff.includes(k))) alarm(env, { ...s, owner_email: old.owner_email }, req, later, 'Vừa đổi ' + diff.map(k => NAMES[k]).join(', '), `Đổi ở: ${me?.name || ''}\nLúc: ${vnTime()}`)
      if (s.selling && missing(s, env).length) { s = await save(env, { selling: false }); throw new Err(409, 'thieu', missing(s, env).includes('bank') ? 'Điền tài khoản ngân hàng trước rồi mới bật bán.' : 'Điền mật khẩu ứng dụng Gmail trước, để khách đăng nhập được.') }
    }
    return { ...show(s), missing: missing(s, env) }
  }
  // --- Bảo mật ---
  if (path === 'bao-mat') return safety(env, s, me)
  if (path === 'bao-mat/ma' && method === 'POST') return changeKey(env, s, me, req, b, later)
  throw new Err(404, 'khong_co', 'Không có mục này.')
}
const gift = (to, life, days, origin) => {
  const what = `Bạn được tặng PadMap ${life ? 'trọn đời' : days + ' ngày'}, dùng miễn phí. PadMap giúp chơi eFootball, FC Mobile bằng tay cầm trên điện thoại Android.`, how = `1. Tải app ở ${origin}\n2. Mở PadMap, vào Cài đặt › Đăng nhập\n3. Dùng đúng email này: ${to}`
  return { to, subject: 'Bạn được tặng PadMap', text: what + '\n\n' + how, html: mailHtml('Bạn được tặng PadMap', p(what) + p(how)) }
}
export const view = r => ({ build: r.build, name: r.name, notes: r.notes, at: r.at, main: r.main ? JSON.parse(r.main) : null, test: r.test ? JSON.parse(r.test) : null })
