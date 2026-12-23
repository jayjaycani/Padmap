// Mã VietQR theo chuẩn EMVCo / NAPAS: app ngân hàng nào ở Việt Nam quét cũng điền sẵn tài khoản, số tiền, nội dung.
const f = (id, v) => id + String(v.length).padStart(2, '0') + v
export function crc16(s) {
  let c = 0xFFFF
  for (const ch of s) { c ^= ch.charCodeAt(0) << 8; for (let i = 0; i < 8; i++) c = c & 0x8000 ? (c << 1 ^ 0x1021) & 0xFFFF : c << 1 & 0xFFFF }
  return c.toString(16).toUpperCase().padStart(4, '0')
}
export function vietqr({ bin, no, amount, content }) {
  const s = f('00', '01') + f('01', '12') + f('38', f('00', 'A000000727') + f('01', f('00', bin) + f('01', no)) + f('02', 'QRIBFTTA')) +
    f('53', '704') + f('54', String(amount)) + f('58', 'VN') + f('62', f('08', content)) + '6304'
  return s + crc16(s)
}
