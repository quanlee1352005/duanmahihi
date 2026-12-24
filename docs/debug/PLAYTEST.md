# Chơi thử từ tài khoản mới — 24/12/2026

- Tài khoản test: `playtest01` / `123456`, tạo trực tiếp trong DB local, `is_admin=0`.
- Nhân vật: `botdau01`, Trái Đất (gender 0), tóc 64.
- Người chơi là bot `tools/playtest/PlayBot.java`. Bot làm theo nhiệm vụ server gửi (cmd 40/41/43):
  - đi map theo đồ thị waypoint lấy từ `map_template`;
  - nói chuyện với NPC, mở rương, thu hoạch và ăn đậu thần;
  - đánh quái, nhặt đồ;
  - chết thì về nhà rồi ăn đậu.

## Kết quả

Bot đi được từ nhiệm vụ 0 đến **nhiệm vụ 4.1**, chơi tổng cộng khoảng 25 phút qua 6 lượt chạy.

| Nhiệm vụ | Bước | Kết quả | Ghi chú |
|----------|------|---------|---------|
| — | Tạo nhân vật | OK | Nhân vật mới bắt đầu ở **nhiệm vụ 20**. Lượt 2 trở đi đặt lại `data_task=[0,0,0]` để test từ đầu (lỗi B06). |
| 0 Nhiệm vụ đầu tiên | Di chuyển tới mũi tên chỉ dẫn | OK | |
| | Đi đến nhà ông Gôhan | OK | Map 39 sang map 21 |
| | Nói chuyện với ông Gôhan | OK | |
| | Mở rương đồ | OK | |
| | Thu hoạch đậu thần | OK | Được 5 hạt |
| | Báo cáo | OK | |
| 1 Tập luyện | Đánh ngã 5 mộc nhân | OK | Map 0 Làng Aru |
| | Báo cáo | OK | |
| 2 Tìm thức ăn | Thu thập 10 đùi gà | OK | Map 1. Khủng long rơi đùi gà 100%. Không ăn đậu thì nhân vật chết sau khoảng 4 con. |
| | Báo cáo | OK | |
| 3 Sao băng | Sử dụng tiềm năng | OK | |
| | Đi khám phá vật thể lạ | **LỖI B05** | Nhiệm vụ chỉ tới map 39 nhưng không có đường vào. Đi map 42 thì xong. |
| | Báo cáo | OK | |
| 4 Thử thách | Đánh 3 khủng long mẹ | OK | Map 2, chết 2 lần |
| | Đánh 3 lợn lòi mẹ | Dừng | Phải đi tàu vũ trụ sang Namek (map 9/11/12), bot chưa làm được việc này. Đây là giới hạn của bot, không phải lỗi server. |

## Server trong lúc chơi

- Không có exception nào trong `server/game/log/error.log` hay stdout của server suốt các lượt chơi.
- Đăng nhập lại nhanh dưới 2 giây thì bị AntiLogin chặn, đúng như thiết kế.

## File log

- `playtest-bot-run1.log`: nhân vật mới bắt đầu ở nhiệm vụ 20.
- `playtest-bot-run2.log`: nhiệm vụ 0 → 2, kẹt ở 4/10 đùi gà vì nhân vật chết, bản bot này chưa xử lý chết.
- `playtest-bot-run3-antilogin.log`: bị AntiLogin chặn.
- `playtest-bot-run4-death.log`: chết liên tục vì hồi sinh với 1 HP mà không ăn đậu.
- `playtest-bot-run5.log`: nhiệm vụ 2 → 3.1, lỗi B05.
- `playtest-bot-run6.log`: nhiệm vụ 3.1 → 4.0. Kẹt vì bot chưa biết map của khủng long mẹ.
- `playtest-bot.log`: nhiệm vụ 4.0 → 4.1, dừng ở bước cần tàu vũ trụ.
- `exploit-check.log`: chứng minh B01, B02, B03.
- `fuzz-bot.log`, `fuzz-errors.tsv`, `server-errors-fuzz.log`: bài test lệnh (B11–B18).
