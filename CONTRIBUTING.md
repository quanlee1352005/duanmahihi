# Hướng dẫn đóng góp

Mỗi thay đổi đi qua một Pull Request rõ ràng, để dễ review và dễ rollback.

## 1. Quy tắc chính

- **Không push thẳng vào `main` hay `develop`.** Mọi thay đổi đều đi qua PR.
- **Một việc, một branch, một PR.** Không gộp nhiều việc không liên quan vào một PR.
- **PR phải có description** theo template (template tự hiện ra khi mở PR).
- Trước khi bắt đầu việc mới, báo trong nhóm hoặc tạo issue để tránh hai người sửa cùng một chỗ.

## 2. Nhánh

| Nhánh | Vai trò |
|---|---|
| `main` | Bản ổn định, chỉ nhận merge từ `develop` khi phát hành |
| `develop` | Nhánh tích hợp, đích của mọi PR |
| `<loại>/<tên-ngắn>` | Nhánh làm việc, tạo từ `develop` |

| Loại | Dùng khi | Ví dụ |
|---|---|---|
| `feat/` | Tính năng mới | `feat/web-admin`, `feat/shop-santa` |
| `fix/` | Sửa lỗi | `fix/exploits`, `fix/register-packet` |
| `data/` | Sửa dữ liệu (SQL, item, shop, NPC, map) | `data/item-options` |
| `asset/` | Thêm hoặc sửa ảnh, âm thanh | `asset/effect-x4` |
| `client/` | Client Unity | `client/login-ui` |
| `docs/` | Tài liệu | `docs/setup-db` |
| `chore/` | Build, config, dọn dẹp | `chore/maven-build` |

## 3. Quy trình

```sh
git switch develop
git pull
git switch -c feat/ten-viec
# code, build, test, commit
git push -u origin feat/ten-viec
# mở PR vào develop trên GitHub, điền template
```

1. Branch luôn tạo từ `develop` mới nhất.
2. Nếu `develop` có thay đổi trong lúc bạn đang làm: chạy `git pull --rebase origin develop`, rồi xử lý conflict ngay trên branch của mình.
3. Trước khi mở PR:
   - Chạy `mvn package` và đảm bảo build pass.
   - Tự chạy login server và game server. Sửa gameplay thì vào game thử, hoặc chạy bot (`tools/playtest`).
4. Cần ít nhất 1 người khác review trước khi merge.
5. Merge bằng **Squash and merge**, để mỗi PR thành 1 commit trên `develop`. Muốn rollback thì dùng `git revert <commit>`.
6. Ghi một dòng vào `CHANGELOG.md`, mục **Chưa phát hành** (có thể ghi ngay trong PR).
7. Không xóa branch sau khi merge, để còn tra lại lịch sử.
8. Khi phát hành: mở PR từ `develop` vào `main`, đổi mục **Chưa phát hành** trong `CHANGELOG.md` thành phiên bản kèm ngày.

## 4. Commit message

Theo [Conventional Commits](https://www.conventionalcommits.org/):

```
<loại>(<phạm vi>): <mô tả ngắn>
```

- Loại: `feat`, `fix`, `data`, `asset`, `docs`, `chore`, `refactor`, `test`, `build`.
- Phạm vi: `game`, `login`, `db`, `client`, `tools`, `docs`, hoặc tên module nhỏ hơn như `npc`, `shop`, `boss`, `task`.
- Ví dụ: `fix(game): chặn -91 dịch chuyển tới boss`, `data(shop): thêm item Santa`.
- Phần thân commit giải thích **vì sao** thay đổi, không chỉ thay đổi những gì.

## 5. Không commit

- Bản build: `target/`, `*.jar`, bản build client (`.rar`, `.zip`). Bản build để phát hành thì đưa lên GitHub Releases.
- Log (`server/game/log/`), file IDE (`.idea/`, `*.iml`, `nbactions.xml`).
- Mật khẩu DB thật, key, token của server production.

## 6. Dữ liệu và asset

- Sửa DB: cập nhật `db/ngocrong.sql` trong cùng PR, và ghi rõ trong PR những bảng, id nào bị đổi. Nếu cần chạy SQL trên DB đang chạy, ghi luôn câu lệnh vào PR.
- Thêm asset: thêm đủ các tầng `x1..x4`, hoặc ghi rõ tầng nào còn thiếu.
- Không đổi tên thư mục có sẵn trong `server/game/` (`resources/`, `Eff/`, `mob/`) khi chưa kiểm tra những code nào đọc đường dẫn đó.
- PR asset lớn (hàng nghìn file) nên tách riêng, không trộn với PR code.
