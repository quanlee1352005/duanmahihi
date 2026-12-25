# Changelog

Mọi thay đổi đáng chú ý của dự án được ghi ở đây, mới nhất ở trên. Mỗi mục ghi nhánh hoặc commit để tra lại. Mã lỗi `Bxx` tra trong [docs/debug/BUGS.md](docs/debug/BUGS.md).

Khi merge một PR vào `develop`: thêm một dòng vào mục **Chưa phát hành**, đặt vào đúng nhóm. Khi phát hành lên `main`: đổi tên mục đó thành phiên bản kèm ngày.

## Chưa phát hành

### Tính năng

- `tools/export_items.py`: xuất `item_template`, type, `item_option_template` và shop ra một file Excel (lọc được, cố định dòng tiêu đề), kèm cột item có icon ở zoom nào và bán ở NPC/tab nào. Chỉ đọc DB (`feat/item-export`).
- Hook cho LiveOps dashboard (`nro.liveops`), **tắt mặc định**, chỉ bật khi điền các key `liveops.*` trong `server.properties`:
  - telemetry gửi theo lô về dashboard: đăng nhập/đăng xuất, giao dịch, biến động vàng/ngọc/hồng ngọc (so mỗi 10 giây), vòng quay may mắn (đã trả gì, nhận gì), nhặt đồ rơi và vứt đồ, lỗi server (mọi log ERROR của log4j và exception không ai bắt, gom theo loại, mỗi loại tối đa 1 lần mỗi 10 giây), heartbeat;
  - Admin API chỉ nghe `127.0.0.1`, ký HMAC, chống gửi lặp theo `request_id`: khóa/mở tài khoản (kick nếu đang online), danh sách online, phát quà vào hành trang người đang online, đặt tỉ lệ EXP, thông báo toàn server;
  - thêm key `login.port`.
  - 156 chỗ `e.printStackTrace()` đổi sang `Log.error(...)`: lỗi giờ vào `log/error.log` và lên dashboard thay vì chỉ in ra console. `Log.error` nhận `Throwable`.
  (`feat/liveops-dashboard-hooks`)
- Giftcode: nhập mã chạy trong một transaction giữ khóa dòng của mã (`SELECT ... FOR UPDATE`), kiểm tra rồi ghi lượt dùng trước, phát quà sau khi commit. Hai người không còn cùng nhận được một mã dùng 1 lần. Thêm cột `gift_codes.max_uses` (NULL: không giới hạn) để giới hạn tổng lượt dùng của mã dùng chung. DB cũ chạy `db/migrations/2026-12-25-gift-codes-max-uses.sql` (`feat/giftcode-limit`)
- LiveOps telemetry: `CURRENCY_CHANGE` có thêm `sources`, cho biết cái gì đã đổi vàng/ngọc/hồng ngọc trong 10 giây đó (cửa hàng, giao dịch, ghép đồ, giftcode, quà từ dashboard...). 95 chỗ đổi tiền gọi `Telemetry.money(player, "<nguồn>")` ngay trước khi đổi; chỗ không đánh dấu thì báo `unknown` (`feat/currency-source`)

### Build và cấu trúc

- Cổng login server đọc từ config: game server đọc `login.port` trong `server.properties`, ghi đè được bằng `-Dlogin.port`; login server ghi đè `server.port` của `server.ini` bằng `-Dserver.port`. `run-tests.sh` thêm `LOGIN_PORT` (`fix/login-port-config`).

### Sửa lỗi

- Bảo mật (`fix/security-hardening`):
  - **B25**: login server không có xác thực nhưng nghe mọi địa chỉ, nên ai kết nối được cổng 3105 cũng thử được mật khẩu không giới hạn, đọc được mã bảo vệ và cờ admin, và kick người chơi. Giờ mặc định chỉ nghe `127.0.0.1` (key `server.host` trong `server.ini`, ghi đè bằng `-Dserver.host`).
  - **B26**: AntiLogin không bao giờ đếm lần sai, vì chỉ hàm `GodGK.login` (không còn ai gọi) tăng bộ đếm. Login server giờ trả status `2` khi sai mật khẩu, game server đếm theo IP: sai 5 lần thì khóa 15 phút.
  - **B27**: login server in cả `db.password` ra log khi đọc `server.ini`. Giờ in `***`.
  - **B28**: `ClanService` gửi nguyên văn lỗi nội bộ (`ex.getMessage()`) về client. Giờ ghi log, client chỉ thấy "Không thể thực hiện".
  - Bỏ IP máy chủ cũ khỏi comment trong `server.properties`.
  - **B29**: `ClanService.getClanById` tìm nhị phân tới vị trí `CLANS.size()`, nên `IndexOutOfBoundsException` khi không có bang hoặc tìm id lớn hơn mọi bang. Lỗi có từ trước, lộ ra khi B28 bắt đầu ghi log.
- **B23**: các `getConnectionFor...()` trả về connection dùng chung, nhưng hàng chục chỗ bọc nó trong try-with-resources nên đóng luôn connection mà luồng khác đang dùng. Giờ các hàm này trả về proxy bỏ qua `close()`, connection thật được mở lại khi hỏng. Gộp 9 hàm trùng lặp thành `DBService.shared(slot)` (`fix/shared-connection-close`).
- `Zone.humanoids`: `remove` không khóa trong khi `add` có khóa, nên khi mini pet theo chủ đổi map thì `ArrayIndexOutOfBoundsException` trong `Zone.removePlayer`. Đổi sang `CopyOnWriteArrayList`, xử lý luôn các vòng lặp không khóa. Crawl ở map 7 tìm ra lỗi này (`fix/zone-humanoids-race`).
- NPC map 153 "Map Bang Hội": mở NPC khi không có bang thì NPE. Trưởng bang mỗi lần mở menu là bang tự lên 1 cấp, vì chuỗi hiển thị dùng `clan.level++`. Crawl tìm ra lỗi này (`fix/clan-npc-menu`).

### Test

- `run-tests.sh` thêm bước bảo mật: login server chỉ nghe loopback, log không chứa mật khẩu, sai mật khẩu 5 lần thì mật khẩu đúng cũng bị chặn (`fix/security-hardening`).
- `run-tests.sh`: `new-errors.txt` chỉ in lỗi mới, kèm hành động của bot ngay trước lỗi.
- `run-tests.sh` thêm bước kiểm tra tiến độ nhiệm vụ được lưu vào DB khi thoát, và chế độ `DEEP=1`: crawl mọi map và menu NPC (nhân vật thường + admin), các ca đăng nhập lỗi, nhiều bot chơi cùng lúc. Lỗi server được gắn với hành động bot gây ra (`attribute_errors.py`) (`test/deep-local`).

- CI: client MariaDB trên runner Ubuntu 26.04 bắt buộc TLS mà container DB không có, nên import DB lỗi (`ERROR 2026`). Thêm `--skip-ssl`, nâng các action lên v5 (`fix/ci-mariadb-ssl`).
- CI tạm chỉ chạy tay (`workflow_dispatch`); test chạy ở local bằng `tools/playtest/run-tests.sh` (`chore/ci-manual`).

## 2026-12-24

Source đầy đủ (game server, login server, DB) lần đầu chạy được trên máy local và được test tự động.

### Bảo mật

- **B01** `-91`: tài khoản thường dịch chuyển miễn phí tới mọi boss. Giờ server chỉ nhận lựa chọn từ danh sách boss mà chính nó vừa gửi; chat `boss` chỉ admin dùng được (`fix/exploits`).
- **B02**: xóa lệnh chat `nnvquanct` mà người chơi nào cũng dùng được để nhảy nhiệm vụ (`fix/exploits`).
- **B03** `-7`: bỏ qua tọa độ nằm ngoài map, không lưu tọa độ đó vào DB nữa. Chưa kiểm tra tốc độ di chuyển (`fix/exploits`).
- **B04** `-30` sub 64: người chơi thường mở được menu ban hoặc phát đệ tử cho bất kỳ ai. Giờ chỉ admin dùng được (`fix/admin-menu-auth`).
- **B20** `-76`: nhận thưởng thành tựu lặp lại được, ra hồng ngọc vô hạn. Giờ mỗi thành tựu chỉ nhận một lần (`fix/packet-validation`).

### Sửa lỗi

- **B05**: nhiệm vụ 3.1 "Đi khám phá vật thể lạ" chỉ tới map 39/40/41, không có đường vào. Giờ chỉ tới map 42/43/44, nơi có vật phẩm (`fix/quest-3-1-map`).
- **B07, B08**: thêm cột `account.isUseMaBaoVe`, `account.ruby` và hàm `split_str`. Login server đọc lại trạng thái mã bảo vệ. DB cũ cần chạy `db/migrations/2026-12-24-account-columns-split-str.sql` (`data/db-missing-schema`).
- **B09**: gói đăng ký `42` không còn ném `EOFException` khi client gửi thiếu trường. Đăng ký từ client vẫn chưa chạy được (`fix/exploits`, `7f504109`).
- **B10**: bỏ popup "Máy chủ đang được YTB KhanhDTK phát triển…" khi đăng nhập. Bảng `alert` để trống thì không hiện popup (`fix/exploits`).
- **B11-B18, B22**, các lỗi khi client gửi gói tin sai:
  - kiểm tra `player` null với các gói gửi trước khi đăng nhập;
  - kiểm tra index, độ dài mảng (`-81`, `-113`, `-76`);
  - thêm các `break` bị thiếu;
  - gói bị cắt ngắn được bỏ qua, không ghi thành lỗi server;
  - `Session.login` không còn khóa việc đăng nhập lại;
  - lệnh admin `baotri_<phút>` chạy được trở lại;
  - `PlayerDAO` không còn NPE trong `finally`.

  Fuzz 255 mã lệnh: số dòng lỗi server giảm từ 58 xuống 0 (`fix/packet-validation`).
- **B21**: đổi thư mục `resources/KhanhDTK` thành `resources/khanhdtk` cho khớp code. Trên Linux, 12 đường dẫn trước đây không đọc được (`fix/linux-paths`).
- `regisAccount` lấy connection riêng từ pool, không đóng connection dùng chung của server nữa (`7f504109`).

### Build và cấu trúc

- Sắp lại thư mục: `server/game`, `server/login`, `db/`, `client/`, `docs/`, `tools/` ([ADR 0001](https://github.com/ndtien142/duanmahihi-docs/blob/main/tracking/decisions/0001-cau-truc-va-build-maven.md)).
- Build bằng `mvn package` ở thư mục gốc, ra `target/game-server.jar` và `target/login-server.jar`. Không commit jar nữa. Bỏ BOM ở `CombineServiceNew.java`, vì BOM làm source không build được.
- `.gitignore` bỏ qua file build, log, file IDE, bản build client và các thư mục Unity.
- Tạo nhánh `develop` làm nhánh tích hợp, mọi PR vào đây.

### Test

- `tools/playtest/PlayBot.java`: bot đăng nhập, tạo nhân vật, làm nhiệm vụ chính, tái hiện các lỗ hổng.
- `tools/playtest/FuzzBot.java`: gửi mọi mã lệnh với dữ liệu sai, trước và sau khi đăng nhập.
- `tools/playtest/run-tests.sh`: chạy toàn bộ test bằng một lệnh, thoát với mã 1 khi có lỗi.
- `.github/workflows/integration.yml`: chạy `run-tests.sh` cho các PR, với MariaDB 10.11.
- `tools/check_assets.py`: liệt kê icon DB dùng mà không có ảnh, ghi vào `docs/debug/missing-icons.md`.

### Asset

- Chép từ `main` sang các icon mà `develop` không có: x1 2.389, x2 2.423, x3 635, x4 1.290. Không ghi đè file nào đã có.
- Chép `Client Assest/` từ `main` vào `client/assets/` (1.666 file).
- Vẫn còn thiếu ở mỗi zoom khoảng 70 icon item và 579-861 icon part, xem `docs/debug/missing-icons.md` (`asset/restore-from-main`).

### Tài liệu

- README ở thư mục gốc và README cho từng thư mục, kèm `CONTRIBUTING.md`, `CONVENTIONS.md`, PR template.
- `docs/debug/BUGS.md` (B01-B24) và `docs/debug/PLAYTEST.md`.

### Còn tồn

- **B23**: nhiều DAO đóng connection dùng chung (try-with-resources với `getConnectionFor...`).
- **B06**: nhân vật mới bắt đầu ở nhiệm vụ 20.
- **B09**: đăng ký từ client chưa chạy.
- **B03**: chưa kiểm tra tốc độ di chuyển.
- **B24**: còn thiếu asset.
