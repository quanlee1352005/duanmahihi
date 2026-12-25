# server/game: Game server

Server chính, chạy bằng Java 17. Client kết nối vào cổng **14445**. Main class là `nro.server.ServerManager`. Lúc khởi động, server nạp toàn bộ dữ liệu từ DB vào RAM, rồi xác thực đăng nhập qua login server (cổng 3105).

## Có gì

| Đường dẫn | Nội dung |
|---|---|
| `src/main/java/nro/` | Toàn bộ source (khoảng 420 file), xem bảng package bên dưới |
| `pom.xml` | Build ra `target/game-server.jar` (đã gộp sẵn thư viện) |
| `run.bat` | Chạy jar đã build. Server cũng tự gọi file này khi tự khởi động lại sau bảo trì |
| `resources/config/server.properties` | Cấu hình chính: cổng, DB, tên server, sự kiện, giới hạn người chơi |
| `resources/config/game.properties` | Bật/tắt siêu thị, hành tinh ngục tù |
| `resources/map/` | Dữ liệu tile của 176 map, đặt tên theo id map |
| `resources/normal/` | Ảnh và dữ liệu gửi cho client, chia theo zoom 1-4: `image/`, `data/`, `effect_data/`, `monster_data/`, `ibn.json` (khoảng 57.700 file) |
| `resources/khanhdtk/` | Dữ liệu riêng của bản server này: `img_by_name/`, `effdata/`, `mob/`, `map/` (vật trang trí map), `reward.data`, `menunpc.txt`, `update_data/` |
| `resources/bg_data/` | Dữ liệu nền map |
| `Eff/` | Hiệu ứng skill: `effect/x1..x4`, `effdata/x1..x4` |
| `mob/` | Dữ liệu quái theo zoom (`mob/x1..x4`) |
| `log/` | `error.log` lúc chạy (không commit) |

Server đọc mọi đường dẫn trên **tương đối theo thư mục chạy**, nên phải chạy từ `server/game/`.

## Package trong `nro/`

| Package | Làm gì |
|---|---|
| `server` | Khởi động (`ServerManager`), nhận gói tin (`Controller.onMessage`), cấu hình (`Manager`), bảo trì tự động |
| `server/io` | Socket: `Session`, `MessageCollector` (đọc), `MessageSender` (ghi), mã hóa XOR |
| `login` | Kết nối tới login server |
| `services` | Logic game: `Service`, `PlayerService`, `SkillService`, `TaskService` (nhiệm vụ), `ClanService`, `PetService`, `ShopService`, `ItemMapService`, … |
| `services/func` | Chức năng: `UseItem`, `CombineServiceNew` (ép/nâng cấp đồ), `ChangeMapService`, `Input`, giao dịch, vòng quay |
| `models/player` | Người chơi, đệ tử, hành trang, chỉ số (`NPoint`), `IDMark` (trạng thái menu đang mở) |
| `models/map` | Map, zone, waypoint, vật phẩm trên map, phó bản (`dungeon`), Đại hội võ thuật, Võ đài sinh tử, Mabu war |
| `models/boss` | Khoảng 25 boss đang bật (`BossFactory`), mỗi nhóm boss là một package con |
| `models/npc` | NPC và menu (`NpcFactory`, khoảng 47 NPC) |
| `models/mob`, `skill`, `item`, `clan`, `task`, `shop`, `kigui`, `pvp` | Dữ liệu game theo từng nhóm |
| `jdbc` | `DBService` (connection), `daos/` (`PlayerDAO`, `AccountDAO`, …) |
| `consts` | Hằng số: `Cmd` (mã lệnh gói tin), `ConstNpc`, `ConstMob`, `ConstTask`, `ConstMap`, … |
| `event` | Khung sự kiện (đang tắt, xem `docs/debug/BUGS.md`) |
| `netty` | HTTP API admin cổng 8181 (đang bị comment toàn bộ) |
| `manager`, `noti`, `card`, `attr`, `power`, `dialog`, `resources`, `data`, `utils` | Top, thông báo, thẻ, thuộc tính, giới hạn sức mạnh, hội thoại, gửi tài nguyên, tiện ích |

## Cấu hình hay chỉnh (`server.properties`)

| Khóa | Ý nghĩa |
|---|---|
| `server.port` | Cổng game, mặc định 14445 |
| `server.db.ip`, `server.db.port`, `server.db.name`, `server.db.us`, `server.db.pw` | Kết nối DB |
| `server.sv1` | Tên:IP:cổng gửi cho client trong danh sách server |
| `server.maxplayer`, `server.maxperip` | Giới hạn người chơi tổng và mỗi IP |
| `server.expserver` | Hệ số kinh nghiệm |
| `server.event` | Sự kiện đang chạy: 1 Halloween, 2 20/11, 3 Noel, 4 Tết, 5 8/3 |
| `login.host`, `login.port` | Địa chỉ login server, mặc định `127.0.0.1:3105`. Ghi đè cổng khi chạy: `-Dlogin.port=3106` |
| `api.port`, `api.key` | Cho HTTP API admin (hiện chưa dùng) |
