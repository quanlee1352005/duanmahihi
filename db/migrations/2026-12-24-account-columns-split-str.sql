-- For databases imported before 2026-12-24. New imports of db/ngocrong.sql already have this.
-- mysql -uroot channro < db/migrations/2026-12-24-account-columns-split-str.sql

ALTER TABLE `account`
  ADD COLUMN `isUseMaBaoVe` int(11) NOT NULL DEFAULT 0,
  ADD COLUMN `ruby` int(11) NOT NULL DEFAULT 0;

DROP FUNCTION IF EXISTS `split_str`;
DELIMITER $$
CREATE FUNCTION `split_str`(`x` TEXT, `delim` VARCHAR(12), `pos` INT) RETURNS varchar(255) CHARSET utf8mb4 DETERMINISTIC
RETURN REPLACE(SUBSTRING(SUBSTRING_INDEX(x, delim, pos), CHAR_LENGTH(SUBSTRING_INDEX(x, delim, pos - 1)) + 1), delim, '')$$
DELIMITER ;
