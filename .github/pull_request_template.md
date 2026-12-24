## Làm gì

<!-- Tóm tắt thay đổi trong 1-3 câu -->

## Vì sao

<!-- Lý do, link issue nếu có -->

## Thay đổi chính

-

## Test thế nào

<!-- Các bước đã chạy: mvn package, chạy login + game server, vào game thử, PlayBot / FuzzBot... -->

## Ảnh hưởng dữ liệu / asset

<!-- Bảng SQL, id bị đổi, câu lệnh cần chạy trên DB đang chạy, thư mục asset bị đổi. Ghi "Không" nếu không có -->

## Rollback

<!-- Revert commit này có đủ không? Có cần chạy lại SQL hay xóa dữ liệu nào không? -->

## Checklist

- [ ] Branch tạo từ `develop` mới nhất, PR vào `develop`
- [ ] `mvn package` pass
- [ ] Không commit `target/`, jar, log, mật khẩu, token
- [ ] Gói tin từ client đã kiểm tra `player` null, index, độ dài, quyền (xem CONVENTIONS.md)
- [ ] `tools/playtest/run-tests.sh` pass
- [ ] Đã thêm dòng vào `CHANGELOG.md` (mục Chưa phát hành)
- [ ] Đã tự chạy thử
