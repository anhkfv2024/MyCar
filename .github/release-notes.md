# myCar v1.2.23

Siết chặt công tắc **Gemini** (tắt là chặn thật mọi API tự động), tối thiểu hóa dữ liệu gửi đi và làm sạch log, giới hạn timeout tìm kiếm **10 giây**, đồng thời thêm danh sách **Câu hỏi nhanh** khi bấm micro.

## Thay đổi chính
- **Công tắc Gemini chặn thật (`GeminiBrain.kt`, `MessagePopup.kt`, `AssistantSettings.kt`):**
  - Khi tắt công tắc, chặn toàn bộ gọi API tự động (`ask`, `summarizeNotification`, `wantsGeminiVoice`, `synthesizeSpeech`, tự tải model) và ẩn ngay nút tóm tắt AI trên popup tin nhắn.
  - Hai nút bấm tay **Kiểm tra kết nối Gemini** và **Tải danh sách model mới nhất** vẫn hoạt động bình thường.
- **Gửi ít dữ liệu nhất & làm sạch log (`GeminiBrain.kt`, `CarUi.kt`, `AssistantSettings.kt`):**
  - Thêm công tắc **Gửi thông báo cho AI** (mặc định tắt); ẩn nút tóm tắt AI khi tắt.
  - Thông báo chỉ gửi khi công tắc bật *và* câu hỏi nhắc đến tin nhắn; GPS chỉ gửi khi hỏi vị trí; danh sách app/trang chỉ gửi khi lệnh mở/phát.
  - Không lưu lượt hỏi/trả lời có nhắc đến tin nhắn vào lịch sử. `testConnection()` dùng prompt tối giản không kèm GPS/thông báo/app.
  - Bỏ key, GPS, câu nói, nội dung tin nhắn và `target` khỏi log. Cập nhật `README.md` cho khớp dữ liệu thực sự gửi đi.
- **Tìm kiếm online, timeout 10 giây, báo mất mạng (`GeminiBrain.kt`):**
  - Kiểm tra mạng trước khi gọi; mất mạng thì báo ngay.
  - Tổng thời gian chờ tối đa 10 giây; lưu và ưu tiên gọi model trả lời được gần nhất trước.
  - Không lưu cache câu trả lời; cảnh báo rõ nếu thông tin chưa được kiểm tra trực tuyến.
- **Danh sách câu hỏi nhanh (`QuickQuestions.kt`, `AssistantOverlay.kt`, `AssistantSettings.kt`):**
  - Hiện nút bấm nhanh khi bấm micro (6 câu mặc định Việt/Anh).
  - Cho phép thêm, xóa hoặc khôi phục mặc định trong **Cài đặt > Trợ lý** (tối đa 12 câu).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.22` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
