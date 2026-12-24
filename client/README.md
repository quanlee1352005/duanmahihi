# client/

Thư mục dành cho source client Unity. Source sẽ được đưa vào đây khi nhánh client sẵn sàng.

Hiện mới chỉ có bản build (`Mod Local.rar`, Unity IL2CPP, giải nén ra khoảng 250 MB). Bản build không commit vào git, vì `.gitignore` đã bỏ qua `client/**/*.rar`. Bản build để phát hành sẽ được đưa lên GitHub Releases.

Client kết nối tới `127.0.0.1:14445`. Địa chỉ này đang được nhúng sẵn trong bản build.

Khi đưa source Unity vào, chỉ commit `Assets/`, `Packages/`, `ProjectSettings/`. `.gitignore` đã bỏ qua sẵn `Library/`, `Temp/`, `Build/`, `Logs/`, `obj/`, `UserSettings/`.
