# server/login: Login server

Server nhỏ chỉ xác thực tài khoản, chạy ở cổng **3105**. Main class là `server.Server`. Game server mở kết nối tới đây lúc khởi động, rồi gửi `username`/`password` sang mỗi khi có người đăng nhập. Login server tra bảng `account`, rồi trả về id, quyền admin, số dư, khóa tài khoản…

Phải chạy login server **trước** game server.

| Đường dẫn | Nội dung |
|---|---|
| `src/main/java/server/` | `Server` (main), `ServerManager`, `Config` (đọc `server.ini`) |
| `src/main/java/io/` | Socket và xử lý lệnh từ game server (`Controller`, `Session`, `Message`, `Cmd`) |
| `src/main/java/model/` | `User`, `UserManager`: tra tài khoản trong DB |
| `src/main/java/db/` | `DbManager`: pool kết nối Hikari |
| `server.ini` | Cổng (`server.port`, ghi đè khi chạy bằng `-Dserver.port=3106`), địa chỉ nghe (`server.host`, mặc định `127.0.0.1`; login server không có xác thực riêng nên đừng mở ra ngoài), kết nối DB (`db.*`), `admin.mode` |
| `pom.xml` | Build ra `target/login-server.jar` |
| `run.bat` | Chạy jar đã build |
