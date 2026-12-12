# zauctionhouse 1.5.0 · Paper 26.x · Java 25

Bản duyệt từ mã nguồn 1.2.3 tại a3a1371, đối chiếu JAR 1.4.0. Không cài cùng bản cũ.

## Nâng cấp và quay lại

1. Dừng máy chủ, sao lưu JAR và toàn bộ thư mục plugins/zauctionhouse, gồm tệp WAL nếu có. Với MySQL, sao lưu database bằng công cụ của máy chủ.
2. Thử trên máy chủ tách biệt với bản sao dữ liệu. Chỉ giữ zauctionhouse-1.5.0.jar trong plugins cho plugin này. Giữ nguyên tên, ID và vật liệu của các loại tiền đang có giao dịch.
3. Kiểm tra item cũ có tên, lore, enchant, thành phần tùy chỉnh. Dùng hai tài khoản thử mua cùng lúc, đóng GUI khi bán, nhận khi túi đầy, thoát giữa giao dịch và khởi động lại. Kiểm tra log, số dư và hộp nhận của cả hai.
4. Để quay lại, dừng server và phục hồi đồng bộ JAR, database, thư mục cấu hình cùng thời điểm. Dữ liệu vật phẩm mới dùng tiền tố nbt: mà bản cũ không đọc được. Không phục hồi đè lên giao dịch mới chưa đối soát.

## Sử dụng

- /ah mở chợ. /ah filter lọc theo khoáng sản. Nút sắp xếp đổi giữa mới nhất, giá tăng và giá giảm.
- /ah sell rồi nhấn vào vật phẩm trong túi để đăng cả chồng. Chỉ dùng khoáng sản thường trong kho đồ chính để trả tiền.
- /ah mine xem tin đang hoạt động. /ah history xem lịch sử đăng của mình.
- /claim xem chi tiết và nhận. /claim all cần cả auctionhouse.claim và auctionhouse.claimall. Khi túi đầy, dọn chỗ rồi nhận lại.
- /ah admin, /ah stats, /ah inspect <tên>, /ah backup (SQLite), /ah cleanup và /ah reload. Đổi kết nối database cần khởi động lại. Không tự chuyển dữ liệu SQLite sang MySQL.
- PlaceholderAPI tùy chọn. %auctionhouse_active_listings%, %auctionhouse_my_listings%, %auctionhouse_my_pending% có thể hiện 0 trong lần nạp đầu.

## Build và kiểm thử

Dùng JDK 25 và Maven, chạy mvn clean package trong thư mục chứa pom.xml. Đầu ra target/zauctionhouse-1.5.0.jar. Để chạy kiểm tra SQLite với Maven, dùng mvn test-compile exec:java -Dexec.mainClass=dev.ahs.database.AuctionRegression -Dexec.classpathScope=test.

Bản JAR được biên dịch ngoại tuyến bằng javac --release 25 với Paper 26.1.2.build.74-stable, biên dịch kiểm tra thêm 26.2.build.135-stable. Đóng gói SQLite 3.54.1.0 và MySQL Connector/J 8.4.0. SHA-256 của bản đã kiểm tra là 30FBBC6A5F2DAA47B21BAEC73D73B360CEB453218AC4DCB8D390AD24D698BBC0.

21 kiểm tra SQLite đạt, gồm tranh mua 16 yêu cầu, lỗi ghi khoản trả người bán, nhận lặp, quyền sở hữu, giới hạn, hết hạn, lọc và sao lưu WAL. Chưa chạy Maven, server, client, MySQL thật hoặc chuyển database thật từ 1.4.0. Không đảm bảo giao dịch nguyên tử giữa kho đồ Minecraft và SQL khi tiến trình bị dừng đột ngột. Đối soát giao dịch dở dang sau sự cố trước khi mở lại chợ.
