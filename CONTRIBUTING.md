# Hướng dẫn đóng góp

Mục tiêu: mỗi thay đổi đi qua một Pull Request rõ ràng để dễ review và dễ rollback.

## 1. Quy tắc chính

- **Không push thẳng vào `main`.** Mọi thay đổi vào `main` đều qua PR.
- **Một tính năng, một branch, một PR.** Không gộp nhiều việc không liên quan vào cùng PR.
- **PR phải có description** theo template (tự hiện khi mở PR).
- Trước khi làm việc mới, nói trong nhóm hoặc tạo issue để tránh hai người sửa cùng chỗ.

## 2. Đặt tên branch

```
<loại>/<tên-ngắn>
```

| Loại | Dùng khi | Ví dụ |
|---|---|---|
| `feat/` | Tính năng mới | `feat/login`, `feat/shop-santa` |
| `fix/` | Sửa lỗi | `fix/ws-disconnect` |
| `data/` | Sửa SQL, INI, JSON (item, shop, NPC, map) | `data/item-options` |
| `asset/` | Thêm/sửa ảnh, âm thanh, font | `asset/monster-x4` |
| `docs/` | Tài liệu | `docs/setup-db` |
| `chore/` | Build, config, dọn dẹp | `chore/gitignore` |

## 3. Quy trình

```bash
git switch main
git pull
git switch -c feat/ten-tinh-nang
# code, commit
git push -u origin feat/ten-tinh-nang
# mở PR vào main trên GitHub, điền template
```

1. Branch luôn tạo từ `main` mới nhất.
2. Nếu `main` có thay đổi trong lúc làm: `git pull --rebase origin main` rồi xử lý conflict ở branch của mình.
3. Ít nhất 1 người khác review trước khi merge.
4. Merge bằng **Squash and merge**: mỗi PR thành 1 commit trên `main`, rollback bằng `git revert <commit>`.
5. Merge xong thì xóa branch.

## 4. Commit message

Theo [Conventional Commits](https://www.conventionalcommits.org/):

```
<loại>(<phạm vi>): <mô tả ngắn>
```

Ví dụ: `feat(server): doc port tu appsettings`, `data(shop): them item Santa`, `fix(ws): ngat ket noi khi goi tin loi`.

Phạm vi gợi ý: `server`, `ws`, `db`, `shop`, `npc`, `map`, `item`, `monster`, `icon`.

## 5. Không commit

- `bin/`, `obj/` (đã có trong `.gitignore`)
- Mật khẩu database, token, file `.env`
- File tạm của IDE (`.vs/`, `*.user`)

## 6. Data và asset

- Sửa SQL: ghi rõ bảng và id bị đổi trong PR.
- Thêm asset: thêm đủ các tầng `x1..x4`, hoặc ghi rõ tầng nào còn thiếu.
- Không đổi tên thư mục có sẵn (`Client Assest`, `Dowloading`...) khi chưa kiểm tra code nào đọc đường dẫn đó.
- PR asset lớn (hàng nghìn file) nên tách riêng, không trộn với PR code.
