# myCar v1.0.0 (Custom Build)

Bản phát hành tùy chỉnh đầu tiên từ `v0.8.3-alpha2`, tập trung vào trải nghiệm tiếng Việt, Shizuku và giao diện màn hình xe linh hoạt.

## Tính năng mới nổi bật
- **Ngôn ngữ Tiếng Việt (`vi`)**: Việt hóa đầy đủ toàn bộ giao diện điện thoại và màn hình xe (2034 chuỗi, 32 số nhiều).
- **Đăng nhập YouTube Music & YouTube (Cinema)**: Sửa lỗi đăng nhập Google trên WebView + thêm tính năng **Nhập Cookie** (Netscape `cookies.txt`, JSON, header `Cookie:`).
- **Dashboard tùy chỉnh**:
  - Ngày **Âm lịch Việt Nam** (offline, UTC+7).
  - Đồng hồ tốc độ **GPS** trực tiếp với cảnh báo quá tốc độ (chạm để đổi mốc `0/50/60/80/100/120 km/h`).
  - Hàng phím tắt nhanh (**Bản đồ, Nhạc, Cinema, Điện thoại**).
- **Chỉnh sửa `vehicles.json` trực tiếp trong app**: Quản lý hồ sơ xe ngay trong **Cài đặt → Xe của tôi**.
- **Tích hợp Shizuku chuyên sâu**:
  - Trang **Cài đặt → Shizuku** riêng với kiểm tra trạng thái, cấp quyền 1 chạm (`PROJECT_MEDIA`, `WRITE_SECURE_SETTINGS`) và tự động cấp khi mở xe.
  - Danh sách ứng dụng Android có ô tìm kiếm và tích chọn app hiện lên màn xe.
  - **Chiếu trực tiếp app Android lên `VirtualDisplay` qua Shizuku**: Không cần hộp thoại chia sẻ màn hình (`MediaProjection`) và không cần bật **Hỗ trợ tiếp cận (Accessibility)**.
  - **Chia đôi màn hình 2 ứng dụng Android**: Chạy song song 2 app (VD: Vietmap Live / Google Maps + YouTube / Spotify), chỉnh tỉ lệ `50:50 / 60:40 / 70:30 / 40:60` và **⇄ Đổi bên** 1 chạm không reload.
- **Hình nền từ nguồn bên ngoài**:
  - Chọn ảnh từ **Thư viện máy**, tải **Ảnh Online (Bing HD)** (tùy chọn tự đổi mỗi ngày), hoặc nhập từ **URL trực tiếp** (lưu cache offline).
  - Thanh trượt **Độ tối (`0%–80%`)** và **Độ mờ (`0–25`)** đồng bộ xuyên suốt thanh Dock, Dashboard và Launcher.

> **Lưu ý:** Trên máy Xiaomi / MIUI / HyperOS, nếu cảm ứng trong màn ảo Shizuku bị chặn, hãy vào **Tùy chọn nhà phát triển → bật "Gỡ lỗi USB (Cài đặt bảo mật)"**.
