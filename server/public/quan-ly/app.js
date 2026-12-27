const h = (t, p = {}, ...c) => { const e = document.createElement(t); for (const [k, v] of Object.entries(p || {})) if (k.startsWith('on')) e[k] = v; else if (k === 'class') e.className = v; else if (v === true) e.setAttribute(k, ''); else if (v !== false && v != null) e.setAttribute(k, v); for (const x of c.flat(9)) if (x != null && x !== false) e.append(x); return e }
const m = document.getElementById('m'), nav = document.getElementById('n'), vnd = n => (n || 0).toLocaleString('vi-VN') + 'đ'
const store = { get: k => { try { return localStorage.getItem(k) } catch { return null } }, set: (k, v) => { try { v == null ? localStorage.removeItem(k) : localStorage.setItem(k, v) } catch {} } }
store.set('ma', null) // bản đầu cất mã ở đây, giờ trình duyệt giữ chìa trong cookie mà trang không đọc được
let sum = null, view = 0, install = null
const ago = t => { const d = Date.now() / 1000 - t; return d < 60 ? 'vừa xong' : d < 3600 ? (d / 60 | 0) + ' phút trước' : d < 86400 ? (d / 3600 | 0) + ' giờ trước' : d < 604800 ? (d / 86400 | 0) + ' ngày trước' : new Date(t * 1000).toLocaleDateString('vi-VN') }
const date = t => new Date(t * 1000).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' })
const say = t => { const b = document.getElementById('bao'); b.textContent = t; b.className = 'hien'; clearTimeout(say.t); say.t = setTimeout(() => b.className = '', 2600) }
async function call(path, body, raw) {
  const r = await fetch('/api/ql/' + path, { method: body ? 'POST' : 'GET', headers: { 'content-type': 'application/json' }, body: body && JSON.stringify(body) })
  if (raw && r.ok) return r.blob(); const j = await r.json().catch(() => ({}))
  if (r.status === 401 && path !== 'vao') { sum = null; view++; login(); throw new Error('chua_vao') }
  if (!r.ok) { say(j.message || 'Có lỗi, thử lại nhé'); throw new Error(j.message) } return j
}
const busy = (b, f) => async () => { b.disabled = true; try { await f() } catch (e) { console.warn(e.message) } finally { b.disabled = false } }
const btn = (t, f, c = '') => { const b = h('button', { class: 'b ' + c, type: 'button' }, t); b.onclick = busy(b, f); return b }
const plan = a => a.plan === 'life' ? h('span', { class: 'nh x' }, 'Trọn đời') : a.plan === 'days' && a.until > Date.now() / 1000 ? h('span', { class: 'nh x' }, 'Tới ' + new Date(a.until * 1000).toLocaleDateString('vi-VN')) : null
// Khách nhập mã mà chưa thêm email
const ten = e => e?.startsWith('may:') ? 'Khách dùng mã' : e
const IC = { tong: 'M4 13h6V4H4v9Zm0 7h6v-5H4v5Zm10 0h6v-9h-6v9Zm0-16v5h6V4h-6Z', tin: 'M4 5h16v11H9l-5 4V5Z', don: 'M6 3h12v18l-3-2-3 2-3-2-3 2V3Zm3 5h6M9 12h6', khach: 'M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm-8 10c0-4 4-6 8-6s8 2 8 6', them: 'M5 7h14M5 12h14M5 17h14' }
const TABS = [['tong', 'Tổng quan'], ['tin', 'Tin nhắn', 'todo'], ['don', 'Đơn hàng', 'wait'], ['khach', 'Khách'], ['them', 'Thêm']]
function bar(cur) { nav.hidden = false; nav.replaceChildren(...TABS.map(([k, t, n]) => { const b = h('button', { type: 'button', 'aria-current': k === cur ? 'page' : null, onclick: () => location.hash = k }); b.innerHTML = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"><path d="${IC[k]}"/></svg>`; b.append(t); if (n && sum?.[n]) b.append(h('i', {}, sum[n])); return b })) }
const refresh = async () => { sum = await call('tong-quan'); return sum }

// Vào: mã quản lý, rồi mã 6 số gửi về mail (khi đã điền mail)
function login() {
  if (document.getElementById('vao')) return
  nav.hidden = true; let key = ''
  const box = (title, text, input, go1, label, ...more) => { const b = h('button', { class: 'b c' }, label), f = h('form', { id: 'vao', onsubmit: async e => { e.preventDefault(); b.disabled = true; try { await go1(input.value.trim()) } catch {} finally { b.disabled = false } } }, h('h1', {}, title), h('p', {}, text), h('input', { class: 'an', type: 'text', name: 'username', autocomplete: 'username', value: 'chu-padmap', tabindex: -1, 'aria-hidden': 'true' }), input, h('div', { class: 'day' }, b, more)); m.replaceChildren(h('img', { src: 'icon-192.png', alt: '', width: 76, height: 76, style: 'display:block;margin:18px 0 16px' }), f); input.focus() }
  const inside = () => { sum = null; m.replaceChildren(); go() }
  const first = () => box('Quản lý PadMap', 'Dán Khóa 2 trong tệp KHOA-PADMAP, hoặc mã bạn tự đặt.', h('input', { type: 'password', name: 'password', autocomplete: 'current-password', placeholder: 'Mã quản lý', 'aria-label': 'Mã quản lý' }), async v => { key = v; const r = await call('vao', { key }); r.need ? second(r.to) : inside() }, 'Vào')
  const second = to => box('Mã 6 số', `Vừa gửi về ${to}. Không thấy thì xem trong mục Thư rác.`, h('input', { class: 'ma6', inputmode: 'numeric', autocomplete: 'one-time-code', maxlength: 6, 'aria-label': 'Mã 6 số' }), async v => { await call('vao', { key, code: v }); inside() }, 'Xong', h('button', { class: 'b', type: 'button', onclick: first }, 'Làm lại'))
  first()
}

const PAGES = {
  async tong() {
    const s = await refresh(), d = s.days, today = d.at(-1), max = Math.max(1, ...d.map(x => Math.max(x.dung_thu || 0, x.mua || 0)))
    const need = [], g = () => location.hash = 'cai'
    if (s.missing.includes('bank')) need.push('tài khoản ngân hàng'); if (s.missing.includes('login')) need.push('mật khẩu ứng dụng Gmail')
    return [h('h1', {}, 'Tổng quan'),
      install && h('div', { class: 'nhac' }, h('b', {}, 'Để trang này ra màn hình chính'), h('p', {}, 'Từ sau mở như một app, khỏi gõ địa chỉ.'), h('div', { class: 'day' }, btn('Thêm ra màn hình chính', async () => { const e = install; install = null; e.prompt(); await e.userChoice; go() }, 'c n'))),
      !s.selling && h('div', { class: 'nhac' }, h('b', {}, 'Chưa bật bán, ai cũng dùng miễn phí'), h('p', {}, need.length ? 'Còn thiếu: ' + need.join(' và ') + '.' : 'Đã đủ thông tin. Bật bán ở Thêm › Cài đặt.'), h('div', { class: 'day' }, btn('Mở cài đặt', g, 'c n'))),
      !s.main_build && h('div', { class: 'nhac' }, h('b', {}, 'Chưa phát hành bản nào cho khách'), h('p', {}, 'Vào Thêm › Phát hành để chọn bản.')),
      h('h2', {}, 'Hôm nay'), h('div', { class: 'so' }, [['Cài mới', today.cai_dat], ['Bắt đầu dùng thử', today.dung_thu], ['Mua', today.mua], ['Tiền về', vnd(today.tien)]].map(([t, n]) => h('div', {}, h('b', {}, n || 0), h('span', {}, t)))),
      h('h2', {}, '14 ngày qua'), h('div', { class: 'nhom', style: 'padding:16px' }, h('span', { class: 't2' }, 'Cột xám: bắt đầu dùng thử. Cột cam: mua.'), h('div', { class: 'cot' }, d.map(x => h('div', { title: `${x.day}: ${x.dung_thu || 0} dùng thử, ${x.mua || 0} mua` }, h('i', { style: `height:${(x.dung_thu || 0) / max * 70}%` }), h('i', { class: 'm', style: `height:${(x.mua || 0) / max * 28}%` })))), h('div', { class: 'hang t2' }, h('span', {}, d[0].day.slice(5).split('-').reverse().join('/')), h('span', {}, 'hôm nay'))),
      h('h2', {}, 'Từ đầu tới giờ'), h('div', { class: 'so' }, [['Máy đã cài', s.devices], ['Dùng trong 7 ngày', s.week], ['Đang chơi lúc này', s.live], ['Đã mua', s.sold], ['Tổng tiền', vnd(s.vnd)], ['Thử rồi mua', s.trials ? (s.sold / s.trials * 100).toFixed(1).replace('.', ',') + '%' : '0%']].map(([t, n]) => h('div', {}, h('b', {}, n || 0), h('span', {}, t))))]
  },
  async tin(id) {
    if (id) return chat(id)
    const { list } = await call('tin')
    return [h('h1', {}, 'Tin nhắn'), list.length ? h('div', { class: 'nhom' }, list.map(t => h('button', { class: 'dong', onclick: () => location.hash = 'tin/' + t.id }, h('div', {}, h('div', { class: 't1' }, (t.email?.startsWith('may:') ? t.model : t.email) || t.model || 'Khách'), h('div', { class: 't2' }, (t.last_mine ? '' : 'Bạn: ') + t.last_text)), h('div', { style: 'text-align:right' }, t.todo ? h('span', { class: 'nh c' }, 'Chờ bạn') : plan(t), h('div', { class: 't2' }, ago(t.last_at)))))) : h('p', { class: 't2' }, 'Chưa có ai nhắn. Khách nhắn từ app thì hiện ở đây.')]
  },
  async don() {
    const { list, loose } = await call('don'), ST = { pending: ['Chờ chuyển', ''], short: ['Chuyển thiếu', 'd'], paid: ['Đã trả', 'x'], cancelled: ['Đã hủy', ''], refunded: ['Đã hoàn', 'd'] }
    const act = async (o, a, q, body = {}) => { if (q && !confirm(q)) return; await call(`don/${o.id}/${a}`, body); say('Xong'); await refresh(); go() }
    return [h('h1', {}, 'Đơn hàng'), list.length ? h('div', { class: 'nhom' }, list.map(o => h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 'hang' }, h('div', { class: 't1' }, `${vnd(o.amount)}, ${o.plan === 'life' ? 'trọn đời' : '7 ngày'}`), h('span', { class: 'nh ' + (o.status === 'pending' && o.told ? 'c' : ST[o.status][1]) }, o.status === 'pending' && o.told ? 'Báo đã chuyển' : ST[o.status][0])), h('div', { class: 't2' }, o.email || 'Khách đã xóa'), h('div', { class: 't2' }, `${o.id}, ${date(o.created)}${o.how === 'sepay' ? ', tiền về tự động' : o.how === 'tay' ? ', xác nhận tay' : ''}`),
      h('div', { class: 'day' }, (o.status === 'pending' || o.status === 'short') && [btn('Đã nhận tiền', () => act(o, 'nhan', `Xác nhận đã nhận ${vnd(o.amount)} với nội dung ${o.id}?`), 'c n'), btn('Hủy', () => act(o, 'huy', 'Hủy đơn này?'), 'n')], o.status === 'paid' && btn('Hoàn tiền', () => act(o, 'hoan', 'Đánh dấu hoàn tiền và khóa lại bản quyền? Bạn phải tự chuyển khoản trả khách.'), 'n d')))))) : h('p', { class: 't2' }, 'Chưa có đơn nào.'),
      loose.length > 0 && [h('h2', {}, 'Tiền về không rõ đơn'), h('div', { class: 'nhom' }, loose.map(x => h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, vnd(x.amount)), h('div', { class: 't2' }, x.content), h('div', { class: 't2' }, date(x.at))), btn('Gắn đơn', async () => { const id = (prompt('Mã đơn, dạng PMxxxxxx') || '').trim().toUpperCase(); if (id) { await call(`don/${id}/nhan`, { tx: x.id }); say('Đã mở khóa cho khách'); go() } }, 'n'))))]]
  },
  async khach(id) {
    if (id) return guest(id)
    const box = h('div', { class: 'nhom' }), q = h('input', { type: 'search', placeholder: 'Tìm theo email', 'aria-label': 'Tìm khách' }), tabs = h('div', { class: 'loc' })
    const find = async () => {
      tabs.replaceChildren(...[['', 'Tất cả'], ['mua', 'Đã mua'], ['tang', 'Được tặng'], ['chua', 'Chưa mua'], ['khoa', 'Đang khóa']].map(([k, t]) => h('button', { type: 'button', 'aria-pressed': String(kind === k), onclick: () => { kind = k; find() } }, t)))
      const { list } = await call(`khach?loai=${kind}&q=${encodeURIComponent(q.value)}`)
      box.replaceChildren(...list.map(a => h('button', { class: 'dong', onclick: () => location.hash = 'khach/' + a.id }, h('div', {}, h('div', { class: 't1' }, ten(a.email)), h('div', { class: 't2' }, (a.shop ? 'Mã của ' + a.shop + ', ' : '') + (a.seen ? (a.shop ? 'dùng ' : 'Dùng ') + ago(a.seen) : 'Chưa đăng nhập lần nào') + (a.note ? ', ' + a.note : ''))), a.blocked ? h('span', { class: 'nh d' }, 'Đang khóa') : plan(a) || h('span', { class: 'nh' }, 'Chưa mua'))))
      if (!list.length) box.append(h('div', { class: 'dong t2' }, q.value || kind ? 'Không có ai ở mục này.' : 'Chưa có khách nào đăng nhập.'))
    }
    let t; q.oninput = () => { clearTimeout(t); t = setTimeout(find, 300) }; await find(); return [h('div', { class: 'hang' }, h('h1', { style: 'margin:4px 0' }, 'Khách'), h('button', { class: 'b c n', type: 'button', onclick: () => location.hash = 'tang' }, 'Tặng bạn bè')), h('div', { style: 'height:14px' }), q, tabs, box]
  },
  async tang() {
    const who = h('textarea', { rows: 3, placeholder: 'ban1@gmail.com, ban2@gmail.com', autocapitalize: 'none', autocomplete: 'off', spellcheck: 'false' }), kindOf = h('select', {}, [['life', 'Trọn đời'], ['365', '1 năm'], ['30', '30 ngày'], ['7', '7 ngày']].map(([v, t]) => h('option', { value: v }, t))), note = h('input', { placeholder: 'Vd: bạn cùng lớp' }), mail = h('input', { type: 'checkbox' }), out = h('div'); mail.checked = true
    return [back('khach'), h('h1', {}, 'Tặng bạn bè'), h('p', { class: 't2', style: 'white-space:normal' }, 'Gõ email của họ. Họ cài PadMap, vào Cài đặt › Đăng nhập, dùng đúng email đó là chơi miễn phí. Chưa cài app cũng tặng trước được.'),
      h('div', { class: 'nhom', style: 'padding:4px 16px 18px' }, h('label', {}, 'Email', h('small', {}, 'Nhiều người thì cách nhau bằng dấu phẩy hoặc xuống dòng'), who), h('label', {}, 'Tặng', kindOf), h('label', {}, 'Ghi chú, chỉ bạn thấy', note), h('label', { class: 'hang' }, 'Gửi mail báo cho họ', mail),
        h('div', { class: 'day' }, btn('Tặng', async () => {
          const all = [...new Set(who.value.split(/[\s,;]+/).filter(Boolean))], life = kindOf.value === 'life', sum1 = { done: [], had: [], bad: [] }; if (!all.length) return say('Gõ ít nhất một email')
          for (let i = 0; i < all.length; i += 10) { const r = await call('khach/tang', { emails: all.slice(i, i + 10).join(' '), plan: life ? 'life' : 'days', days: life ? 0 : +kindOf.value, note: note.value, mail: mail.checked }); for (const k in sum1) sum1[k].push(...r[k]) }
          out.replaceChildren(h('div', { class: 'nhac', style: 'margin:14px 0 0' }, sum1.done.length > 0 && h('b', {}, `Đã tặng ${sum1.done.length} người`), sum1.done.length > 0 && h('p', {}, sum1.done.join(', ')), sum1.had.length > 0 && h('p', {}, 'Có sẵn bản trọn đời rồi: ' + sum1.had.join(', ')), sum1.bad.length > 0 && h('p', {}, 'Email gõ chưa đúng: ' + sum1.bad.join(', ')))); who.value = sum1.bad.join('\n')
        }, 'c')), out)]
  },
  them: async () => [h('h1', {}, 'Thêm'), h('div', { class: 'nhom' }, [['ban', 'Phát hành', 'Chọn bản khách nhận được'], ['ma', 'Mã kích hoạt', 'Mã đưa cho shop, mã tặng, xem shop nào kéo được khách'], ['cai', 'Cài đặt', 'Giá, dùng thử, ngân hàng, mail, thông báo'], ['baomat', 'Bảo mật', 'Máy đang đăng nhập, đổi mã, nhật ký']].map(([k, a, b]) => h('button', { class: 'dong', onclick: () => location.hash = k }, h('div', {}, h('div', { class: 't1' }, a), h('div', { class: 't2' }, b))))), h('div', { class: 'day' }, btn('Đăng xuất máy này', async () => { await call('ra', {}); login() }, 'n'))],
  async baomat() {
    const r = await call('bao-mat'), old = h('input', { type: 'password', autocomplete: 'current-password' }), neu = h('input', { type: 'password', autocomplete: 'new-password' }), again = h('input', { type: 'password', autocomplete: 'new-password' })
    return [back('them'), h('h1', {}, 'Bảo mật'),
      r.two ? h('p', { class: 't2', style: 'white-space:normal' }, `Máy mới muốn vào phải có mã quản lý và mã 6 số gửi về ${r.to}. Có máy mới vào là bạn nhận mail báo.`)
        : h('div', { class: 'nhac' }, h('b', {}, 'Chưa có lớp khóa thứ hai'), h('p', {}, 'Điền mật khẩu ứng dụng Gmail thì máy mới muốn vào sẽ cần thêm mã 6 số gửi về mail.'), h('div', { class: 'day' }, btn('Mở cài đặt', async () => location.hash = 'cai', 'c n'))),
      h('h2', {}, 'Máy đang đăng nhập'), h('div', { class: 'nhom' }, r.sessions.map(x => h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, x.name), h('div', { class: 't2' }, [x.place, 'dùng ' + ago(x.seen), 'vào từ ' + date(x.created)].filter(Boolean).join(', '))), x.me ? h('span', { class: 'nh x' }, 'Máy này') : btn('Đăng xuất', async () => { await call('ra', { id: x.id }); say('Đã đăng xuất máy đó'); go() }, 'n')))),
      r.sessions.length > 1 && h('div', { class: 'day' }, btn('Đăng xuất mọi máy khác', async () => { await call('ra', { others: true }); say('Chỉ còn máy này'); go() }, 'n d')),
      h('h2', {}, 'Đổi mã quản lý'), h('div', { class: 'nhom', style: 'padding:2px 16px 18px' }, h('label', {}, 'Mã đang dùng', old), h('label', {}, 'Mã mới', h('small', {}, 'Ít nhất 12 ký tự. Đổi xong thì mã cũ hết tác dụng, kể cả mã trong tệp KHOA-PADMAP.'), neu), h('label', {}, 'Gõ lại mã mới', again), h('div', { class: 'day' }, btn('Đổi mã', async () => { if (neu.value.trim() !== again.value.trim()) return say('Hai lần gõ chưa giống nhau'); await call('bao-mat/ma', { old: old.value.trim(), key: neu.value.trim() }); say('Đã đổi mã. Nhớ cất mã mới.'); go() }, 'c'))),
      h('h2', {}, 'Nhật ký'), h('div', { class: 'nhom' }, r.log.length ? r.log.map(x => h('div', { class: 'dong wrap' }, h('div', {}, h('div', { style: 'overflow-wrap:anywhere' }, x.what), h('div', { class: 't2' }, date(x.at) + (x.who ? ', ' + x.who : ''))))) : h('div', { class: 'dong t2' }, 'Chưa có gì.'))]
  },
  async ban() {
    const r = await call('ban')
    return [back('them'), h('h1', {}, 'Phát hành'), h('p', { class: 't2', style: 'white-space:normal' }, 'Bản mới vào PadMap Test trước. Bạn thử thấy ổn rồi bấm Phát hành thì khách mới nhận được.'),
      h('div', { class: 'nhom' }, r.list.length ? r.list.map(b => h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, 'Bản ' + b.name), h('div', { class: 't2' }, date(b.at)), b.notes && h('div', { class: 't2' }, b.notes),
        b.build !== r.main_build && b.main && h('div', { class: 'day' }, btn(b.build < r.main_build ? 'Quay về bản này' : 'Phát hành cho khách', async () => { if (confirm(`Cho mọi khách nhận bản ${b.name}?`)) { await call(`ban/${b.build}/phat-hanh`, { percent: 100 }); say('Khách sẽ nhận bản ' + b.name); go() } }, b.build > r.main_build ? 'c n' : 'n'), b.build > r.main_build && btn('Thử 10% khách trước', async () => { await call(`ban/${b.build}/phat-hanh`, { percent: 10 }); say('Đang mở cho 10% khách'); go() }, 'n')),
        b.build === r.main_build && r.main_percent < 100 && h('div', { class: 'day' }, btn('Mở cho tất cả', async () => { await call(`ban/${b.build}/phat-hanh`, { percent: 100 }); go() }, 'c n'))),
        b.build === r.main_build ? h('span', { class: 'nh x' }, r.main_percent < 100 ? r.main_percent + '% khách' : 'Khách đang dùng') : !b.main && h('span', { class: 'nh' }, 'Chỉ bản Test'))) : h('div', { class: 'dong t2' }, 'Chưa có bản nào được đưa lên.'))]
  },
  async ma() {
    const { list, shops, free } = await call('ma'), box = (...c) => h('div', { class: 'nhom', style: 'padding:4px 16px 18px' }, c)
    const kinds = () => h('select', {}, h('option', { value: 'life' }, 'Trọn đời'), h('option', { value: '30' }, '30 ngày'), h('option', { value: '7' }, '7 ngày')), term = k => k === 'life' ? { plan: 'life', days: 0 } : { plan: 'days', days: +k }
    const fmt = (c, shop) => shop ? c.slice(0, -6) + '-' + c.slice(-6) : c.length === 12 ? c.replace(/(.{4})(?=.)/g, '$1-') : c, name = g => g.plan === 'life' ? 'trọn đời' : g.days + ' ngày'
    // Lời nhắn chép một phát gửi cho shop
    const letter = l => { const by = {}; for (const g of l) (by[name(g)] ||= []).push(fmt(g.code, true)); return Object.entries(by).map(([k, c]) => `${c.length} mã PadMap ${k}, mỗi mã dùng cho 1 người:\n${c.join('\n')}`).join('\n\n') + `\n\nCách dùng: tải PadMap ở ${location.origin}, mở app, vào Cài đặt › Nhập mã. Không cần đăng nhập.` }
    const show = (out, t) => out.replaceChildren(h('div', { class: 'nhac', style: 'margin:14px 0 0' }, h('pre', { style: 'white-space:pre-wrap' }, t), h('div', { class: 'day' }, btn('Chép', async () => { await navigator.clipboard.writeText(t); say('Đã chép') }, 'c n'), navigator.share && btn('Gửi cho shop', async () => { await navigator.share({ text: t }) }, 'n'))))
    const shop = h('input', { placeholder: 'Vd: Tay cầm Tuấn', maxlength: 60 }), sn = h('input', { type: 'number', inputmode: 'numeric', value: 5, min: 1, max: 200 }), sk = kinds(), so = h('div')
    const n = h('input', { type: 'number', value: 1, min: 1, max: 200 }), k = kinds(), max = h('input', { type: 'number', value: 1, min: 1 }), code = h('input', { placeholder: 'Để trống thì tự sinh' }), note = h('input', { placeholder: 'Vd: tặng kênh Nigado' }), out = h('div')
    return [back('them'), h('h1', {}, 'Mã kích hoạt'),
      h('h2', {}, 'Mã cho shop'), box(h('label', {}, 'Tên shop', shop), h('label', {}, 'Số mã', h('small', {}, 'Mỗi mã dùng cho một người'), sn), h('label', {}, 'Dùng được bao lâu', sk),
        h('div', { class: 'day' }, btn('Tạo mã cho shop', async () => { if (!shop.value.trim()) { say('Gõ tên shop trước đã'); shop.focus(); return } const t = term(sk.value), r = await call('ma', { shop: shop.value, n: +sn.value, ...t }); show(so, letter(r.codes.map(code => ({ code, ...t })))) }, 'c')), so),
      shops.length > 0 && [h('h2', {}, 'Các shop'), h('div', { class: 'nhom' }, shops.map(x => { const mine = free.filter(g => g.shop === x.shop), o = h('div'); return h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, x.shop), h('div', { class: 't2' }, `Đã dùng ${x.used}/${x.n} mã, ${x.bought} người sau đó mua thật`),
        h('div', { class: 'day' }, mine.length > 0 && btn(`Xem ${mine.length} mã còn lại`, async () => show(o, letter(mine)), 'n'), btn('Thêm mã', async () => { shop.value = x.shop; so.replaceChildren(); scrollTo({ top: 0, behavior: 'smooth' }); sn.focus({ preventScroll: true }) }, 'n'), mine.length > 0 && btn('Tắt mã còn lại', async () => { if (confirm(`Tắt ${mine.length} mã chưa dùng của ${x.shop}? Người đã nhập mã rồi vẫn dùng bình thường.`)) { await call('ma', { shop_off: x.shop }); go() } }, 'n d')), o)) }))],
      h('h2', {}, 'Mã khác'), box(h('label', {}, 'Loại', k), h('label', {}, 'Số mã', n), h('label', {}, 'Mỗi mã dùng được mấy người', max), h('label', {}, 'Mã tự đặt', h('small', {}, 'Chữ và số, vd PADMAP2027'), code), h('label', {}, 'Ghi chú', note),
        h('div', { class: 'day' }, btn('Tạo mã', async () => { const r = await call('ma', { n: +n.value, ...term(k.value), max: +max.value, code: code.value, note: note.value }); show(out, r.codes.map(c => fmt(c)).join('\n')) }, 'c')), out),
      list.length > 0 && [h('h2', {}, 'Đã tạo'), h('div', { class: 'nhom' }, list.map(g => h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, fmt(g.code)), h('div', { class: 't2' }, `${g.plan === 'life' ? 'Trọn đời' : g.days + ' ngày'}, đã dùng ${g.used}/${g.max}${g.note ? ', ' + g.note : ''}`)), g.off ? h('span', { class: 'nh' }, 'Đã tắt') : g.used < g.max && btn('Tắt', async () => { await call('ma', { off: g.code }); go() }, 'n'))))]]
  },
  async cai() {
    const s = await call('cai-dat'), f = {}
    const inp = (k, t, note, p = {}) => { const i = f[k] = h(p.area ? 'textarea' : 'input', { type: typeof s[k] === 'number' ? 'number' : 'text', inputmode: typeof s[k] === 'number' ? 'numeric' : null, rows: 3, ...p }); i.value = s[k]; return h('label', {}, t, note && h('small', {}, note), i) }
    const chk = (k, t) => { const i = f[k] = h('input', { type: 'checkbox' }); i.checked = s[k]; return h('label', { class: 'hang' }, t, i) }
    const saveB = keys => btn('Lưu', async () => { const o = {}; for (const k of keys) o[k] = f[k].type === 'checkbox' ? f[k].checked : typeof s[k] === 'number' ? Number(f[k].value) : f[k].value; await call('cai-dat', o); say('Đã lưu'); go() }, 'c')
    const group = (t, keys, ...c) => [h('h2', {}, t), h('div', { class: 'nhom', style: 'padding:2px 16px 18px' }, c, h('div', { class: 'day' }, saveB(keys)))]
    const banks = [['970422', 'MB Bank'], ['970436', 'Vietcombank'], ['970407', 'Techcombank'], ['970418', 'BIDV'], ['970415', 'VietinBank'], ['970405', 'Agribank'], ['970416', 'ACB'], ['970432', 'VPBank'], ['970423', 'TPBank'], ['970403', 'Sacombank'], ['970441', 'VIB'], ['970443', 'SHB'], ['970437', 'HDBank'], ['970448', 'OCB'], ['970426', 'MSB'], ['970431', 'Eximbank'], ['970440', 'SeABank'], ['970449', 'LPBank'], ['546034', 'Cake'], ['963388', 'Timo']]
    f.bank_name = { value: s.bank_name }; const bk = f.bank_bin = h('select', {}, h('option', { value: '' }, 'Chọn ngân hàng'), banks.map(([b, n]) => h('option', { value: b }, n))); bk.value = s.bank_bin; bk.onchange = () => f.bank_name.value = banks.find(b => b[0] === bk.value)?.[1] || ''
    return [back('them'), h('h1', {}, 'Cài đặt'),
      group('Bán hàng', ['selling', 'trial_days', 'free_ai', 'price_early', 'early_slots', 'price_life', 'moves', 'max_devices', 'week_on', 'price_week'], chk('selling', 'Bật bán hàng'), h('small', { class: 't2', style: 'white-space:normal' }, 'Tắt thì ai cũng dùng miễn phí.'), inp('trial_days', 'Số ngày dùng thử'), inp('free_ai', 'Số trận Đá AI miễn phí mỗi tuần', 'Cho người hết thử mà chưa mua. Họ vẫn chơi được bản miễn phí: chạm, cần trái, giữ chạy'), inp('price_early', 'Giá mở bán'), inp('early_slots', 'Số suất giá mở bán', 'Bán hết số này thì tự về giá chính thức'), inp('price_life', 'Giá chính thức'), inp('moves', 'Số lần chuyển máy trong 30 ngày'), inp('max_devices', 'Số máy đăng nhập cùng lúc', 'Vẫn chỉ một máy được chơi'), chk('week_on', 'Bán thêm gói 7 ngày'), inp('price_week', 'Giá gói 7 ngày')),
      group('Nhận tiền', ['bank_bin', 'bank_name', 'bank_no', 'bank_owner', 'sepay_key'], h('label', {}, 'Ngân hàng', bk), inp('bank_no', 'Số tài khoản'), inp('bank_owner', 'Tên chủ tài khoản', 'Viết hoa, không dấu'), inp('sepay_key', 'Khóa SePay', `Có thì tiền về là tự mở khóa. Không có thì bạn bấm Đã nhận tiền. Địa chỉ webhook: ${location.origin}/sepay`, { type: 'password', autocomplete: 'off' })),
      group('Gửi mail', ['gmail_user', 'gmail_pass', 'owner_email'], inp('gmail_user', 'Gmail dùng để gửi'), inp('gmail_pass', 'Mật khẩu ứng dụng', '16 chữ cái Google cấp, không phải mật khẩu Gmail', { type: 'password', autocomplete: 'off' }), inp('owner_email', 'Báo tin mới về')),
      group('Thông báo cho mọi người', ['notice_title', 'notice_text'], inp('notice_title', 'Tiêu đề', 'Vd: eFootball vừa cập nhật, đợi bản mới. Để trống là tắt.'), inp('notice_text', 'Nội dung', null, { area: true })),
      group('Nâng cao', ['min_build', 'testers', 'google_client_id'], inp('min_build', 'Bản cũ nhất còn dùng được', 'Số build. Máy cũ hơn sẽ được nhắc phải cập nhật. 0 là không bắt.'), inp('testers', 'Email dùng PadMap Test miễn phí', 'Cách nhau bằng dấu phẩy'), inp('google_client_id', 'Mã Google để đăng nhập một chạm', 'Chưa có thì khách đăng nhập bằng mã gửi về email'))]
  },
}
const back = to => h('button', { class: 'quay', onclick: () => location.hash = to }, '‹ Quay lại')
let kind = ''
const QUICK = ['Mình nhận được rồi, đang xem lỗi này. Có kết quả mình nhắn bạn ngay nhé.', 'Bạn vào trận, bấm nút tay cầm nổi, chọn Đặt nút nhanh rồi chạm lần lượt vào từng nút là khớp.', 'Lỗi này đã sửa ở bản mới nhất. Bạn cập nhật rồi thử lại giúp mình nhé.']
async function chat(id) {
  const r = await call('tin/' + id), box = h('div'), ta = h('textarea', { rows: 1, placeholder: 'Trả lời khách', 'aria-label': 'Trả lời khách' })
  const line = async x => { const e = h('div', { class: 'bb' + (x.mine ? '' : ' toi') }, x.text); if (x.image) { const i = h('img', { alt: 'Ảnh khách gửi' }); e.prepend(i); call('anh/' + x.image, null, true).then(b => i.src = URL.createObjectURL(b)).catch(() => i.replaceWith('[ảnh đã xóa]')) } if (x.info) e.append(h('details', {}, h('summary', {}, 'Thông tin máy'), h('pre', {}, x.info))); e.append(h('small', {}, ago(x.at) + (!x.mine && x.read ? ', khách đã xem' : ''))); return e }
  box.append(...await Promise.all(r.messages.map(line)))
  const d = r.device, a = r.account, who = (a?.email?.startsWith('may:') ? '' : a?.email) || d?.model || 'Khách'
  const send = btn('Gửi', async () => { const t = ta.value.trim(); if (!t) return; await call('tin/' + id, { text: t }); say('Khách sẽ thấy ngay trong app'); go() }, 'c')
  setTimeout(() => scrollTo(0, document.body.scrollHeight), 30)
  return [back('tin'), h('h1', { class: 'mail' }, who), h('div', { class: 'nhom' }, d && h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, `${d.model}, Android ${d.android}`), h('div', { class: 't2' }, `Bản ${d.build}${d.channel === 'test' ? ' (Test)' : ''}, dùng ${ago(d.seen)}` + (d.trial && !(a && plan(a)) ? `, thử tới ${date(d.trial.end)}` : '')))), a && h('button', { class: 'dong', onclick: () => location.hash = 'khach/' + a.id }, h('div', {}, h('div', { class: 't1' }, a.email), h('div', { class: 't2' }, 'Xem khách này')), plan(a))),
    h('div', { class: 'day' }, d && btn('Thêm 3 ngày thử', async () => { await call('may/' + d.id, { do: 'trial', days: 3 }); say('Đã thêm 3 ngày'); go() }, 'n'), btn(r.todo ? 'Đánh dấu xong' : 'Đánh dấu chờ', async () => { await call('tin/' + id, { todo: !r.todo }); await refresh(); go() }, 'n')), box,
    h('div', { class: 'day' }, QUICK.map(q => h('button', { class: 'b n', style: 'max-width:100%;overflow:hidden;text-overflow:ellipsis;white-space:nowrap', onclick: () => { ta.value = q; ta.focus() } }, q.slice(0, 34) + '…'))), h('div', { class: 'go' }, ta, send)]
}
async function guest(id) {
  const a = await call('khach/' + id), act = async (b, q) => { if (q && !confirm(q)) return; await call('khach/' + id, b); say('Xong'); go() }
  return [back('khach'), h('h1', { class: 'mail' }, ten(a.email)), h('div', { class: 'nhom' }, h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, a.full ? a.plan === 'life' ? 'Trọn đời' : 'Dùng tới ' + date(a.until) : 'Chưa mua'), h('div', { class: 't2' }, `Còn ${a.moves.left} lần chuyển máy trong 30 ngày`)), a.blocked ? h('span', { class: 'nh d' }, 'Đang khóa') : null),
    a.devices.map(d => h('div', { class: 'dong wrap' }, h('div', {}, h('div', { class: 't1' }, d.model), h('div', { class: 't2' }, `Android ${d.android}, bản ${d.build}, ${ago(d.seen)}`)), d.id === a.active_device && h('span', { class: 'nh x' }, 'Máy đang chơi')))),
    h('div', { class: 'day' }, a.thread > 0 && btn('Nhắn tin', async () => location.hash = 'tin/' + a.thread, 'c n'), a.plan !== 'life' && btn('Tặng trọn đời', () => act({ do: 'life' }, 'Mở trọn đời cho khách này?'), 'n'), a.plan !== 'life' && btn('Thêm 7 ngày', () => act({ do: 'days', days: 7 }), 'n'), btn('Trả lại lượt chuyển máy', () => act({ do: 'moves' }), 'n'), a.full && btn('Thu hồi bản quyền', () => act({ do: 'revoke' }, 'Khách sẽ không dùng được nữa. Chắc chưa?'), 'n d'), btn('Đổi email', async () => { const e = (prompt('Email mới của khách này', a.email.startsWith('may:') ? '' : a.email) || '').trim(); if (e && e !== a.email) await act({ do: 'email', email: e }) }, 'n'), btn(a.blocked ? 'Mở khóa' : 'Khóa tài khoản', () => act({ do: 'block' }, a.blocked ? null : 'Khóa tài khoản này?'), 'n d'), btn('Xóa hẳn', async () => { if (!confirm(`Xóa hẳn ${ten(a.email)}? Bản quyền, tin nhắn và ảnh của họ mất luôn, không lấy lại được.`)) return; await call('khach/' + id, { do: 'delete' }); say('Đã xóa'); location.hash = 'khach' }, 'n d')),
    a.orders.length > 0 && [h('h2', {}, 'Đơn hàng'), h('div', { class: 'nhom' }, a.orders.map(o => h('div', { class: 'dong' }, h('div', {}, h('div', { class: 't1' }, vnd(o.amount)), h('div', { class: 't2' }, `${o.id}, ${date(o.created)}`)), h('span', { class: 'nh' }, { paid: 'Đã trả', pending: 'Chờ', short: 'Thiếu', cancelled: 'Hủy', refunded: 'Hoàn' }[o.status]))))],
    h('h2', {}, 'Ghi chú riêng'), (() => { const t = h('textarea', { rows: 3 }); t.value = a.note || ''; return h('div', {}, t, h('div', { class: 'day' }, btn('Lưu ghi chú', () => act({ do: 'note', note: t.value }), 'n'))) })()]
}
async function go() {
  const my = ++view, [p, id] = (location.hash.slice(1) || 'tong').split('/'), f = PAGES[p] || PAGES.tong, tab = { ban: 'them', ma: 'them', cai: 'them', baomat: 'them', tang: 'khach' }[p] || p
  try { const c = await f(id); if (my !== view) return; if (!sum) await refresh(); if (my !== view) return; m.replaceChildren(...c.flat(9).filter(Boolean)); bar(tab); if (p !== 'tin' || !id) scrollTo(0, 0) } catch (e) { if (e.message !== 'chua_vao' && my === view) m.replaceChildren(h('p', {}, 'Chưa tải được. Kiểm tra mạng rồi thử lại.'), btn('Thử lại', async () => go(), 'c')) ; console.warn(e) }
}
addEventListener('beforeinstallprompt', e => { e.preventDefault(); install = e; if ((location.hash.slice(1) || 'tong') === 'tong' && sum) go() })
addEventListener('hashchange', go); setInterval(async () => { if (sum && !document.hidden) try { const a = JSON.stringify(sum && [sum.todo, sum.wait]); await refresh(); if (a !== JSON.stringify([sum.todo, sum.wait])) { bar((location.hash.slice(1) || 'tong').split('/')[0]); if (['tin', 'don', '', 'tong'].includes(location.hash.slice(1))) go() } } catch {} }, 30000); go()
