# myCar v1.2.19

Tinh chỉnh giao diện **Đồng hồ tốc độ** khớp chuẩn buồng lái xe hơi, hỗ trợ **tràn kín 100% khung hình** và mở **full-screen như một ứng dụng độc lập**, đồng thời tự ẩn bong bóng `VM` bị trùng.

## Thay đổi chính
- **Giao diện buồng lái 1:1 (`HomeWidgets.kt`):**
  - Vẽ vòng bezel ngoài + **32 vạch chia radial**, dải màu glow **Cyan → Teal → Amber** (đỏ khi quá tốc độ) có điểm sáng mồi ở `0 km/h`.
  - Căn giữa cột phải khớp chiều cao đồng hồ (bỏ khoảng trống đen ở giữa); thêm viền `1.dp` sắc nét cho 5 thẻ.
  - Luôn vẽ biển báo tròn **viền đỏ nền trắng** (`--` hoặc số giới hạn Vietmap) và vòng tròn **viền cyan** cho la bàn (`N · 0°` khi đứng yên).
- **Tràn kín 100% khung hình & app full-screen độc lập (`HomePager.kt`, `CarApps.kt`, `NavApps.kt`, `AppIcons.kt`, `GeminiBrain.kt`):**
  - Bỏ lề `PageGap` 4 cạnh + lề đáy khi đặt `Speedometer` ở bố cục `FULL` trên Home.
  - Thêm nút **`⤢` / `✕`** ở góc trên phải để bung full màn hình (ẩn thanh chấm chuyển trang) và đăng ký app **Đồng hồ tốc độ** trong launcher, dock và lệnh giọng nói (*"Mở đồng hồ tốc độ"*).
- **Tự ẩn bong bóng `VM` bị trùng (`CarNavigator.kt`, `CarUi.kt`):**
  - Tự động ẩn `VmAlertBubbleOverlay` khi đang xem trang Home có `Speedometer` hoặc màn hình full-screen Đồng hồ tốc độ.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.18` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
