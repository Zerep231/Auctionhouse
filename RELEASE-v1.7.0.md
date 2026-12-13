## zAuctionHouse 1.7.0 • Paper 26.x và Java 25

- Nhấn chuột phải vào hộp Shulker trong chợ để xem 27 ô. Mũi tên đưa bạn trở lại màn hình trước. Quyền `auctionhouse.preview.shulker` được bật mặc định.
- Dùng `/ah me` để xem tin đang bán, khoản chờ nhận và thu chi theo từng loại khoáng sản.
- Thêm sắp xếp tin cũ nhất. Nhấn chuột phải để đặt lại bộ lọc hoặc thứ tự.
- Cải thiện xử lý giao dịch đồng thời, nhận đồ trùng và khôi phục khi mất phản hồi từ cơ sở dữ liệu.

- JAR gọn 134 KB dùng driver SQLite và MySQL có sẵn trên Paper.

### Cài đặt

Dừng server và sao lưu dữ liệu trước khi nâng cấp. Thay JAR cũ bằng `zauctionhouse-1.7.0.jar` trong thư mục `plugins/`. Giữ nguyên ID khoáng sản đang dùng. Nên thử trên bản sao server trước khi triển khai.

Đã biên dịch với Paper API 26.1.2 và 26.2, kiểm tra SQLite và mô phỏng thao tác bằng MockBukkit. Chưa thử trên server thật hoặc MySQL thật. Hộp liên kết với kho ngoài có thể không hiện nội dung.

SHA-256 của JAR `6276ac88feeef1d1bbc5159140bb4fccf0037defee0715f928f418de1d274dc7`.