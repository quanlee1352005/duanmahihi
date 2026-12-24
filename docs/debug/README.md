# docs/debug/

Kết quả chạy thử server ngày 24/12/2026.

- `BUGS.md`: danh sách lỗi, mức độ, vị trí code, cách tái hiện.
- `PLAYTEST.md`: bot chơi từ tài khoản mới, tiến độ nhiệm vụ.
- `fuzz-errors.tsv`: các exception khi gửi gói tin sai, nhóm theo lệnh.
- `*.log`: log của bot và server.

## Chạy toàn bộ test một lần

```sh
tools/playtest/run-tests.sh
```

Script làm theo thứ tự:
1. Chạy `mvn package`.
2. Bật login server và game server.
3. Tạo tài khoản `playtest01`, đưa nhân vật về trạng thái mới.
4. Kiểm tra lỗ hổng: B01, B02, B03, B04, B20.
5. Cho bot chơi nhiệm vụ từ đầu, mặc định 5 phút. Kiểm tra cả B05.
6. Kiểm tra admin vẫn dịch chuyển tới boss được.
7. Chạy fuzz, rồi đếm số dòng `ERROR` mới trong `server/game/log/error.log`.

`DEEP=1 tools/playtest/run-tests.sh` chạy thêm các bước sau, tốn khoảng 45 phút:
- **Crawl**: nhân vật thường đi mọi map tới được bằng waypoint; `admin1` dịch chuyển (`m<id>`) qua cả 163 map. Ở mỗi map bot mở từng NPC, chọn từng lựa chọn sâu 2 tầng, đánh một con quái. Mỗi lỗi mới trong `error.log` được gắn với hành động ngay trước nó (`tools/playtest/attribute_errors.py`), xem `target/test-run/crawl-errors.txt`.
- **Đăng nhập**: sai mật khẩu, tài khoản không tồn tại, tài khoản bị khóa, cùng một tài khoản đăng nhập hai lần.
- **Nhiều người chơi**: `LOAD_BOTS` bot (mặc định 5, vì `server.maxperip=5`) chơi cùng lúc trong 3 phút.
- **Lưu dữ liệu**: sau khi bot thoát, nhiệm vụ trong DB phải khớp với tiến độ bot đạt được. Bước này chạy cả khi không bật `DEEP`.

Có lỗi thì script thoát với mã 1. Log của từng bước nằm ở `target/test-run/`.

Có thể chỉnh qua biến môi trường: `JAVA`, `MVN`, `MYSQL` (mặc định `mysql -uroot`), `DB`, `SKIP_BUILD=1`, `QUEST_MINUTES`.

`.github/workflows/integration.yml` chạy được script này trên GitHub, với MariaDB 10.11 dựng sẵn. Hiện workflow chỉ chạy khi bấm tay (Actions → integration → Run workflow).

Icon DB cần mà chưa có ảnh: chạy `python tools/check_assets.py`. Kết quả ghi vào `docs/debug/missing-icons.md`.

## Chạy từng bot

Thứ tự khởi động: MariaDB → `server/login/target/login-server.jar` (cổng 3105) → `server/game/target/game-server.jar` (cổng 14445). Build: `mvn package` ở thư mục gốc.

```sh
JAVA=/d/levi/tools/jdk-17.0.21.1+2/bin/java.exe

# bot chơi nhiệm vụ: <user> <pass> <tên nhân vật> <số phút> <maps.tsv> <file log>
$JAVA -Dfile.encoding=UTF-8 tools/playtest/PlayBot.java playtest01 123456 botdau01 15 tools/playtest/maps.tsv docs/debug/playtest-bot.log

# số phút = 0: chỉ chạy kiểm tra lỗ hổng (B01, B02)
$JAVA -Dfile.encoding=UTF-8 tools/playtest/PlayBot.java playtest01 123456 botdau01 0 tools/playtest/maps.tsv docs/debug/exploit-check.log

# gửi đủ 255 mã lệnh với gói tin sai, trước và sau khi đăng nhập
$JAVA -Dfile.encoding=UTF-8 tools/playtest/FuzzBot.java playtest01 123456 docs/debug/fuzz-bot.log
```

- Tài khoản test phải có trong DB với `active=1`. Bot tự tạo nhân vật nếu tài khoản chưa có.
- Các file `tools/playtest/maps.tsv`, `mobs.tsv` và `mapmobs.tsv` được xuất từ bảng `map_template` và `mob_template`. Khi DB đổi thì phải xuất lại.
- **Chỉ chạy FuzzBot trên server local.** Gói tin ngẫu nhiên có thể làm hỏng dữ liệu của nhân vật test, ví dụ lưu tọa độ sai (B03).
