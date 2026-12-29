# myCar v1.2.16

Đồng bộ hiển thị cảnh báo tốc độ theo dung sai trên màn xe, bổ sung thanh chip phân mục **Cài đặt** trên xe, và thêm nút **Tóm tắt AI** bằng Gemini cho tin nhắn dài / tin dồn nhóm.

## Thay đổi chính
- **Đồng bộ & gọt giao diện màn xe (`VmAlertBubble.kt`, `CarDashboardScreen.kt`, `CarSettingsScreen.kt`):**
  - Viền và số tốc độ đổi màu đỏ đúng theo **dung sai tốc độ cảnh báo** (`isEffectiveOverspeed(toleranceKmh)`).
  - Đưa công tắc **Đọc cảnh báo quá tốc độ** và **Dung sai (`+0` / `+3` / `+5 km/h`)** trực tiếp lên màn `CarSettingsScreen` và hộp thoại tuỳ chỉnh của `CarDashboardScreen`.
  - Thêm thanh chip lọc nhanh 5 nhóm trên `CarSettingsScreen`: *Tất cả · Giao diện · Tốc độ & Cảnh báo · Âm thanh & AI · Hệ thống*.
- **Tóm tắt tin nhắn dài / tin dồn bằng Gemini (`GeminiBrain.kt`, `MessagePopup.kt`):**
  - Tự hiện nút **Tóm tắt AI** khi thông báo có từ 2 tin trở lên hoặc nội dung ≥ 160 ký tự (khi đã cấu hình Gemini API key).
  - Tóm tắt thành 1 câu ngắn gọn bằng tiếng Việt (hoặc ngôn ngữ app), **không** làm lẫn lịch sử hội thoại trợ lý, và tự đọc lên qua `CarAssistant.say(...)`.
- **Bản địa hóa 10 ngôn ngữ:**
  - Bổ sung đầy đủ 7 chuỗi mới (`car_settings_tab_*`, `message_summarize*_ai`) trên cả 10 locale.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.15` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
