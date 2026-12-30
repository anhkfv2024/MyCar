# myCar v1.2.22

Sửa lỗi **văng app khi bấm Kiểm tra kết nối Gemini** từ Cài đặt điện thoại, ẩn thanh **chấm chuyển trang** khi mở bàn phím tìm kiếm bản đồ, và bổ sung fallback tìm kiếm qua `LocationNavigator` cho bản đồ Google Maps mod (`microG Maps`).

## Thay đổi chính
- **Sửa crash Test Gemini (`GeminiBrain.kt`):**
  - Đổi `CarServices.media.now.value` sang `CarServices.mediaOrNull()?.now?.value` trong `buildContextBlock()` để nút **Kiểm tra kết nối Gemini** hoạt động an toàn ngay cả khi chưa mở màn hình xe (`CarServices.init()` chưa chạy).
- **Ẩn `PageDots` khi mở bàn phím (`HomePager.kt`):**
  - Theo dõi `CarKeyboardVisibility.state` để tự ẩn thanh chấm chuyển trang `▲ • • •`, không còn che phím dấu cách trên bàn phím tìm kiếm bản đồ.
- **Fallback tìm kiếm Google Maps mod (`TemplateChrome.kt`):**
  - Khi tìm điểm đến trên bản đồ Google Maps / `microG Maps` mod, tự chuyển hướng qua `LocationNavigator.navigateToQuery(...)` (hỗ trợ mở qua Shizuku VirtualDisplay khi bật Shizuku).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.21` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
