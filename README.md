# duanmahihi

Server game Java (game server + login server), dữ liệu MySQL/MariaDB và client Unity.

## Cấu trúc

```
client/              Client Unity. Source sẽ ở đây; bản build không commit (xem client/README.md)
server/
  game/              Game server: src/, pom.xml, resources/, Eff/, mob/, run.bat
  login/             Login server: src/, pom.xml, server.ini, run.bat
db/ngocrong.sql      Dump database (schema + dữ liệu)
docs/
  data/              Bảng dữ liệu tham khảo (item-template.xlsx)
  debug/             Báo cáo lỗi và kết quả chạy thử
tools/playtest/      Bot chơi thử và bot fuzz gói tin
pom.xml              Build cả hai server một lần
```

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
