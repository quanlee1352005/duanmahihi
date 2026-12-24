# docs/debug/

Kết quả chạy thử server ngày 24/12/2026.

- `BUGS.md`: danh sách lỗi, mức độ, vị trí code, cách tái hiện.
- `PLAYTEST.md`: bot chơi từ tài khoản mới, tiến độ nhiệm vụ.
- `fuzz-errors.tsv`: các exception khi gửi gói tin sai, nhóm theo lệnh.
- `*.log`: log của bot và server.

## Chạy lại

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
