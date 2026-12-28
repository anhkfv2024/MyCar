# myCar v1.2.13

Tối ưu hiển thị **YouTube Web** full ô trong trang chia tab, tránh bị thanh chấm trang che mất nút dưới cùng, và **nhúng trực tiếp ứng dụng Shizuku** chạy thật ngay bên trong ô chia tab.

## Thay đổi chính
- **YouTube Web full chiều cao (`WebApp.kt`, `HomePager.kt`):**
  - Ẩn thanh `← Trình duyệt` (44dp) khi hiển thị `PageContent.YOUTUBE`, thay bằng cụm nút nổi nhỏ gọn góc trên bên phải (**Quay lại** + **Mở toàn màn hình Cinema**, nhấn giữ để đổi nội dung ô).
  - Bật `mediaPlaybackRequiresUserGesture = false` và `setInitialScale(0)`.
  - Chừa khoảng trống phía dưới (`DotSize + MyCarSpace.XS`) trên `DriverPage` để thanh chấm trang (`PageDots`) không bao giờ đè lên thanh tab của YouTube (`Trang chủ`, `Shorts`, `Kênh đăng ký`, `Bạn`).
- **Nhúng trực tiếp ứng dụng Shizuku (`ShizukuPart`):**
  - Hiển thị trực tiếp `TextureView` của `ShizukuVirtualDisplay` ngay bên trong ô chia tab (hỗ trợ tối đa **2 app Shizuku chạy song song** bằng `PRIMARY` / `SECONDARY`), cảm ứng trực tiếp, tự động `resize`, giữ app sống khi vuốt trang khác.
  - Kèm nút nổi **Quay lại** + **Mở toàn màn hình** (`PhoneAppsScreen`). Tự động fallback về thẻ shortcut nếu Shizuku chưa sẵn sàng.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.12` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
