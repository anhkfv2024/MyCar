# myCar v1.2.5

Bản sửa lỗi tập trung vào **cửa sổ nổi PiP**, **model Gemini tự động** và **giọng đọc phản hồi AI tiếng Việt**.

## Sửa lỗi & Cải tiến
- **Sửa lỗi bàn phím khi mở lại từ Cửa sổ nổi (PiP):**
  - Gắn lại (rebind) toàn bộ callback của `WebView` (`FieldFocusBridge`, `CinemaClient`, `CinemaChrome`) khi phóng to phiên PiP về toàn màn hình, đồng thời reset trạng thái focus của ô nhập liệu (`window.__mycarResetField`) và bắn sự kiện `resize` để giao diện web tự căn lại.
  - Tắt focus của `WebView` khi đang thu gọn trong PiP và bật lại khi mở toàn màn hình.
- **Trợ lý Gemini tự động chọn & cập nhật model mới nhất:**
  - Mặc định chuyển sang chế độ **Tự động (khuyên dùng)** (`auto`), tự gọi `/v1beta/models` bằng API key cá nhân để tải và xếp hạng các model chat/TTS mới nhất (ưu tiên Flash ổn định mới nhất như `gemini-3.8-flash`, `gemini-flash-latest`, …).
  - Tự động chuyển sang model dự phòng khi gặp lỗi HTTP 400 / 404 / 429 / 503; hỗ trợ nút tải lại danh sách model và ô nhập mã model tùy chọn.
  - Bổ sung chọn nhanh model và chế độ giọng đọc ngay trong **Cài đặt trên xe**.
- **Sửa lỗi phản hồi AI đọc tiếng Trung trên giọng local (đặc biệt trên ROM nội địa Trung Quốc):**
  - Tự nhận diện ngôn ngữ thực tế của câu trả lời (`TtsLocaleHelper`), chuẩn hóa `vi` → `vi-VN`, đọc lại khóa ngôn ngữ ứng dụng đã lưu khi hệ thống làm rỗng `applicationLocales`.
  - Tự chuyển sang engine TTS hỗ trợ tiếng Việt đã cài trên máy (ưu tiên `com.google.android.tts`, Samsung, Sherpa…) thay vì engine nội địa mặc định, và chặn engine thiếu giọng tiếng Việt đọc thành tiếng Trung.
  - Thêm chế độ **Giọng đọc phản hồi AI** (`Tự động` / `Luôn dùng giọng AI Gemini` / `Chỉ dùng giọng đọc của máy`), tự fallback sang **Gemini TTS** khi máy thiếu giọng tiếng Việt.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.4` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
