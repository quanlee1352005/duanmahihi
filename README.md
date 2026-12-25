# duanmahihi

Dự án gồm game server Java, login server Java, database MySQL/MariaDB và client Unity.

## Có gì

| Thư mục | Nội dung | Chi tiết |
|---|---|---|
| `server/game/` | Game server (cổng 14445): source Java, cấu hình, dữ liệu map, ảnh, hiệu ứng gửi cho client | [server/game/README.md](server/game/README.md) |
| `server/login/` | Login server (cổng 3105): xác thực tài khoản cho game server | [server/login/README.md](server/login/README.md) |
| `db/` | `ngocrong.sql`: schema và dữ liệu, 55 bảng (item, map, NPC, nhiệm vụ, shop, tài khoản) | [db/README.md](db/README.md) |
| `client/` | Chỗ dành cho source Unity. Bản build `.rar` không commit | [client/README.md](client/README.md) |
| `tools/playtest/` | Bot chơi thử nhiệm vụ, bot fuzz gói tin | [tools/playtest/README.md](tools/playtest/README.md) |
| `tools/export_items.py` | Xuất dữ liệu đồ (item, type, option, shop) ra Excel để lọc và sửa chỉ số: `python tools/export_items.py`, ra `target/item-export/items.xlsx` | đầu file |
| `docs/` | Danh sách lỗi, kết quả chạy thử, bảng item | [docs/README.md](docs/README.md) |
| `pom.xml` | Build cả hai server bằng `mvn package` | |
| `CONTRIBUTING.md`, `CONVENTIONS.md` | Quy trình nhánh/PR, quy ước code | |
| `CHANGELOG.md` | Lịch sử thay đổi theo đợt | |

## Tính năng game server

Bảng dưới lấy từ kết quả đọc code và chạy bot ngày 24/12/2026. Danh sách đầy đủ và các lỗi ở [docs/debug/BUGS.md](docs/debug/BUGS.md).

| Trạng thái | Tính năng |
|---|---|
| Chạy được (đã thử bằng bot) | Đăng nhập, tạo nhân vật, nhiệm vụ 0 → 4, đi map, đánh quái, nhặt đồ, rương đồ, đậu thần, cộng tiềm năng |
| Có đủ code (chưa thử) | Skill, ép/nâng cấp đồ (khoảng 25 loại), khoảng 47 NPC, khoảng 25 boss, clan, đệ tử, giao dịch, ký gửi, giftcode, phó bản (Doanh trại, Bản đồ kho báu, Khí gas, Con đường rắn độc), Ngọc rồng sao đen, Mabu war, Đại hội võ thuật, Võ đài sinh tử, thành tựu, rada/thẻ |
| Làm dở hoặc đang tắt | HTTP API admin (cổng 8181), sự kiện theo framework, phần lớn bảng top, tài xỉu, vòng quay vàng, Siêu hạng, Potaufeu, đổi mảnh kích hoạt, một số boss sự kiện, đăng ký tài khoản từ client |
| Không có trong game server | Nạp tiền: số dư lấy từ login server, game server chỉ có phần tiêu tiền |

## Cần cài

- JDK 17 (ví dụ Eclipse Temurin)
- Maven 3.9+
- MariaDB 10.3+ hoặc MySQL 8

## Cài lần đầu

1. Tạo database và import dữ liệu:

   ```sh
   mysql -uroot -e "CREATE DATABASE channro CHARACTER SET utf8mb4"
   mysql -uroot --default-character-set=utf8mb4 channro < db/ngocrong.sql
   ```

2. Kiểm tra cấu hình kết nối DB (mặc định `root`, không mật khẩu, cổng 3306, database `channro`):
   - `server/game/resources/config/server.properties`: mục `server.db.*`
   - `server/login/server.ini`: mục `db.*`

3. Build:

   ```sh
   mvn package
   ```

   Kết quả là `server/login/target/login-server.jar` và `server/game/target/game-server.jar`.

## Chạy

Chạy theo đúng thứ tự: DB, rồi login server, rồi game server. Phải chạy từ **thư mục của từng server**, vì server đọc `resources/`, `Eff/`, `mob/` theo đường dẫn tương đối.

```sh
cd server/login && java -jar target/login-server.jar      # cổng 3105
cd server/game  && java -Xmx2g -Dfile.encoding=UTF-8 -jar target/game-server.jar   # cổng 14445
```

Trên Windows có thể bấm `run.bat` trong từng thư mục.

Game server phải kết nối được login server, nếu không client sẽ chỉ nhận thông báo "Máy chủ đang tiến hành bảo trì".

Client trỏ tới `127.0.0.1:14445`. Tài khoản có sẵn trong dump: `admin1` / `1`.

## Kiểm thử

Bot test nói chuyện trực tiếp với server bằng giao thức game, không cần client. Cách chạy xem ở [docs/debug/README.md](docs/debug/README.md). Lỗi đã biết ở [docs/debug/BUGS.md](docs/debug/BUGS.md).

## Nhánh

- `main`: bản ổn định để phát hành.
- `develop`: nhánh tích hợp. Mọi PR vào đây.
- `feat/*`, `fix/*`, …: tạo từ `develop`.

Quy trình làm việc ở [CONTRIBUTING.md](CONTRIBUTING.md). Quy ước code ở [CONVENTIONS.md](CONVENTIONS.md).
