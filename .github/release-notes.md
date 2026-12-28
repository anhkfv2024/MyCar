# myCar v1.2.12

Mở rộng **Các trang cạnh bản đồ** để thêm trực tiếp **YouTube Web**, **Cinema** và các **ứng dụng Shizuku** đã chọn.

## Tính năng mới
- **YouTube Web (`PageContent.YOUTUBE`):**
  - Nhúng trực tiếp `m.youtube.com` ngay trong ô nửa/góc của các trang cạnh bản đồ thông qua `BrowserPart` (giữ thanh back, bàn phím xe, và lazy-load khi vuốt tới trang).
- **Cinema (`PageContent.CINEMA`):**
  - Thêm thẻ kính mờ `ShortcutPart` mở nhanh Cinema toàn màn hình (hỗ trợ PiP nổi).
- **Ứng dụng Shizuku (`shizuku:<package>`):**
  - Tự động hiển thị toàn bộ các app đã chọn trong Cài đặt → Shizuku vào hộp thoại chọn trên cả điện thoại (`CarPagesSettings.kt`) và màn hình xe (`HomePager.kt`).
  - Chạm 1 lần trên thẻ để mở qua `ShizukuVirtualDisplay` (hoặc phản chiếu nếu Shizuku chưa sẵn sàng).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.11` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
