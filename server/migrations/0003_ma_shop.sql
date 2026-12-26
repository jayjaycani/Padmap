-- Mã cho shop: biết mã nào đưa cho shop nào; nhớ cả máy đã dùng, vì nhập mã không bắt buộc đăng nhập.
ALTER TABLE gifts ADD COLUMN shop TEXT;
CREATE INDEX gift_shop ON gifts(shop);
ALTER TABLE gift_uses ADD COLUMN device_id TEXT;
