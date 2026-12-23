// Gửi mail bằng chính Gmail hỗ trợ (SMTP cổng 465, mật khẩu ứng dụng), khỏi cần tên miền hay dịch vụ ngoài.
import { connect } from 'cloudflare:sockets'
import { canMail } from './settings.js'

const b64 = s => { let o = ''; for (const b of new TextEncoder().encode(s)) o += String.fromCharCode(b); return btoa(o) }
const wrap = s => s.replace(/.{76}/g, '$&\r\n')
const word = s => /^[\x20-\x7e]*$/.test(s) ? s : '=?UTF-8?B?' + b64(s) + '?='
const clean = s => String(s).replace(/[\r\n]+/g, ' ')

export async function sendMail(env, s, { to, subject, text, html, replyTo }) {
  if (!canMail(s, env)) return false
  if (!/^[^\s@<>,;]+@[^\s@<>,;]+\.[^\s@<>,;]+$/.test(to)) throw new Error('địa chỉ mail không đúng')
  const plain = env.DEV === '1' && env.SMTP
  if (env.DEV === '1' && !env.SMTP) return true
  const [host, port] = (plain ? env.SMTP : 'smtp.gmail.com:465').split(':')
  const sock = connect({ hostname: host, port: Number(port) }, { secureTransport: plain ? 'off' : 'on', allowHalfOpen: false })
  const w = sock.writable.getWriter(), r = sock.readable.getReader(), td = new TextDecoder(), te = new TextEncoder()
  let buf = ''
  const reply = async want => {
    for (;;) {
      const m = /(?:^|\n)(\d{3}) [^\n]*\n$/.exec(buf)
      if (m) { const t = buf; buf = ''; if (!want.includes(m[1])) throw new Error('SMTP ' + t.trim().slice(-200)); return t }
      const { value, done } = await r.read(); if (done) throw new Error('SMTP đóng giữa chừng: ' + buf.slice(-200))
      buf += td.decode(value, { stream: true })
    }
  }
  const say = async (line, ...want) => { await w.write(te.encode(line + '\r\n')); return reply(want) }
  const timer = new Promise((_, no) => setTimeout(() => no(new Error('SMTP quá lâu không trả lời')), 20000))
  const run = async () => {
    await reply(['220'])
    await say('EHLO padmap', '250')
    if (!plain || s.gmail_pass) await say('AUTH PLAIN ' + b64('\0' + s.gmail_user + '\0' + s.gmail_pass.replace(/\s+/g, '')), '235')
    await say(`MAIL FROM:<${s.gmail_user}>`, '250'); await say(`RCPT TO:<${to}>`, '250', '251'); await say('DATA', '354')
    const part = (type, c) => `Content-Type: ${type}; charset=utf-8\r\nContent-Transfer-Encoding: base64\r\n\r\n${wrap(b64(c))}\r\n`
    const bd = 'pm' + crypto.randomUUID().replace(/-/g, '')
    await w.write(te.encode(`From: PadMap <${s.gmail_user}>\r\nTo: <${to}>\r\nSubject: ${word(clean(subject))}\r\n` + (replyTo ? `Reply-To: <${clean(replyTo)}>\r\n` : '') +
      `Date: ${new Date().toUTCString().replace('GMT', '+0000')}\r\nMessage-ID: <${crypto.randomUUID()}@padmap>\r\nMIME-Version: 1.0\r\n` +
      (html ? `Content-Type: multipart/alternative; boundary=${bd}\r\n\r\n--${bd}\r\n${part('text/plain', text)}--${bd}\r\n${part('text/html', html)}--${bd}--\r\n` : part('text/plain', text))))
    await say('.', '250'); await w.write(te.encode('QUIT\r\n'))
  }
  try { await Promise.race([run(), timer]); return true } finally { try { await sock.close() } catch {} }
}

const esc = s => String(s).replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c])
/** Khung mail gọn, cùng màu với app. */
export const mailHtml = (title, inner) => `<div style="background:#f6f1ec;padding:24px 12px;font-family:-apple-system,Segoe UI,Roboto,Arial,sans-serif;color:#1d1a17">
<div style="max-width:460px;margin:0 auto;background:#fff;border-radius:20px;padding:26px 24px"><div style="font-weight:700;color:#d9480a;font-size:15px;margin-bottom:14px">PadMap</div>
<div style="font-size:20px;font-weight:700;margin-bottom:12px">${esc(title)}</div>${inner}</div></div>`
export const p = s => `<p style="font-size:15px;line-height:1.55;margin:0 0 12px;white-space:pre-wrap">${esc(s)}</p>`
export { esc }
