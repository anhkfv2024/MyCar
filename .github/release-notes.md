# myCar v1.2.30

Ẩn hoàn toàn thanh tiêu đề `ChromeBar` (`44.dp`) của **mọi ứng dụng Android Auto** (Vietmap Live, Google Maps, Waze…) khi hiển thị trên **trang Home** cũng như ở **màn hình toàn màn hình**.

## Thay đổi chính
- **Ẩn thanh tiêu đề ứng dụng trên trang Home (`HomePager.kt`):**
  - Truyền `embedded = true` vào `CarAppStage(...)` trong `AppPart` để loại bỏ thanh đen **`VIETMAP LIVE Feed`** (`44.dp`) và trả lại trọn vẹn chiều cao cho ứng dụng.
  - Gỡ bỏ khung `Box` trong suốt phía trên (tránh nuốt chạm vào vùng đầu của bản đồ/app; vẫn chỉnh trang bằng nút `✎` khi chuyển trang hoặc trong Cài đặt).
- **Ẩn thanh tiêu đề ở màn app toàn màn hình (`CarUi.kt`):**
  - Truyền `embedded = true` vào `CarAppStage(...)` trong `BrowseAppScreen` để app chiếm toàn bộ diện tích màn hình.
  - Thêm `CollapsibleTileControls` (`‹`) ở mép giữa bên phải để bung nút **Back** (`CarServices.browse.backPressed()`) và **Thoát/Đóng** khi cần, tự thu gọn sau 4 giây.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.29` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
