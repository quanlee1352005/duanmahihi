# Quy ước code

Áp dụng cho code mới và code bạn đang sửa. Không cần sửa lại cả file cũ cho đúng quy ước. Cứ làm đúng ở những dòng bạn đụng tới.

## File

- Java 17, encoding **UTF-8 không BOM**. File có BOM làm `javac` lỗi `illegal character: '\ufeff'`.
- Thụt lề 4 dấu cách, không dùng tab.
- Giữ cấu trúc package có sẵn trong `nro.*`:
  - `server`: mạng, Controller
  - `services`: logic
  - `models`: dữ liệu game
  - `jdbc/daos`: truy cập DB
  - `consts`: hằng số
- Tên class viết `PascalCase`, method và biến viết `camelCase`, hằng số viết `UPPER_SNAKE`. Có thể đặt tên bằng tiếng Việt không dấu cho khái niệm của game (`doiQua`, `hoiSinh`) nếu tiếng Anh khó hiểu hơn.
- Comment chỉ giải thích **vì sao**, một dòng là đủ. Code đã tự nói được nó làm gì thì không cần comment.

## Gói tin từ client: không tin bất cứ thứ gì

Client có thể gửi bất kỳ byte nào. Mỗi `case` trong `Controller.onMessage` và mọi hàm nhận `Message` phải:

1. **Kiểm tra `player != null`** trước khi dùng. Client có thể gửi gói tin trước khi đăng nhập.
2. **Kiểm tra mọi index, độ dài, số lượng** client gửi lên: `0 <= index < size`, `length >= 0` và có giới hạn trên, `quantity > 0`.
3. **Kiểm tra quyền ở server.** Chức năng admin phải tự kiểm tra `player.isAdmin()`. Không được dựa vào việc client không hiển thị menu.
4. **Kiểm tra trạng thái do server đặt.** Ví dụ: chỉ nhận lựa chọn từ danh sách mà server vừa gửi (xem `IDMark.bossChoices`).
5. Tọa độ và vị trí phải nằm trong map (`0..mapWidth`, `0..mapHeight`).

Không thêm lệnh chat "cửa sau" cho người chơi thường. Lệnh thử nghiệm phải đặt trong khối `isAdmin()`.

## Lỗi

- Không viết `catch` rỗng. Ít nhất gọi `Log.error(Class, e)`, để lỗi hiện ra trong `server/game/log/error.log`.
- Đọc gói tin thiếu trường thì báo cho client hoặc bỏ qua. Không để `EOFException` bay lên tới `Controller`.

## Database

- `DBService.gI().getConnectionForGame()` (và các hàm `getConnectionFor...`) trả về **connection dùng chung** của cả server. Gọi `close()` trên nó không có tác dụng (proxy bỏ qua), nên dùng try-with-resources cũng không sao. Nhưng đừng đổi trạng thái của nó (`setAutoCommit`, transaction), vì luồng khác đang dùng chung. Luôn đóng `PreparedStatement` và `ResultSet`.
- Cần connection riêng (giao dịch, truy vấn dài) thì dùng `DBService.gI().getConnection()`, tức là lấy từ pool Hikari, và đóng bằng try-with-resources.
- Luôn dùng `PreparedStatement` với tham số `?`, không cộng chuỗi SQL.
- Đổi schema thì sửa luôn `db/ngocrong.sql` trong cùng PR.

## Build và chạy

- Build bằng `mvn package` ở thư mục gốc. Không commit jar.
- Đường dẫn file của server là tương đối theo thư mục chạy (`server/game/`). File dữ liệu mới đặt trong `resources/`.

## Kiểm thử

- Sửa gói tin hoặc gameplay: chạy bot `tools/playtest/PlayBot.java` hoặc vào game thử.
- Sửa chỗ xử lý gói tin: chạy `FuzzBot.java` và kiểm tra `error.log` không có exception mới.
- Sửa lỗi bảo mật: thêm một bước tái hiện vào bot (xem `exploitChecks` trong `PlayBot`), để lỗi không quay lại.
