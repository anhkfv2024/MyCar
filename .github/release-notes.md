# myCar v1.2.14

Hỗ trợ **YouTube fullscreen / zoom-fill tràn ô** và **gắn trực tiếp app bản đồ Android Auto gốc (như Vietmap Live)** vào các trang chia tab không cần Shizuku.

## Thay đổi chính
- **YouTube Web fullscreen & zoom-fill (`WebLocation.kt`, `WebApp.kt`):**
  - Bổ sung `onShowCustomView` / `onHideCustomView` cho `WebLocationChrome` để nút toàn màn hình của YouTube hoạt động trong ô chia tab.
  - Bổ sung chế độ **Zoom-Fill** (nút `⤢` trên cụm nút nổi góc trên phải) phóng video tràn viền kín 100% ô (`object-fit: cover`), ẩn thanh tiêu đề và viền đen 2 bên; bấm lại hoặc bấm `←` để quay về giao diện duyệt YouTube.
- **Cho phép app bản đồ Android Auto gốc trong trang chia tab (`HomePager.kt`, `CarPagesSettings.kt`):**
  - Thêm `Entry.fitsOnHomePage` (`template != null && componentId != null`) dùng cho `carAppIn`, `ContentChooser` (màn xe) và `PartDialog` (điện thoại).
  - Các ứng dụng bản đồ gốc như **Vietmap Live**, Organic Maps, MAPS.ME, Vela Maps hiện ra để gắn trực tiếp vào ô chia tab **không cần Shizuku** (chạy qua `CarServices.browse`).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.13` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
