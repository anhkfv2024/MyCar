# myCar v1.2.33

Khắc phục lỗi trợ lý giọng nói báo **không có mạng** khi điện thoại đang kết nối Wi-Fi không dây của xe (không có internet).

## Thay đổi chính
- **Tự chuyển hướng Gemini, TTS & tìm kiếm web qua mạng 5G/4G (`GeminiBrain.kt`, `LiveWebSearch.kt`):**
  - Khi `activeNetwork` rỗng hoặc là Wi-Fi không dây của xe (không có internet), app tự tìm mạng **5G/4G đã xác thực internet (`NET_CAPABILITY_VALIDATED`)** qua `cm.allNetworks`.
  - Bind cả **DNS lẫn socket** của `GeminiBrain` (`generateContent`, lấy danh sách model, tóm tắt, TTS), **Tavily** và **Google News RSS** qua mạng di động đó thay vì kẹt vào Wi-Fi xe.
- **Kiểm tra:** `:app:compileDebugKotlin`, `LiveWebSearchTest`, `GeminiPolicyAndSwitchTest` đều pass.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.32` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
