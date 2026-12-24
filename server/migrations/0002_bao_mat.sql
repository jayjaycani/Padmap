-- Trang quản lý: mỗi máy đăng nhập là một phiên (chỉ giữ bản băm), kèm nhật ký việc đã làm.
CREATE TABLE admin_sessions(id TEXT PRIMARY KEY, hash TEXT NOT NULL UNIQUE, name TEXT, place TEXT, created INTEGER, seen INTEGER);
CREATE TABLE admin_log(id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER, who TEXT, what TEXT);
