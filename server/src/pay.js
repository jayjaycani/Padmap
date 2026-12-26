// Mua: tạo đơn kèm mã VietQR, nhận báo tiền về từ SePay (hoặc chủ app xác nhận tay), mở khóa.
import { ABC, DAY, Err, now, rand, count, same } from './util.js'
import { all, one, run, account, isAnon, isFull, ownAccount, price } from './core.js'
import { missing } from './settings.js'
import { vietqr } from './vietqr.js'
import { sendMail, mailHtml, p } from './mail.js'

const vnd = n => String(n).replace(/\B(?=(\d{3})+$)/g, '.') + 'đ'
export const planName = x => x === 'life' ? 'Trọn đời' : x === 'week' ? '7 ngày' : x

export function orderView(s, o) {
  return { id: o.id, plan: o.plan, amount: o.amount, status: o.status, created: o.created,
    bank: s.bank_name, no: s.bank_no, owner: s.bank_owner, bin: s.bank_bin, content: o.id, auto: !!s.sepay_key,
    qr: vietqr({ bin: s.bank_bin, no: s.bank_no, amount: o.amount, content: o.id }) }
}
export async function buy(env, s, d, plan) {
  if (!s.selling || missing(s, env).includes('bank')) throw new Err(409, 'chua_ban', 'PadMap chưa mở bán.')
  const a = await account(env, d.account_id); if (!a || isAnon(a)) throw new Err(401, 'can_dang_nhap', 'Đăng nhập trước để giữ quyền dùng khi đổi máy.')
  if (a.plan === 'life') throw new Err(409, 'da_mua', 'Tài khoản này đã mua trọn đời rồi.')
  const pr = await price(env, s, true), amount = plan === 'life' ? pr.life : plan === 'week' ? pr.week : 0
  if (!amount) throw new Err(400, 'goi_sai', 'Gói này không còn bán.')
  const old = await one(env, "SELECT * FROM orders WHERE account_id=? AND plan=? AND amount=? AND status='pending' AND created>? ORDER BY created DESC", a.id, plan, amount, now() - DAY)
  if (old) return orderView(s, old)
  const id = 'PM' + rand(6, ABC)
  await run(env, "INSERT INTO orders(id,account_id,device_id,plan,amount,status,created) VALUES(?,?,?,?,?,'pending',?)", id, a.id, d.id, plan, amount, now())
  await count(env, 'tao_don')
  return orderView(s, await one(env, 'SELECT * FROM orders WHERE id=?', id))
}

export async function grant(env, aid, plan, days, source) {
  const a = await account(env, aid), t = now()
  if (plan === 'life') await run(env, "UPDATE accounts SET plan='life', until=NULL, paid_at=COALESCE(paid_at,?), source=? WHERE id=?", t, source, aid)
  else if (a.plan !== 'life') await run(env, "UPDATE accounts SET plan='days', until=?, paid_at=COALESCE(paid_at,?), source=? WHERE id=?", Math.max(t, isFull(a, t) ? a.until : 0) + days * DAY, t, source, aid)
}
/** Đánh dấu đã trả tiền. Gọi hai lần cũng chỉ tính một. */
export async function paid(env, s, id, how, tx, later) {
  const r = await run(env, "UPDATE orders SET status='paid', paid_at=?, how=?, tx=? WHERE id=? AND status!='paid'", now(), how, tx, id)
  if (!r.meta.changes) return false
  const o = await one(env, 'SELECT * FROM orders WHERE id=?', id), a = await account(env, o.account_id)
  await grant(env, o.account_id, o.plan === 'life' ? 'life' : 'days', 7, 'mua')
  await count(env, 'mua'); await count(env, 'tien', o.amount)
  await price(env, s, true)
  later(Promise.allSettled([
    sendMail(env, s, { to: s.owner_email, subject: `[PadMap] Có khách mua ${vnd(o.amount)}`, text: `${a.email} mua gói ${planName(o.plan)}, ${vnd(o.amount)}.\nĐơn ${o.id}, ${how === 'sepay' ? 'tiền về tự động' : 'bạn xác nhận tay'}.` }),
    sendMail(env, s, { to: a.email, subject: 'PadMap đã mở khóa', text: `Cảm ơn bạn đã mua PadMap.\n\nGói: ${planName(o.plan)}, ${vnd(o.amount)}\nMã đơn: ${o.id}\nTài khoản: ${a.email}\n\nĐổi máy thì cài PadMap rồi đăng nhập bằng email này là dùng tiếp. Cần giúp thì nhắn ngay trong app.`,
      html: mailHtml('Cảm ơn bạn đã mua PadMap', p(`Gói: ${planName(o.plan)}, ${vnd(o.amount)}\nMã đơn: ${o.id}\nTài khoản: ${a.email}`) + p('Đổi máy thì cài PadMap rồi đăng nhập bằng email này là dùng tiếp. Cần giúp thì nhắn ngay trong app.')) })]))
  return true
}

/** SePay báo có biến động số dư. */
export async function sepay(env, s, req, b, later) {
  const key = /^Apikey (.+)$/.exec(req.headers.get('authorization') || '')?.[1]
  if (!s.sepay_key || !await same(key, s.sepay_key)) throw new Err(401, 'sai_khoa', 'Sai khóa.')
  if (b.transferType !== 'in' || !b.id) return { success: true }
  const amount = Math.round(Number(b.transferAmount) || 0), text = `${b.code || ''} ${b.content || ''} ${b.description || ''}`.toUpperCase()
  const ids = [...new Set([...text.matchAll(/PM[2-9A-HJKMNP-Z]{6}/g), ...text.replace(/[^A-Z0-9]/g, '').matchAll(/PM[2-9A-HJKMNP-Z]{6}/g)].map(m => m[0]))]
  let o = null
  for (const id of ids) if ((o = await one(env, 'SELECT * FROM orders WHERE id=? AND account_id IS NOT NULL', id))) break
  const ins = await run(env, 'INSERT OR IGNORE INTO txs(id,at,amount,content,bank,order_id,raw) VALUES(?,?,?,?,?,?,?)', String(b.id), now(), amount, String(b.content || '').slice(0, 300), String(b.gateway || ''), o?.id ?? null, JSON.stringify(b).slice(0, 2000))
  if (!ins.meta.changes) return { success: true } // SePay gửi lại lần nữa
  if (o && o.status !== 'paid') {
    // Chuyển thiếu rồi chuyển bù: cộng dồn mọi lần tiền về của đơn này
    const sum = (await one(env, 'SELECT SUM(amount) n FROM txs WHERE order_id=?', o.id)).n
    if (sum >= o.amount) { await paid(env, s, o.id, 'sepay', String(b.id), later); return { success: true } }
    await run(env, "UPDATE orders SET status='short' WHERE id=?", o.id)
    later(sendMail(env, s, { to: s.owner_email, subject: `[PadMap] Đơn ${o.id} chuyển thiếu`, text: `Cần ${vnd(o.amount)}, mới nhận ${vnd(sum)}. Vào trang quản lý để xử lý.` }).catch(() => {}))
  } else if (!o) later(sendMail(env, s, { to: s.owner_email, subject: `[PadMap] Tiền về ${vnd(amount)} không rõ đơn`, text: `Nội dung: ${b.content}\nNếu là khách mua app, vào trang quản lý gắn vào đơn của họ.` }).catch(() => {}))
  return { success: true }
}

export async function redeem(env, d, code) {
  let a = await account(env, d.account_id)
  if (d.blocked || a?.blocked) throw new Err(403, 'bi_khoa', 'Máy này đang bị khóa. Nhắn cho PadMap để được giúp.')
  const c = String(code || '').toUpperCase().replace(/[^0-9A-Z]/g, ''), g = await one(env, 'SELECT * FROM gifts WHERE code=?', c)
  if (!g || g.off) throw new Err(404, 'ma_sai', 'Mã này không đúng.')
  if (await one(env, 'SELECT 1 x FROM gift_uses WHERE code=? AND (account_id=? OR device_id=?)', c, a?.id ?? -1, d.id)) throw new Err(409, 'ma_dung_roi', 'Bạn đã dùng mã này rồi.')
  if (a?.plan === 'life') throw new Err(409, 'da_mua', 'Bạn đã có bản trọn đời, khỏi cần mã.')
  const r = await run(env, 'UPDATE gifts SET used=used+1 WHERE code=? AND used<max AND off=0', c)
  if (!r.meta.changes) throw new Err(409, 'ma_het', 'Mã này đã hết lượt dùng.')
  // Chưa đăng nhập thì mã gắn vào máy này, sau thêm email lúc nào cũng được
  a ||= await ownAccount(env, d)
  await run(env, 'INSERT INTO gift_uses(code,account_id,at,device_id) VALUES(?,?,?,?)', c, a.id, now(), d.id)
  await grant(env, a.id, g.plan, g.days, 'ma:' + c); await count(env, 'dung_ma')
  return { plan: g.plan, days: g.days }
}
export { vnd, all }
