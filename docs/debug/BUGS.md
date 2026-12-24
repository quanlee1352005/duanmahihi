# Danh sách lỗi — chạy thử ngày 24/12/2026

Server: nhánh `dangnhap-server-local` (commit `4d55153`), có thêm 2 bản vá chưa commit (`Service.regisAccount`, `NotiManager.sendAlert`). Chạy trên máy local với MariaDB 10.11 và JRE 17.

Mỗi lỗi ghi rõ cách xác nhận:
- **CHẠY**: tái hiện được bằng bot, có log đi kèm.
- **CODE**: chỉ đọc code, chưa chạy.

Mức độ:
- **P0**: lỗ hổng, người chơi lợi dụng được.
- **P1**: làm hỏng gameplay.
- **P2**: lỗi crash hoặc ghi log không ảnh hưởng người chơi.
- **P3**: chất lượng code.

## P0 — Lỗ hổng

| ID | Lỗi | Xác nhận | Vị trí | Tái hiện |
|----|-----|----------|--------|----------|
| B01 | **ĐÃ VÁ** — Tài khoản thường gửi `-91 <index>` là được dịch chuyển miễn phí tới chỗ boss. `typeChangeMap` mặc định là 0, không phải 500 hay 501, nên luôn rơi vào nhánh `default` (dịch tới boss). Bản vá: chỉ nhận `-91` khi server vừa gửi danh sách boss (rada 2126, admin `a`, admin `boss`), tra index trong đúng danh sách đã gửi, dùng xong thì xóa. Chat `boss` giờ chỉ admin dùng được. | CHẠY | `server/game/src/main/java/nro/server/Controller.java:423` | `exploit-check.log`: `playtest01` (`is_admin=0`) đi từ map 21 sang map 168 "Hành tinh bóng tối" |
| B02 | **ĐÃ VÁ** — Người chơi nào chat `nnvquanct` cũng được nhảy nhiệm vụ chính (khi id ≤ 31), không cần quyền admin. Bản vá: xóa lệnh này. | CHẠY | `server/game/src/main/java/nro/services/Service.java:873` | `exploit-check.log`: nhiệm vụ 4.1 nhảy sang 5.0 |
| B03 | **ĐÃ VÁ một phần** — Gói di chuyển `-7` nhận tọa độ bất kỳ: không giới hạn trong map, không kiểm tra tốc độ. Server còn lưu tọa độ sai đó vào DB. Bản vá: bỏ qua bước đi ra ngoài `0..mapWidth` × `0..mapHeight`. **Chưa** kiểm tra tốc độ, nên trong map vẫn dịch chuyển tức thời được. | CHẠY | `server/game/src/main/java/nro/models/map/Zone.java:907` (`playerMove`) | Sau bài test lệnh, nhân vật đăng nhập lại ở `pos -4668,25981` (`exploit-check.log`) |
| B04 | Menu admin của Con Mèo (buff đồ, ban, tặng SKH, add item) chỉ dựa vào `indexMenu`/`typeInput` do server đặt, không kiểm tra lại `isAdmin`. | CODE | `NpcFactory.java:6235+`, `Input.java` | — |

## P1 — Gameplay

| ID | Lỗi | Xác nhận | Vị trí | Ghi chú |
|----|-----|----------|--------|---------|
| B05 | Nhiệm vụ 3.1 "Đi khám phá vật thể lạ" chỉ tới map 39/40/41, nhưng vật phẩm 78 lại sinh ra ở map 42/43/44. Map 39 là map mở đầu, không có waypoint nào dẫn vào. | CHẠY | `TaskService.transformMapId` (`MAP_VACH_NUI`) và `Map.java:221-229` | Bot không tìm được đường tới map 39. Đi map 42 cùng tên thì lấy được vật phẩm và xong nhiệm vụ. Cần sửa map đích trong nhiệm vụ thành 42/43/44. |
| B06 | Nhân vật mới bắt đầu ở **nhiệm vụ 20** "Đạt 50 triệu sức mạnh", bỏ qua toàn bộ nhiệm vụ 0–19. | CHẠY | `PlayerDAO.java:196-199` (`dataTask = [0, 20, 0]`) | Nếu cố ý bỏ hướng dẫn thì giữ. Muốn có hướng dẫn thì đổi `20` thành `0`. |
| B07 | Bật mã bảo vệ không lưu được: bảng `account` thiếu cột `isUseMaBaoVe`. | CODE + DB | `PlayerDAO.java:1042` | Bản dump `ngocrong.sql` không có cột này. Cột `account.ruby` cũng thiếu. |
| B08 | Hàm MySQL `split_str` không có trong DB, nên `loadTopNvu` (top nhiệm vụ) lỗi. | DB | `Manager` / Top | — |
| B09 | Gói đăng ký `42`: server đọc 9 chuỗi, client này gửi 2 chuỗi, nên ném `EOFException`. | CHẠY | `Service.java:446` | **Đã vá** (chưa commit): server đọc theo số chuỗi có trong gói, gói thiếu thì báo lỗi cho client. Chưa bắt được payload thật của client nên đăng ký vẫn chưa chạy. |
| B10 | Popup "Máy chủ đang được YTB KhanhDTK phát triển…" hiện mỗi lần đăng nhập. | CHẠY | bảng `alert`, `NotiManager.java:75` | **Đã vá** (chưa commit): xóa dòng trong DB và `ngocrong.sql`, thêm điều kiện bỏ qua khi bảng `alert` trống. |
| B11 | **ĐÃ VÁ** cùng B01 — Dịch chuyển `-91` với index sai thì ném `IndexOutOfBoundsException`. | CHẠY | `Controller.java:424` | Cùng chỗ với B01. |

| B19 | **ĐÃ VÁ** cùng B01 — Danh sách boss gửi cho client đã bỏ Yar, nhưng `-91` lại tra index trong `BOSSES_IN_GAME` chưa lọc, nên có thể dịch tới nhầm boss. | CODE | `Controller.java:424`, `UseItem.showListBoss1`, `Service.showListBoss1` | Giờ tra index trong đúng danh sách đã gửi. |

## Kiểm tra sau khi vá (nhánh `fix/exploits`)

- `exploit-check-after-fix-1.log` và `-2.log` (tài khoản thường):
  - `-91` thử 40 index, không dịch chuyển được;
  - chat `nnvquanct` không đổi nhiệm vụ;
  - sau khi gửi `-7` tới `-4668,25981` rồi đăng nhập lại, nhân vật vẫn ở `300,336`.
- `admin-teleport-after-fix.log`: `admin1` chat `a` rồi gửi `-91` thì dịch được từ map 0 sang map 70 "Núi Appule". Đường hợp lệ vẫn chạy.
- `playtest-after-fix.log`: người chơi thường vẫn di chuyển và đánh bình thường (9 mộc nhân trong 1 phút).
- `fuzz-bot-after-fix.log` và `server-errors-fuzz-after-fix.log`: server sống sau 255 lệnh, `-91` không còn exception. Các lỗi P2 còn lại chưa sửa.

## P2 — Crash khi gói tin sai (bị bắt ở `Controller.java:549`, chỉ ghi log)

Phát hiện bằng `FuzzBot`: gửi đủ 255 mã lệnh, mỗi lệnh 1 lần với dữ liệu rỗng và 1 lần với 6 byte ngẫu nhiên. Chi tiết trong `fuzz-errors.tsv`. Sau bài test, server vẫn sống.

| ID | Lệnh | Lỗi | Vị trí |
|----|------|-----|--------|
| B12 | `-118` trước khi đăng nhập | NPE `player` null | `Controller.java:520` |
| B13 | `-105` trước khi đăng nhập | NPE `player` null | `Controller.java:389` |
| B14 | `-76` trước khi đăng nhập | NPE `player` null | `TaskService.java:3268` |
| B15 | `-76` trong game | `IndexOutOfBounds` (index âm lấy thẳng từ client) | `TaskService.java:3268` (`rewardAchivement`) |
| B16 | `-40` trước khi đăng nhập | NPE `player` null | `UseItem.java:112` (`getItem`) |
| B17 | `-81` trong game | `NegativeArraySizeException`: độ dài mảng lấy thẳng từ client | `Controller.java:261` |
| B18 | 30 lệnh | `EOFException` khi gói tin ngắn hơn số trường server đọc (không kiểm tra độ dài) | Xem danh sách lệnh trong `fuzz-errors.tsv` |

## P3 — Chất lượng code (đọc code, chưa chạy)

- Khoảng 350 khối `catch` rỗng. Riêng `MessageCollector.run` nuốt mọi lỗi của từng gói tin.
- Connection DB dùng chung bị đóng bởi try-with-resources trong khi luồng khác có thể đang dùng (`DBService`). Nhiều manager lúc khởi động không đóng `PreparedStatement`/`ResultSet`.
- `Service.regisAccount` cũ lấy connection mà không trả về pool. **Đã vá** cùng B09.
- Lệnh admin `baotri_` luôn NPE (`Service.java:590`).
- `Session.login` đặt `logging=true` trước các lệnh `return` của AntiLogin, nên session đó không đăng nhập lại được. Bot gặp thông báo "Vui lòng chờ 2 giây để đăng nhập lại" khi đăng nhập lại nhanh (`playtest-bot-run3-antilogin.log`).
- `MobService.dropItemTask`: case `THAN_LAN_ME` thiếu `break`, nên chạy tiếp sang case `OC_MUON_HON`.
- Sau khi chết rồi về nhà, nhân vật xuất hiện ở `y=5` (trên không) và chỉ còn 1 HP. 1 HP là luật gốc của game. Còn `y=5` thì chưa xác nhận là lỗi hay client tự cho nhân vật rơi xuống.
- Mật khẩu lưu plaintext. DB dùng `root` không mật khẩu. `api.key=abcdef`.
