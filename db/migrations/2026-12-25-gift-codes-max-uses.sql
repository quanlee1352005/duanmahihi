-- For databases imported before 2026-12-25. New imports of db/ngocrong.sql already have this.
-- mysql -uroot channro < db/migrations/2026-12-25-gift-codes-max-uses.sql
-- Safe to run twice.

ALTER TABLE `gift_codes`
  ADD COLUMN IF NOT EXISTS `max_uses` int(11) DEFAULT NULL COMMENT 'NULL: không giới hạn tổng lượt dùng' AFTER `active`;
