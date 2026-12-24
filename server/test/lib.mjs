import { Miniflare } from 'miniflare'
import { readFileSync, readdirSync } from 'node:fs'
import { generateKeyPairSync, createHash, verify, randomBytes } from 'node:crypto'
import net from 'node:net'

const root = new URL('..', import.meta.url).pathname
export const hash = s => createHash('sha256').update(s).digest('hex')
const { privateKey, publicKey } = generateKeyPairSync('ec', { namedCurve: 'P-256' })
export const readTicket = t => {
  const [m, s] = t.split('.')
  if (!verify('sha256', Buffer.from(m), { key: publicKey, dsaEncoding: 'ieee-p1363' }, Buffer.from(s, 'base64url'))) throw new Error('chữ ký sai')
  return JSON.parse(Buffer.from(m, 'base64url'))
}
/** Hộp thư giả: nói chuyện SMTP như thật, giữ lại thư. */
export function smtp() {
  const mails = [], auth = []
  const srv = net.createServer(c => {
    let data = null, buf = ''
    c.write('220 thu gia\r\n'); c.on('error', () => {})
    c.on('data', x => {
      buf += x
      for (;;) {
        if (data !== null) { const i = buf.indexOf('\r\n.\r\n'); if (i < 0) return; mails.push(parse(buf.slice(0, i))); buf = buf.slice(i + 5); data = null; c.write('250 da nhan\r\n'); continue }
        const i = buf.indexOf('\r\n'); if (i < 0) return
        const l = buf.slice(0, i); buf = buf.slice(i + 2)
        if (/^EHLO/.test(l)) c.write('250-thu\r\n250 AUTH PLAIN\r\n'); else if (/^AUTH/.test(l)) { auth.push(Buffer.from(l.split(' ')[2] || '', 'base64').toString().split('\0')[2]); c.write('235 ok\r\n') } else if (/^DATA/.test(l)) { data = ''; c.write('354 viet di\r\n') } else if (/^QUIT/.test(l)) c.end('221 chao\r\n'); else c.write('250 ok\r\n')
      }
    })
  })
  const parse = raw => {
    const h = raw.split('\r\n\r\n')[0], un = s => s.replace(/=\?UTF-8\?B\?([^?]+)\?=/g, (_, b) => Buffer.from(b, 'base64').toString())
    const g = k => un(new RegExp(`^${k}: (.*)$`, 'mi').exec(h)?.[1] || ''), bits = [...raw.matchAll(/Content-Type: (text\/\w+)[^]*?\r\n\r\n([A-Za-z0-9+/=\r\n]+)/g)].map(m => [m[1], Buffer.from(m[2], 'base64').toString()])
    return { to: g('To'), subject: g('Subject'), replyTo: g('Reply-To'), text: bits.find(b => b[0] === 'text/plain')?.[1], html: bits.find(b => b[0] === 'text/html')?.[1] }
  }
  return new Promise(ok => srv.listen(0, '127.0.0.1', () => ok({ mails, auth, at: '127.0.0.1:' + srv.address().port, close: () => srv.close() })))
}
export async function start(vars = {}) {
  const box = await smtp()
  const mf = new Miniflare({
    modules: true, modulesRules: [{ type: 'ESModule', include: ['**/*.js'] }], modulesRoot: root + 'src', scriptPath: root + 'src/index.js', compatibilityDate: '2026-07-01', d1Databases: { DB: 'padmap-test' },
    bindings: { DEV: '1', SMTP: box.at, SALT: 'muoi-thu', ADMIN_KEY: 'quan-ly-thu', QL_THU: '1', TICKET_KEY: privateKey.export({ type: 'pkcs8', format: 'der' }).toString('base64url'), ...vars },
  })
  const db = await mf.getD1Database('DB')
  for (const f of readdirSync(root + 'migrations').sort()) for (const q of readFileSync(root + 'migrations/' + f, 'utf8').replace(/^--.*$/gm, '').split(';')) if (q.trim()) await db.prepare(q).run()
  const call = async (path, { method = 'POST', body, auth, ip = '1.1.1.1', raw, jar, headers } = {}) => {
    const r = await mf.dispatchFetch('http://padmap.test' + path, { method, headers: { ...(auth ? { authorization: auth } : {}), 'cf-connecting-ip': ip, ...(jar?.v ? { cookie: 'pm_ql=' + jar.v } : {}), ...headers }, body: method === 'GET' ? undefined : raw ?? JSON.stringify(body || {}) })
    const type = r.headers.get('content-type') || ''; if (jar && r.headers.get('set-cookie')) { jar.set = r.headers.get('set-cookie'); jar.v = /pm_ql=(\w*)/.exec(jar.set)[1] }
    return { status: r.status, ...(type.includes('json') ? await r.json() : { bytes: Buffer.from(await r.arrayBuffer()), type }) }
  }
  const ql = (path, body, method = 'POST') => call('/api/ql/' + path, { method, body, auth: 'Bearer quan-ly-thu', ip: '9.9.9.9' })
  /** Một điện thoại giả. */
  class Phone {
    constructor(name, ip, { sn, aid, channel, build } = {}) { Object.assign(this, { name, ip, sn: sn ?? hash('sn' + name), aid: aid ?? hash('aid' + name + randomBytes(4)), channel: channel || 'main', build: build || 100 }) }
    async install() { const r = await call('/api/may', { ip: this.ip, body: { aid: this.aid, model: this.name, android: '15', build: this.build, channel: this.channel } }); this.id = r.id; this.auth = `Bearer ${r.id}.${r.key}`; return this }
    api(path, body, o = {}) { return call('/api/' + path, { ip: this.ip, auth: this.auth, body, ...o }) }
    start(take = false) { return this.api('start', { sn: this.sn, take }) }
    async login(email) { const c = await this.api('login/code', { email }); if (c.status !== 200) return c; const { code } = await call('/dev/ma?email=' + encodeURIComponent(email), { method: 'GET' }); return this.api('login', { email, code }) }
  }
  return { mf, db, box, call, ql, Phone, dev: p => call('/dev/' + p, { method: 'GET' }), stop: async () => { await mf.dispose(); box.close() } }
}
export const wait = async (f, ms = 3000) => { const t = Date.now(); while (Date.now() - t < ms) { if (await f()) return true; await new Promise(r => setTimeout(r, 40)) } return false }
