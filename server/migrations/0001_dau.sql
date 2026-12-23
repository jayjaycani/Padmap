-- Máy chủ PadMap: thiết bị, dùng thử, tài khoản, đơn hàng, tin nhắn, bản phát hành.
CREATE TABLE settings(k TEXT PRIMARY KEY, v TEXT NOT NULL);
CREATE TABLE devices(
  id TEXT PRIMARY KEY, key TEXT NOT NULL, aid TEXT NOT NULL UNIQUE, tag TEXT NOT NULL, sn TEXT, model TEXT, android TEXT, build INTEGER, channel TEXT, cert TEXT,
  account_id INTEGER, created INTEGER, seen INTEGER, playing INTEGER DEFAULT 0, blocked INTEGER DEFAULT 0, note TEXT);
CREATE INDEX dev_acc ON devices(account_id);
-- Mạng từng dùng của mỗi máy (đã băm): hai máy cùng Wi-Fi nhà thì chuyển qua lại không tính lượt
CREATE TABLE nets(device_id TEXT, net TEXT, at INTEGER, PRIMARY KEY(device_id, net));
-- k = 'a:<mã Android>' hoặc 's:<số máy>'; n = số mã Android khác nhau từng thấy với số máy này
CREATE TABLE trials(k TEXT PRIMARY KEY, start INTEGER, days INTEGER, n INTEGER DEFAULT 1);
CREATE TABLE accounts(
  id INTEGER PRIMARY KEY AUTOINCREMENT, email TEXT NOT NULL UNIQUE, name TEXT, plan TEXT, until INTEGER, paid_at INTEGER, source TEXT,
  active_device TEXT, active_at INTEGER, blocked INTEGER DEFAULT 0, note TEXT, created INTEGER, seen INTEGER);
CREATE TABLE moves(id INTEGER PRIMARY KEY AUTOINCREMENT, account_id INTEGER, from_device TEXT, to_device TEXT, at INTEGER, counted INTEGER);
CREATE INDEX mov_acc ON moves(account_id, at);
CREATE TABLE codes(email TEXT PRIMARY KEY, code TEXT, exp INTEGER, tries INTEGER DEFAULT 0);
CREATE TABLE orders(
  id TEXT PRIMARY KEY, account_id INTEGER, device_id TEXT, plan TEXT, amount INTEGER, status TEXT, created INTEGER, paid_at INTEGER, tx TEXT, how TEXT, told INTEGER DEFAULT 0);
CREATE INDEX ord_acc ON orders(account_id, status);
CREATE TABLE txs(id TEXT PRIMARY KEY, at INTEGER, amount INTEGER, content TEXT, bank TEXT, order_id TEXT, raw TEXT);
CREATE TABLE gifts(code TEXT PRIMARY KEY, plan TEXT, days INTEGER, max INTEGER, used INTEGER DEFAULT 0, created INTEGER, note TEXT, off INTEGER DEFAULT 0);
CREATE TABLE gift_uses(code TEXT, account_id INTEGER, at INTEGER, PRIMARY KEY(code, account_id));
CREATE TABLE threads(
  id INTEGER PRIMARY KEY AUTOINCREMENT, device_id TEXT, account_id INTEGER, created INTEGER, last_at INTEGER, last_text TEXT, last_mine INTEGER, todo INTEGER DEFAULT 0, mailed INTEGER DEFAULT 0);
CREATE INDEX thr_dev ON threads(device_id); CREATE INDEX thr_acc ON threads(account_id); CREATE INDEX thr_last ON threads(last_at);
-- mine = 1: khách viết, 0: PadMap trả lời
CREATE TABLE messages(id INTEGER PRIMARY KEY AUTOINCREMENT, thread_id INTEGER, mine INTEGER, text TEXT, image TEXT, info TEXT, at INTEGER, read INTEGER DEFAULT 0);
CREATE INDEX msg_thr ON messages(thread_id, id);
CREATE TABLE images(id TEXT PRIMARY KEY, thread_id INTEGER, type TEXT, data BLOB, at INTEGER);
CREATE TABLE builds(build INTEGER PRIMARY KEY, name TEXT, notes TEXT, at INTEGER, main TEXT, test TEXT);
CREATE TABLE days(day TEXT, k TEXT, n INTEGER, PRIMARY KEY(day, k));
CREATE TABLE rate(k TEXT PRIMARY KEY, n INTEGER, exp INTEGER);
