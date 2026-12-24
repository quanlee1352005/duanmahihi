# tools/playtest

Các bot test nói chuyện thẳng với game server bằng giao thức game, không cần client Unity. Mỗi bot là một file Java, chạy trực tiếp bằng `java File.java`, không cần build.

| File | Làm gì |
|---|---|
| `PlayBot.java` | Đăng nhập, tạo nhân vật nếu chưa có, rồi tự làm nhiệm vụ chính: đi map theo waypoint, nói chuyện NPC, mở rương, đánh quái, nhặt đồ, ăn đậu. Truyền số phút = 0 thì bot chạy kiểm tra lỗ hổng, số phút < 0 thì kiểm tra admin dịch chuyển tới boss |
| `FuzzBot.java` | Gửi đủ 255 mã lệnh với dữ liệu rỗng và ngẫu nhiên, trước và sau khi đăng nhập. Exception thì đọc trong `server/game/log/error.log` |
| `maps.tsv` | Waypoint của từng map, xuất từ `map_template` |
| `mobs.tsv`, `mapmobs.tsv` | Tên quái và map có quái đó, xuất từ `mob_template` và `map_template` |

Lệnh chạy và cách đọc kết quả xem ở [docs/debug/README.md](../../docs/debug/README.md).

Khi DB đổi map hoặc quái thì xuất lại các file `.tsv`:

```sh
mysql -uroot -N channro -e "SELECT id, waypoints FROM map_template" > tools/playtest/maps.tsv
mysql -uroot -N channro -e "SELECT id, LOWER(NAME) FROM mob_template" > tools/playtest/mobs.tsv
mysql -uroot -N channro -e "SELECT id, mobs FROM map_template" > tools/playtest/mapmobs.tsv
```

**Chỉ chạy trên server local.** FuzzBot có thể làm hỏng dữ liệu của nhân vật test.
