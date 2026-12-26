import test from 'node:test'
import assert from 'node:assert/strict'
import { start, readTicket, hash, wait } from './lib.mjs'

const eq = assert.equal, ok = assert.ok
const BANK = { bank_bin: '970422', bank_name: 'MB', bank_no: '0123456789', bank_owner: 'NGUYEN VAN A' }

test('chưa bật bán: ai cũng dùng đủ, vé ký đúng', async t => {
  const s = await start(); t.after(s.stop); const a = await new s.Phone('A', '1.1.1.1').install()
  const r = await a.start(); eq(r.plan, 'free'); ok(readTicket(r.ticket).e > r.now + 29 * 86400); ok(/^[0-9a-f]{16}$/.test(readTicket(r.ticket).h)); eq(r.price, undefined)
  eq((await s.call('/api/ping', { auth: 'Bearer m00000000000.' + 'x'.repeat(32) })).status, 401)
  eq((await s.call('/api/ql/tong-quan', { method: 'GET', auth: 'Bearer sai' })).status, 401)
  const no = await s.ql('cai-dat', { selling: true }); eq(no.status, 409); eq((await s.ql('cai-dat', null, 'GET')).selling, false)
})

test('dùng thử: gỡ cài lại, xóa sạch máy vẫn không được thử lại; máy lô chung số máy không bị oan', async t => {
  const s = await start(); t.after(s.stop); await s.ql('cai-dat', { ...BANK, selling: true })
  const a = await new s.Phone('A', '1.1.1.1').install()
  let r = await a.api('ping', {}); eq(r.plan, 'new'); eq(r.ticket, null); eq(r.trial.days, 3)
  r = await a.start(); eq(r.plan, 'trial'); ok(Math.abs(r.end - r.now - 3 * 86400) < 5); eq(readTicket(r.ticket).e, r.end)
  await s.dev('lui?ngay=2')
  // gỡ app cài lại: cùng mã Android
  const b = await new s.Phone('A', '1.1.1.1', { aid: a.aid, sn: a.sn }).install(); eq(b.id, a.id)
  r = await b.api('ping', {}); eq(r.plan, 'trial'); ok(r.end - r.now < 86400 + 5)
  eq((await a.api('ping', {})).status, 401, 'chìa cũ hết tác dụng sau khi cài lại')
  // khôi phục cài đặt gốc: mã Android đổi, số máy còn
  const c = await new s.Phone('A', '5.5.5.5', { sn: a.sn }).install(); r = await c.start(); eq(r.plan, 'trial'); ok(r.end - r.now < 86400 + 5)
  await s.dev('lui?ngay=2'); r = await c.start(); eq(r.plan, 'over'); eq(r.ticket, null)
  // cả lô máy rẻ chung một số máy: vài máy đầu bị nhầm, sau đó hệ thống biết mà bỏ qua số máy
  const same = hash('0000lô'); let plans = []
  for (let i = 0; i < 7; i++) { const p = await new s.Phone('Lô' + i, '7.7.7.' + i, { sn: same }).install(); if (i === 1) await s.dev('lui?ngay=9'); plans.push((await p.start()).plan) }
  eq(plans.at(-1), 'trial'); eq(plans.at(-2), 'trial')
  // chủ app cho thêm ngày
  await s.ql('may/' + c.id, { do: 'trial', days: 2 }); r = await c.api('ping', {}); eq(r.plan, 'trial'); ok(r.end - r.now > 86400)
})

test('đăng nhập bằng mã email, mã sai, mã hết lượt', async t => {
  const s = await start(); t.after(s.stop); await s.ql('cai-dat', { ...BANK, selling: true }); const a = await new s.Phone('A', '1.1.1.1').install()
  eq((await a.api('login/code', { email: 'sai' })).status, 400)
  await a.api('login/code', { email: 'Khach@Gmail.com ' }); const m = s.box.mails.at(-1); eq(m.to, '<khach@gmail.com>'); const code = /\d{6}/.exec(m.subject)[0]; ok(m.text.includes(code) && m.html.includes(code)); ok(/là mã đăng nhập PadMap/.test(m.subject))
  eq((await a.api('login', { email: 'khach@gmail.com', code: '000000' === code ? '111111' : '000000' })).error, 'ma_sai')
  const r = await a.api('login', { email: 'khach@gmail.com', code }); eq(r.account.email, 'khach@gmail.com'); eq(r.account.left, 5)
  eq((await a.api('login', { email: 'khach@gmail.com', code })).error, 'ma_het_han')
  for (let i = 0; i < 4; i++) await a.api('login/code', { email: 'khach@gmail.com' }); eq((await a.api('login/code', { email: 'khach@gmail.com' })).status, 429)
  await a.api('login/code', { email: 'b@b.vn' }); for (let i = 0; i < 6; i++) await a.api('login', { email: 'b@b.vn', code: '12' }); eq((await a.api('login', { email: 'b@b.vn', code: '12' })).error, 'ma_het_han')
})

test('một tài khoản một máy, 5 lần chuyển trong 30 ngày, cùng Wi-Fi không tính', async t => {
  const s = await start(); t.after(s.stop); await s.ql('cai-dat', { ...BANK, selling: true, max_devices: 2 })
  const a = await new s.Phone('Máy A', '1.1.1.1').install(), b = await new s.Phone('Máy B', '2.2.2.2').install()
  await a.login('x@y.vn'); await b.login('x@y.vn'); const id = (await s.ql('khach?q=x@y', null, 'GET')).list[0].id; await s.ql('khach/' + id, { do: 'life' })
  let r = await a.start(); eq(r.plan, 'full'); eq(r.seat, true); ok(r.ticket)
  await a.api('ping', { playing: true })
  r = await b.api('ping', {}); eq(r.plan, 'full'); eq(r.seat, false); eq(r.ticket, null)
  r = await b.start(); eq(r.error, 'may_khac'); eq(r.busy, true); eq(r.left, 5); eq(r.other, 'Máy A')
  r = await b.start(true); eq(r.seat, true); eq(r.account.left, 4)
  r = await a.api('ping', { playing: true }); eq(r.seat, false, 'máy cũ phải dừng')
  // đăng xuất rồi vào lại đúng máy đang chơi: không tính
  await b.api('logout'); r = await b.login('x@y.vn'); r = await b.start(); eq(r.seat, true); eq(r.account.left, 4)
  for (const p of [a, b, a, b]) eq((await p.start(true)).seat, true)
  r = await a.start(true); eq(r.error, 'het_luot'); ok(r.next > 0); eq((await b.start()).seat, true, 'máy đang giữ chỗ vẫn chơi bình thường')
  // hết lượt rồi thì bạn bè đăng nhập ké cũng không chơi được
  const c = await new s.Phone('Máy C', '3.3.3.3').install(); await c.login('x@y.vn'); eq((await c.start(true)).error, 'het_luot')
  eq((await a.api('ping', {})).account, undefined, 'quá 2 máy thì máy lâu không dùng bị đăng xuất'); eq((await b.api('ping', {})).seat, true)
  // sau 30 ngày lại có lượt; chủ app cũng trả lượt được
  await s.dev('chuyen?ngay=31'); eq((await c.start(true)).seat, true)
  await s.ql('khach/' + id, { do: 'moves' })
  // điện thoại và máy tính bảng cùng Wi-Fi nhà
  await s.dev('mang'); const nha = '8.8.8.8', d1 = await new s.Phone('Điện thoại', nha).install(), d2 = await new s.Phone('Máy tính bảng', nha).install()
  await d1.login('nha@y.vn'); await d2.login('nha@y.vn'); const n = (await s.ql('khach?q=nha@', null, 'GET')).list[0].id; await s.ql('khach/' + n, { do: 'life' })
  await d1.start(); d1.ip = '4.4.4.4'; for (let i = 0; i < 8; i++) r = await [d2, d1][i % 2].start(true); eq(r.seat, true); eq(r.account.left, 5)
})

test('mua: QR đúng chuẩn, SePay báo tiền, thiếu tiền, gửi trùng, xác nhận tay, hết suất giá mở bán', async t => {
  const s = await start(); t.after(s.stop); await s.ql('cai-dat', { ...BANK, selling: true, sepay_key: 'khoa-sepay', early_slots: 2, price_early: 49000, price_life: 99000 })
  const a = await new s.Phone('A', '1.1.1.1').install(); eq((await a.api('buy', { plan: 'life' })).status, 401); await a.login('mua@y.vn')
  let r = await a.api('ping', {}); eq(r.price.life, 49000); eq(r.price.left, 2)
  const o = await a.api('buy', { plan: 'life' }); eq(o.amount, 49000); eq(o.auto, true); ok(/^PM[2-9A-Z]{6}$/.test(o.id)); eq((await a.api('buy', { plan: 'life' })).id, o.id, 'bấm lại vẫn là đơn cũ')
  const crc = s => { let c = 0xFFFF; for (const x of s) { c ^= x.charCodeAt(0) << 8; for (let i = 0; i < 8; i++) c = c & 0x8000 ? (c << 1 ^ 0x1021) & 0xFFFF : c << 1 & 0xFFFF } return c.toString(16).toUpperCase().padStart(4, '0') }
  eq(crc('123456789'), '29B1'); eq(o.qr.slice(-4), crc(o.qr.slice(0, -4))); ok(o.qr.includes('0006970422' + '01100123456789') && o.qr.includes('540549000') && o.qr.includes('0808' + o.id))
  const pay = (id, amount, content, key = 'khoa-sepay') => s.call('/sepay', { auth: 'Apikey ' + key, body: { id, gateway: 'MB', transferType: 'in', transferAmount: amount, content, referenceCode: 'FT1' } })
  eq((await pay(1, 49000, o.id, 'sai')).status, 401)
  eq((await pay(2, 20000, `MBVCB.99.${o.id}.CT tu A`)).success, true); eq((await a.api('order', { id: o.id })).status, 'short')
  eq((await pay(2, 20000, o.id)).success, true); eq((await a.api('order', { id: o.id })).status, 'short', 'gửi trùng không cộng hai lần')
  await pay(3, 29000, 'chuyen bu ' + o.id.toLowerCase()); eq((await a.api('order', { id: o.id })).status, 'paid')
  r = await a.start(); eq(r.plan, 'full'); ok(r.ticket); eq((await a.api('buy', { plan: 'life' })).error, 'da_mua')
  ok(await wait(() => s.box.mails.some(m => m.to === '<mua@y.vn>' && m.subject === 'PadMap đã mở khóa') && s.box.mails.some(m => /Có khách mua 49\.000đ/.test(m.subject))))
  // ngân hàng chèn khoảng trắng vào mã
  const b = await new s.Phone('B', '2.2.2.2').install(); await b.login('b@y.vn'); const p = await b.api('buy', { plan: 'life' }); await pay(4, 49000, p.id.slice(0, 5) + ' ' + p.id.slice(5) + ' ck'); eq((await b.start()).plan, 'full')
  // hết 2 suất: về giá chính thức; chủ app xác nhận tay
  const c = await new s.Phone('C', '3.3.3.3').install(); await c.login('c@y.vn'); r = await c.api('ping', {}); eq(r.price.life, 99000); eq(r.price.left, 0)
  const q = await c.api('buy', { plan: 'life' }); await c.api('order', { id: q.id, told: true }); eq((await s.ql('tong-quan', null, 'GET')).wait, 1); await s.ql(`don/${q.id}/nhan`, {}); eq((await c.start()).plan, 'full')
  await s.ql(`don/${q.id}/hoan`, {}); eq((await c.start()).plan, 'trial')
  await pay(5, 10000, 'tra tien com'); eq((await s.ql('don', null, 'GET')).loose.length, 1)
  const g = await s.ql('tong-quan', null, 'GET'); eq(g.sold, 2); eq(g.vnd, 98000)
})

test('mã kích hoạt', async t => {
  const s = await start(); t.after(s.stop); await s.ql('cai-dat', { ...BANK, selling: true }); const a = await new s.Phone('A', '1.1.1.1').install()
  const { codes } = await s.ql('ma', { n: 2, plan: 'days', days: 7, max: 1 }); eq(codes.length, 2); await a.login('m@y.vn')
  let r = await a.api('redeem', { code: codes[0].toLowerCase().replace(/(.{4})/g, '$1-') }); eq(r.plan, 'full'); eq(r.gift.days, 7); ok(r.end > r.now + 6 * 86400)
  eq((await a.api('redeem', { code: codes[0] })).error, 'ma_dung_roi'); r = await a.api('redeem', { code: codes[1] }); ok(r.end > r.now + 13 * 86400, 'cộng dồn ngày')
  const b = await new s.Phone('B', '2.2.2.2').install(); await b.login('n@y.vn'); eq((await b.api('redeem', { code: codes[0] })).error, 'ma_het'); eq((await b.api('redeem', { code: 'BAYBA' })).error, 'ma_sai')
})

test('mã cho shop: nhập là chơi, không cần email; thêm email sau; đếm theo shop; không lách được', async t => {
  const s = await start(); t.after(s.stop); await s.ql('cai-dat', { ...BANK, selling: true }); const P = async (n, ip) => new s.Phone(n, ip).install()
  let r = await s.ql('ma', { shop: ' Đồ chơi  Tuấn ', n: 5, plan: 'days', days: 30 }); eq(r.codes.length, 5); eq(r.shop, 'Đồ chơi Tuấn'); ok(r.codes.every(c => /^DOCHOITU[2-9A-HJKMNP-Z]{6}$/.test(c))); const c = r.codes
  const a = await P('A', '1.1.1.1'); r = await a.api('redeem', { code: c[0].slice(0, 8).toLowerCase() + '-' + c[0].slice(8) }); eq(r.plan, 'full'); eq(r.account.anon, true); eq(r.account.email, ''); r = await a.start(); eq(r.seat, true); ok(readTicket(r.ticket).e > r.now)
  eq((await (await P('B', '2.2.2.2')).api('redeem', { code: c[0] })).error, 'ma_het', 'mỗi mã một người'); eq((await a.api('redeem', { code: c[0] })).error, 'ma_dung_roi')
  eq((await a.api('logout', {})).plan, 'full', 'chưa có email thì không đăng xuất được, khỏi mất quyền'); eq((await a.api('buy', { plan: 'life' })).error, 'can_dang_nhap')
  // cài lại app vẫn còn
  await a.install(); eq((await a.api('ping', {})).plan, 'full')
  // thêm email sau: quyền, tin nhắn đi theo, đổi máy đăng nhập là có
  await a.api('send', { text: 'chào shop' }); r = await a.login('a@y.vn'); eq(r.plan, 'full'); eq(r.account.email, 'a@y.vn'); eq(r.account.anon, false); ok(Math.abs(r.end - r.now - 30 * 86400) < 20); eq((await a.api('messages', {})).messages.length, 1); eq((await a.start()).seat, true)
  const a2 = await P('A2', '3.3.3.3'); eq((await a2.login('a@y.vn')).plan, 'full'); eq((await s.ql('khach?q=may:', null, 'GET')).list.length, 0, 'tài khoản tạm đã dọn')
  // email đã có sẵn ngày thì cộng dồn; mã dùng chung không xoay vòng được trên một máy
  await s.ql('khach/tang', { emails: 'd@y.vn', plan: 'days', days: 10 }); const d = await P('D', '4.4.4.4'); await d.api('redeem', { code: c[1] }); r = await d.login('d@y.vn'); ok(Math.abs(r.end - r.now - 40 * 86400) < 20)
  await s.ql('ma', { code: 'CHUNG', plan: 'days', days: 7, max: 50 }); const e = await P('E', '5.5.5.5'); await e.api('redeem', { code: 'CHUNG' }); await e.login('e@y.vn'); await e.api('logout', {}); eq((await e.api('redeem', { code: 'chung' })).error, 'ma_dung_roi')
  // email đã mua trọn đời thì vẫn trọn đời, và mã trọn đời dồn sang email mới
  await s.ql('khach/tang', { emails: 'v@y.vn', plan: 'life' }); const v = await P('V', '6.6.6.6'); await v.api('redeem', { code: c[2] }); eq((await v.login('v@y.vn')).account.plan, 'life')
  const l = (await s.ql('ma', { shop: 'đồ chơi tuấn', n: 1, plan: 'life' })); eq(l.shop, 'Đồ chơi Tuấn', 'gõ khác hoa thường vẫn là một shop'); const g = await P('G', '7.7.7.7'); await g.api('redeem', { code: l.codes[0] }); eq((await g.login('g@y.vn')).account.plan, 'life')
  // khách của shop tự mua
  const o = await a.api('buy', { plan: 'life' }); await s.ql(`don/${o.id}/nhan`, {}); r = await s.ql('ma', null, 'GET'); assert.deepEqual([r.shops.length, r.shops[0].n, r.shops[0].used, r.shops[0].con, r.shops[0].bought], [1, 6, 4, 2, 1]); eq(r.free.length, 2); eq(r.list.length, 1)
  eq((await s.ql('ma', { shop_off: 'Đồ chơi Tuấn' })).off, 2); eq((await (await P('H', '8.8.8.8')).api('redeem', { code: c[3] })).error, 'ma_sai'); eq((await a2.api('ping', {})).plan, 'full', 'tắt mã không đụng người đã dùng')
  // bị khóa thì không thoát được bằng email mới
  const x = await P('X', '1.2.3.4'); await s.ql('ma', { code: 'KHOA1', plan: 'days', days: 7, max: 1 }); await x.api('redeem', { code: 'KHOA1' }); const id = (await s.ql('khach?q=may:', null, 'GET')).list[0].id; await s.ql('khach/' + id, { do: 'block' }); eq((await x.login('x@y.vn')).error, 'bi_khoa')
})

test('nhắn tin: chưa đăng nhập, ảnh, chủ app trả lời, đăng nhập thì cuộc trò chuyện đi theo', async t => {
  const s = await start(); t.after(s.stop); const a = await new s.Phone('Redmi', '1.1.1.1').install()
  let r = await a.api('send', { text: 'Bấm chọc khe toàn ra sút', info: 'PadMap 0.80\nTay cầm: GameSir' }); ok(r.id)
  ok(await wait(() => s.box.mails.length === 1)); const m = s.box.mails[0]; ok(m.subject.includes('Bấm chọc khe') && m.text.includes('GameSir') && m.text.includes('/quan-ly/#tin/'))
  await a.api('send', { text: 'thêm nữa nè' }); await new Promise(r => setTimeout(r, 150)); eq(s.box.mails.length, 1, 'không dội mail')
  eq((await a.api('tin/anh', null, { raw: Buffer.from('không phải ảnh') })).error, 'anh_la')
  const img = Buffer.concat([Buffer.from([0xFF, 0xD8, 0xFF, 0xE0]), Buffer.alloc(200000, 7)]); r = await a.api('tin/anh', null, { raw: img }); ok(r.image)
  const back = await a.api('tin/anh/' + r.image, null, { method: 'GET' }); eq(back.type, 'image/jpeg'); eq(back.bytes.length, img.length); eq((await s.ql('anh/' + r.image, null, 'GET')).bytes.length, img.length)
  const b = await new s.Phone('Kẻ tò mò', '2.2.2.2').install(); eq((await b.api('tin/anh/' + r.image, null, { method: 'GET' })).status, 404)
  const { list } = await s.ql('tin', null, 'GET'); eq(list.length, 1); eq(list[0].todo, 1); eq((await s.ql('tin/' + list[0].id, null, 'GET')).messages.length, 3)
  await s.ql('tin/' + list[0].id, { text: 'Bạn dùng Đặt nút nhanh nhé' }); r = await a.api('ping', {}); eq(r.unread, 1); eq(r.reply.text, 'Bạn dùng Đặt nút nhanh nhé')
  r = await a.api('messages', {}); eq(r.messages.length, 4); eq(r.messages[3].mine, 0); await a.api('messages', { read: true }); eq((await a.api('ping', {})).unread, 0)
  await s.ql('cai-dat', { notice_title: 'eFootball vừa cập nhật', notice_text: 'Đặt lại nút một lần' }); r = await a.api('ping', {}); eq(r.notice.title, 'eFootball vừa cập nhật'); ok(r.notice.id > 1.7e9); await s.ql('cai-dat', { notice_title: '' }); eq((await a.api('ping', {})).notice, undefined)
  await a.login('k@y.vn'); eq((await a.api('messages', {})).messages.length, 4);
  await s.db.prepare('UPDATE devices SET seen=seen-3600').run(); await s.ql('tin/' + list[0].id, { text: 'Bản mới sửa rồi nhé' }); ok(await wait(() => s.box.mails.some(m => m.to === '<k@y.vn>' && m.subject === 'PadMap trả lời bạn' && m.text.includes('Bản mới sửa rồi nhé'))), 'khách không mở app thì có thêm mail'); await s.db.prepare("DELETE FROM messages WHERE text LIKE 'Bản mới%'").run(); await a.api('messages', { read: true }); await b.api('send', { text: 'máy thứ hai hỏi' }); await b.login('k@y.vn'); eq((await b.api('messages', {})).messages.length, 5); eq((await s.ql('tin', null, 'GET')).list.length, 1)
  await a.api('logout'); eq((await a.api('messages', {})).messages.length, 0, 'đăng xuất thì không còn thấy thư của tài khoản')
  for (let i = 0; i < 30; i++) r = await a.api('send', { text: 'spam' + i }); eq(r.status, 429)
})

test('phát hành: bản mới chỉ vào kênh thử, duyệt mới tới khách, mở dần, bắt cập nhật', async t => {
  const s = await start(); t.after(s.stop); const k = await new s.Phone('Khách', '1.1.1.1', { build: 175 }).install(), me = await new s.Phone('Chủ', '2.2.2.2', { channel: 'test', build: 175 }).install()
  await s.ql('ban', { build: 180, name: '0.80', notes: 'Mới', main: { url: '/apk/PadMap-180.apk', size: 9, sha: 'a' }, test: { url: '/apk/PadMap-Test-180.apk', size: 9, sha: 'b' } })
  eq((await k.api('ping', { build: 175 })).update, undefined); eq((await me.api('ping', { build: 175 })).update.url, '/apk/PadMap-Test-180.apk')
  eq((await s.call('/tai', { method: 'GET' })).status, 200)
  await s.ql('ban', { build: 150, name: '0.50', main: { url: '/apk/cu.apk', size: 1, sha: 'x' } }); await s.ql('ban/giu', { builds: [180] }); ok(!(await s.ql('ban', undefined, 'GET')).list.some(b => b.build === 150), 'bản cũ hết tệp thì bỏ khỏi danh sách')
  await s.ql('ban/180/phat-hanh', {}); let r = await k.api('ping', { build: 175 }); eq(r.update.build, 180); eq(r.update.must, false); eq((await k.api('ping', { build: 180 })).update, undefined)
  await s.ql('cai-dat', { min_build: 178 }); eq((await k.api('ping', { build: 175 })).update.must, true); eq((await s.call('/api/thong-tin', { method: 'GET' })).build.name, '0.80')
  await s.ql('ban', { build: 181, name: '0.81', main: { url: '/apk/x.apk', size: 1, sha: 'c' } }); await s.ql('ban/181/phat-hanh', { percent: 30 }); let n = 0
  for (let i = 0; i < 40; i++) { const p = await new s.Phone('P' + i, '6.6.6.' + i, { build: 180 }).install(); if ((await p.api('ping', { build: 180 })).update) n++ } ok(n > 3 && n < 24, 'khoảng 30%: ' + n)
})

test('vào trang quản lý: mã quản lý + mã qua mail, cookie, trang lạ, khóa của quy trình dựng app, đăng xuất, đổi mã', async t => {
  const s = await start({ QL_THU: '' }); t.after(s.stop); const PAGE = 'http://padmap.test', UA = { 'user-agent': 'Mozilla/5.0 (Linux; Android 10; K) Chrome/143.0 Mobile Safari/537.36', origin: PAGE }
  const web = (jar, ip = '20.0.0.1') => (path, body, method = body ? 'POST' : 'GET', headers = {}) => s.call('/api/ql/' + path, { method, body, jar, ip, headers: { ...UA, ...headers } })
  const vao = async (go, key) => { eq((await go('vao', { key })).need, 'code'); const code = (await s.call('/dev/ma?email=quan-ly', { method: 'GET' })).code; return go('vao', { key, code }) }
  const A = {}, a = web(A), B = {}, b = web(B, '20.0.0.2')
  eq((await a('tong-quan')).error, 'chua_vao'); eq((await a('vao', { key: 'doan-bua' })).error, 'sai_khoa')
  // khóa trong tay quy trình dựng app chỉ ghi được bản mới, không xem được khách, không phát hành được
  const ci = (path, body, method = body ? 'POST' : 'GET') => s.call('/api/ql/' + path, { method, body, auth: 'Bearer quan-ly-thu' })
  for (const [p, x] of [['tong-quan'], ['khach'], ['tin'], ['cai-dat'], ['cai-dat', { selling: true }], ['bao-mat'], ['ban/1/phat-hanh', {}], ['khach/tang', { emails: 'a@b.vn' }]]) eq((await ci(p, x)).status, 401, p)
  eq((await ci('ban', { build: 200, name: '1.0', main: { url: '/apk/PadMap-1.0.apk', size: 1, sha: 'a' } })).ok, true); eq((await ci('ban', { build: 201, name: '1.1', main: { url: 'https://noi-khac.com/x.apk', size: 1, sha: 'a' } })).status, 400)
  // đúng mã vẫn phải có mã 6 số
  let r = await a('vao', { key: 'quan-ly-thu' }); eq(r.need, 'code'); eq(r.to, 'pa•••@gmail.com'); eq(A.v, undefined); const m = s.box.mails.at(-1); ok(/^\d{6} là mã vào trang quản lý PadMap$/.test(m.subject))
  eq((await a('vao', { key: 'quan-ly-thu', code: 'abc' })).error, 'ma_sai'); eq((await a('vao', { key: 'sai', code: m.subject.slice(0, 6) })).error, 'sai_khoa')
  r = await a('vao', { key: 'quan-ly-thu', code: m.subject.slice(0, 6) }); eq(r.ok, true); ok(/HttpOnly/.test(A.set) && /SameSite=Strict/.test(A.set) && /Path=\/api\/ql/.test(A.set)); eq((await a('tong-quan')).status, 200)
  ok(!JSON.stringify((await s.db.prepare('SELECT * FROM admin_sessions').all()).results).includes(A.v), 'kho dữ liệu không giữ chìa thật'); ok(await wait(() => s.box.mails.some(x => x.subject === '[PadMap] Có máy mới vào trang quản lý' && x.text.includes('Chrome, điện thoại Android'))))
  // trang web khác mượn trình duyệt gửi lệnh
  eq((await a('cai-dat', { trial_days: 30 }, 'POST', { origin: 'https://trang-xau.com' })).status, 403); eq((await a('cai-dat', { trial_days: 30 }, 'POST', { origin: 'null' })).status, 403); eq((await a('cai-dat')).trial_days, 3)
  // máy thứ hai, xem danh sách, đuổi ra
  eq((await vao(b, 'quan-ly-thu')).ok, true); r = await a('bao-mat'); eq(r.sessions.length, 2); eq(r.sessions.filter(x => x.me).length, 1); ok(r.log.some(x => x.what.startsWith('Đăng nhập'))); eq(r.two, true)
  await a('ra', { others: true }); eq((await b('tong-quan')).status, 401); eq((await a('tong-quan')).status, 200)
  // đổi mã: mã cũ hết tác dụng, kể cả mã trong tệp khóa
  eq((await a('bao-mat/ma', { old: 'sai', key: 'mat-ma-moi-2027' })).error, 'sai_khoa'); eq((await a('bao-mat/ma', { old: 'quan-ly-thu', key: 'ngan' })).error, 'ngan'); eq((await a('bao-mat/ma', { old: 'quan-ly-thu', key: '123456789012' })).error, 'de_doan')
  eq((await a('bao-mat/ma', { old: 'quan-ly-thu', key: 'mat-ma-moi-2027' })).ok, true); eq((await b('vao', { key: 'quan-ly-thu' })).error, 'sai_khoa'); eq((await vao(b, 'mat-ma-moi-2027')).ok, true); eq((await ci('ban')).status, 200, 'quy trình dựng app vẫn chạy')
  // mật khẩu cất trong kho dữ liệu phải là bản đã mã hóa, gửi mail vẫn dùng được
  await a('cai-dat', { gmail_pass: 'abcd efgh ijkl mnop', sepay_key: 'khoa-that' }); const kho = JSON.stringify((await s.db.prepare('SELECT * FROM settings').all()).results); ok(!kho.includes('abcd') && !kho.includes('khoa-that')); r = await a('cai-dat'); eq(r.gmail_pass, '••••')
  await a('ra', {}); eq((await a('tong-quan')).status, 401); ok(/Max-Age=0/.test(A.set)); await vao(a, 'mat-ma-moi-2027'); eq(s.box.auth.at(-1), 'abcdefghijklmnop')
  // đổi chỗ nhận tiền thì báo về mail
  await a('cai-dat', { ...BANK }); ok(!s.box.mails.some(x => /Vừa đổi/.test(x.subject)), 'điền lần đầu thì không báo'); await a('cai-dat', { bank_no: '999', owner_email: 'khac@y.vn' }); ok(await wait(() => s.box.mails.some(x => /Vừa đổi số tài khoản, mail báo tin/.test(x.subject) && x.to === '<padmap.hotro@gmail.com>')))
  // đoán mò thì bị chặn
  const c = web({}, '66.6.6.6'); for (let i = 0; i < 15; i++) eq((await c('vao', { key: 'mò' + i })).status, 401); eq((await c('vao', { key: 'mat-ma-moi-2027' })).status, 429)
})

test('mail hỏng: chủ app không bị nhốt ngoài, nhưng còn máy đang đăng nhập thì không hạ mức an toàn', async t => {
  const s = await start({ QL_THU: '', SMTP: '127.0.0.1:1' }); t.after(s.stop); const A = {}, B = {}, go = (jar, ip) => (path, body) => s.call('/api/ql/' + path, { method: body ? 'POST' : 'GET', body, jar, ip })
  const r = await go(A, '1.1.1.1')('vao', { key: 'quan-ly-thu' }); eq(r.ok, true); eq((await go(A, '1.1.1.1')('tong-quan')).status, 200); eq((await go(B, '2.2.2.2')('vao', { key: 'quan-ly-thu' })).error, 'mail_loi'); ok((await go(A, '1.1.1.1')('bao-mat')).log.some(x => x.what.includes('không gửi được mã')))
})

test('tặng bạn bè bằng email, đổi email, xóa khách', async t => {
  const s = await start(); t.after(s.stop); await s.ql('cai-dat', { ...BANK, selling: true })
  let r = await s.ql('khach/tang', { emails: 'Ban1@gmail.com, ban2@gmail.com\nsai-mail ban1@gmail.com', plan: 'life', note: 'bạn cùng lớp', mail: true }); assert.deepEqual([r.done, r.had, r.bad], [['ban1@gmail.com', 'ban2@gmail.com'], [], ['sai-mail']])
  ok(await wait(() => s.box.mails.filter(m => m.subject === 'Bạn được tặng PadMap').length === 2)); ok(s.box.mails.find(m => m.to === '<ban1@gmail.com>').text.includes('ban1@gmail.com'))
  // bạn chưa từng cài app: cài, đăng nhập đúng email là chơi luôn
  const a = await new s.Phone('Máy bạn', '1.1.1.1').install(); eq((await a.api('ping', {})).plan, 'new'); r = await a.login('ban1@gmail.com'); eq(r.plan, 'full'); eq(r.account.plan, 'life'); r = await a.start(); eq(r.seat, true); ok(r.ticket)
  r = await s.ql('khach/tang', { emails: 'ban1@gmail.com', plan: 'days', days: 7 }); assert.deepEqual([r.done, r.had], [[], ['ban1@gmail.com']])
  await s.ql('khach/tang', { emails: 'thu@y.vn', plan: 'days', days: 30 }); await s.ql('khach/tang', { emails: 'thu@y.vn', plan: 'days', days: 30 }); const b = await new s.Phone('B', '2.2.2.2').install(); r = await b.login('thu@y.vn'); ok(Math.abs(r.end - r.now - 60 * 86400) < 10, 'tặng thêm thì cộng dồn')
  eq((await s.ql('khach/tang', { emails: ' ' })).status, 400); eq((await s.ql('khach/tang', { emails: Array.from({ length: 11 }, (_, i) => `x${i}@y.vn`).join(' ') })).status, 400)
  const list = async loai => (await s.ql('khach?loai=' + loai, null, 'GET')).list.map(x => x.email).sort(); assert.deepEqual(await list('tang'), ['ban1@gmail.com', 'ban2@gmail.com', 'thu@y.vn']); assert.deepEqual(await list('mua'), [])
  eq((await s.ql('tong-quan', null, 'GET')).sold, 0, 'tặng không tính là bán, không ăn vào suất giá mở bán')
  // khách mất email cũ
  const id = (await s.ql('khach?q=ban1', null, 'GET')).list[0].id; eq((await s.ql('khach/' + id, { do: 'email', email: 'thu@y.vn' })).status, 409); await s.ql('khach/' + id, { do: 'email', email: 'moi@y.vn' }); r = await a.api('ping', {}); eq(r.account.email, 'moi@y.vn'); eq(r.plan, 'full')
  // xóa hẳn
  await a.api('send', { text: 'chào' }); r = await s.ql('khach/' + id, { do: 'delete' }); eq(r.gone, true); eq((await s.ql('khach?q=moi', null, 'GET')).list.length, 0); r = await a.api('ping', {}); eq(r.account, undefined); eq((await s.ql('tin', null, 'GET')).list.length, 0)
  ok((await s.ql('bao-mat', null, 'GET')).log.some(x => x.what === 'Tặng trọn đời cho ban1@gmail.com, ban2@gmail.com'))
})
