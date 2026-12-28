# myCar v1.2.11

Sửa lỗi đọc thông báo bị nói tiếng Anh và cải thiện giao diện popup thông báo cùng Dashboard trên màn hình xe.

## Sửa lỗi
- **Đọc thông báo đúng ngôn ngữ Tiếng Việt (`VoiceReply.kt`):**
  - Thêm helper `phrase()` luôn dùng `VoiceLanguages.current(appContext)` cho toàn bộ 11 câu dẫn/xác nhận/lỗi trong luồng đọc và trả lời thông báo (không còn rơi về tiếng Anh khi chưa tải model nhận dạng giọng nói offline).

## Cải thiện giao diện
- **Popup thông báo (`MessagePopup.kt`):**
  - Hiển thị tối đa **2 dòng** nội dung xem trước để đọc lướt tin nhắn dài ngay trên popup.
  - Thêm hàng nút **Trả lời nhanh 1 chạm** ngay trên popup thông báo đến khi ứng dụng hỗ trợ trả lời.
  - Tăng chiều cao tối thiểu các nút chính lên **`52.dp`**, thêm viền mảnh tinh tế cho thẻ popup và đổi nút **Hủy** sang màu cảnh báo (`GsTone.Danger`) trong các bước đang hỏi/nghe/đếm ngược gửi.
- **Dashboard (`CarDashboardScreen.kt`):**
  - Tự động chuyển các thẻ (`ShortcutButton`, `SpeedCard`, `WeatherCard`, `EventRow`) sang kiểu **kính mờ (glass)** kèm viền mảnh đồng bộ với `VmAlertBubble` khi bật hình nền.
  - Tăng cỡ số tốc độ lên `displayMedium` và làm nổi bật toàn bộ thẻ bằng nền `errorContainer` + viền đỏ khi vượt tốc độ giới hạn.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.10` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
