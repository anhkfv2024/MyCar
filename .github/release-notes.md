# myCar v1.2.24

Sửa lỗi **`InterruptedIOException` (timeout)** khi bấm **Kiểm tra kết nối Gemini** trên mạng di động (4G/5G), và nới thời gian chờ thực tế hơn cho **Google Search grounding**.

## Thay đổi chính
- **Tăng timeout Gemini (`GeminiBrain.kt`):**
  - Tổng thời gian chờ cho `ask()` tăng từ **10s → 20s** (`TOTAL_ASK_TIMEOUT_MS = 20_000L`).
  - Thời gian chờ cho nút **Kiểm tra kết nối Gemini** tách riêng và tăng lên **30s** (`TEST_TIMEOUT_MS = 30_000L`).
  - `MODEL_FETCH_TIMEOUT_S` khôi phục về **8s**.
- **Kiểm tra mạng & thông báo lỗi rõ ràng (`GeminiBrain.kt`):**
  - Kiểm tra mạng ngay đầu `testConnection()` (báo ngay nếu mất mạng).
  - Chuyển `InterruptedIOException` / `UnknownHostException` / `ConnectException` sang thông báo tiếng Việt dễ hiểu thay vì hiện tên class Java thô.
  - Cập nhật `README.md` cho khớp timeout 20 giây.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.23` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
