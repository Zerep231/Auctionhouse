# zauctionhouse 1.7.0 · Paper 26.x · Java 25

Bản duyệt nâng cấp từ 1.6.0 tại 2b52b02. Xem [API cho plugin khác](API.md). Không cài cùng bản cũ.

## Thao tác mới trong 1.7.0

- Nhấn chuột phải vào hộp Shulker ở phần trên của menu đấu giá để xem 27 ô theo đúng thứ tự. Nhấn mũi tên dưới cùng bên trái để trở về. Nhấn trái ở chợ vẫn mở xác nhận mua. Không thể mua hay nhận vật phẩm từ trong màn hình xem hộp.
- Quyền auctionhouse.preview.shulker mặc định bật. Người bán có thể kiểm tra hộp trước khi xác nhận. Đóng màn hình lúc đang chọn hàng hủy thao tác và trả lại vật phẩm đang giữ.
- Chỉ hiển thị nội dung nằm trực tiếp trong dữ liệu hộp. Hộp liên kết kho ngoài do plugin khác quản lý có thể không hiển thị. Không tạo vật phẩm từ bảng loot. Hộp lồng hoặc hộp có vật phẩm bị cấm trực tiếp bị chặn khi đăng bán. Quyền bypass.blacklist chỉ bỏ qua danh sách vật liệu.
- Nhấn biểu tượng thống kê ở đầu chợ hoặc gõ /ah me để xem tin đang bán, khoản chờ nhận, số tin đã bán và đã mua. Thu chi tính theo từng khoáng sản, bao gồm cả khoản đã bán nhưng chưa nhận.
- Thêm thứ tự cũ nhất. Chuột phải vào sắp xếp để về mới nhất hoặc vào bộ lọc để bỏ lọc.
- Tham khảo thao tác [AxAuctions](https://docs.artillex-studios.com/axauctions.html). Không yêu cầu cài AxAuctions.

## Nền tảng từ 1.6.0

- Giao dịch mua và đăng bán ghi biên nhận cùng transaction. Khi mất phản hồi COMMIT, plugin kiểm tra lại biên nhận trước khi quyết định. Một lỗi đóng kết nối sau COMMIT không kích hoạt hoàn tiền.
- Mỗi lần nhận có mã riêng và đối chiếu lại dữ liệu trong database. Một yêu cầu cũ không thể mở khóa lần nhận mới. Nếu túi đầy hoặc người chơi rời server trước khi giao, plugin thử trả mục về hộp nhận.
- Xác nhận mua, bán và nhận qua màn hình riêng. Giữ lore gốc, chặn thao tác lặp trong lúc chờ và kiểm tra các ô giao diện trùng nhau.
- Chỉ lưu tạm trang chợ công khai trong tối đa 2 giây. Nút làm mới bỏ qua bản lưu. Dữ liệu hộp nhận được đọc từ database.
- API Bukkit cung cấp số liệu bất đồng bộ, mở menu và sự kiện giao dịch. Không cần chạy dịch vụ web.

## Nâng cấp và quay lại

1. Dừng máy chủ, sao lưu JAR và toàn bộ thư mục plugins/zauctionhouse, gồm tệp WAL nếu có. Với MySQL, sao lưu database bằng công cụ của máy chủ.
2. Thử trên máy chủ tách biệt với bản sao dữ liệu. Chỉ giữ zauctionhouse-1.7.0.jar trong plugins cho plugin này. Giữ nguyên tên, ID và vật liệu của các loại tiền đang có giao dịch.
3. File gui.yml cũ được giữ lại. Nếu muốn toàn bộ tiêu đề mặc định mới, sao lưu rồi đổi tên gui.yml cũ trước khi thử.
4. Kiểm tra item cũ có tên, lore, enchant, thành phần tùy chỉnh. Dùng hai tài khoản thử mua cùng lúc, đóng GUI khi bán, nhận khi túi đầy, thoát giữa giao dịch và khởi động lại. Kiểm tra log, số dư và hộp nhận của cả hai.
5. Để quay lại, dừng server và phục hồi đồng bộ JAR, database, thư mục cấu hình cùng thời điểm. Dữ liệu vật phẩm mới dùng tiền tố nbt: mà bản cũ không đọc được. Không phục hồi đè lên giao dịch mới chưa đối soát.

## Sử dụng

- /ah mở chợ. /ah filter lọc theo khoáng sản. Nút sắp xếp đổi giữa mới nhất, giá tăng và giá giảm.
- /ah sell rồi nhấn vào vật phẩm trong túi để đăng cả chồng. Có thể dùng /ah sell hand để chọn nhanh đồ đang cầm. Chọn khoáng sản, nhấn giấy rồi gõ /ah price 128 trong 60 giây để đặt tổng giá 128 cho cả chồng. Xem lại trước khi xác nhận. Dùng /ah để hủy. Chỉ dùng khoáng sản thường trong kho đồ chính để trả tiền.
- /ah mine xem tin đang hoạt động. /ah history xem lịch sử đăng của mình.
- /claim xem chi tiết và nhận. /claim all cần cả auctionhouse.claim và auctionhouse.claimall. Khi túi đầy, dọn chỗ rồi nhận lại.
- /ah admin, /ah stats, /ah inspect <tên>, /ah backup (SQLite), /ah cleanup và /ah reload. Đổi kết nối database cần khởi động lại. Không tự chuyển dữ liệu SQLite sang MySQL.
- PlaceholderAPI tùy chọn. %auctionhouse_active_listings%, %auctionhouse_my_listings%, %auctionhouse_my_pending% có thể hiện 0 trong lần nạp đầu.

## Đối soát khi mất điện hoặc mất kết nối

Khi có cảnh báo giao dịch chưa xác định, giữ lại log và sao lưu database. Bảng auction_receipts lưu token, operation, actor, entity_id và created_at theo mili giây Unix. LIST và BUY dùng ID tin bán. CLAIM dùng ID mục giao nhận. Trước khi can thiệp, kiểm tra bảng deliveries, listings, dữ liệu người chơi và logs/auction-audit.log. CLAIM còn treo có thể đã giao đồ trước khi server dừng. Tránh phát lại tự động. /ah cleanup giữ các mục này và thu dọn biên nhận LIST, BUY cũ hơn 7 ngày.

## Build và kiểm thử

Chạy mvn clean package từ thư mục gốc trên JDK 25. JAR nằm tại target/zauctionhouse-1.7.0.jar. Có thể chạy từng lớp kiểm tra bằng Maven, ví dụ
```sh
mvn test-compile exec:java -Dexec.mainClass=dev.ahs.database.AuctionRegression -Dexec.classpathScope=test
```
Các lớp khác gồm dev.ahs.gui.PriceSmoke, dev.ahs.gui.SortSmoke dev.ahs.gui.ContractSmoke và dev.ahs.util.ShulkerSmoke.

JAR bàn giao được biên dịch ngoại tuyến bằng javac --release 25 với Paper 26.1.2.build.74-stable, kiểm tra biên dịch thêm 26.2.build.135-stable. JAR gọn dùng driver JDBC đi kèm Paper. Đã kiểm tra với SQLite 3.49.1.0 và MySQL Connector/J 9.2.0 từ Paper 26.2. Bản server tùy chỉnh đã loại bỏ JDBC cần cung cấp lại driver phù hợp. Kiểm tra 39 tình huống SQL, 14 trường hợp giá, sắp xếp và gom tin, YAML và hợp đồng API. Chưa chạy Maven, server, client, MySQL thật hoặc nâng cấp dữ liệu server thật. Kho đồ Minecraft và SQL không cùng một transaction. Vẫn cần đối soát nếu tiến trình bị dừng đột ngột.

### Mô phỏng giao diện

qa/MockCheck.java là bài kiểm tra độc lập dùng MockBukkit v26.1.2 4.115.0 và JDK 25. Chạy bằng Java source launcher với JAR đã build, Paper API, MockBukkit và các phụ thuộc trên classpath. Đã nạp plugin, kiểm tra hộp trống và hai dạng lưu, bảo toàn ô trống, chuột phải, tám kiểu nhấn, kéo thả, quay lại, vật liệu cấm và hoàn đúng một hộp khi hủy bán. Mô phỏng kiểm tra sự kiện bị hủy, không thay thế thử nghiệm client thật.

SHA-256 của bản JAR kiểm thử ngoại tuyến là `6276ac88feeef1d1bbc5159140bb4fccf0037defee0715f928f418de1d274dc7`.
