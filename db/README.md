# db/

`ngocrong.sql` là bản dump phpMyAdmin xuất từ MariaDB 10.3. File chứa cả schema lẫn dữ liệu cho database `channro`, gồm 55 bảng.

```sh
mysql -uroot -e "CREATE DATABASE channro CHARACTER SET utf8mb4"
mysql -uroot --default-character-set=utf8mb4 channro < db/ngocrong.sql
```

## Nhóm bảng

| Nhóm | Bảng |
|---|---|
| Tài khoản, nhân vật | `account` (có sẵn `admin1`, `admin2`), `player`, `clan_sv1`, `clan_sv2` |
| Vật phẩm | `item_template` (2154), `item_option_template`, `cai_trang`, `flag_bag`, `part` (2042 phần thân/đầu/chân), `head_avatar`, `img_by_name`, `mini_pet`, `pet_follow` |
| Shop | `shop`, `tab_shop`, `item_shop`, `item_shop_option`, `consignment_shop` (ký gửi) |
| Thế giới | `map_template` (163 map, gồm waypoint, quái, NPC), `mob_template`, `npc_template`, `type_map` |
| Nhiệm vụ, thành tựu | `task_main_template` (33), `task_sub_template`, `side_task_template`, `achivements`, `collection_book`, `caption` |
| Skill, chỉ số | `skill_template`, `nclass`, `intrinsic`, `power_limit`, `attribute_template`, `attribute_server` |
| Hệ thống | `alert` (popup khi đăng nhập, để trống thì không hiện), `notifications`, `event`, `gift_codes`, `gift_code_histories`, `global_data`, `small_version` |
| Lịch sử | `history_transaction`, `history_receive_goldbar`, `card_history` |
| Nạp tiền, web (hiện chưa có code dùng trong game server) | `naptien`, `napthe`, `mbbank`, `adminpanel`, `cpanel`, `post(s)`, `comment(s)`, `category` |

## Đã biết còn thiếu

- Đã bổ sung (2026-12-24): cột `account.isUseMaBaoVe`, `account.ruby` và hàm `split_str`. DB import trước ngày này thì chạy `db/migrations/2026-12-24-account-columns-split-str.sql`.
- Đã bổ sung (2026-12-25): cột `gift_codes.max_uses`. DB import trước ngày này thì chạy `db/migrations/2026-12-25-gift-codes-max-uses.sql` (chạy lại nhiều lần được).

Chi tiết ở `docs/debug/BUGS.md` (B07, B08).
