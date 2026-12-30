# myCar v1.2.26

Tự động **tra cứu web trực tuyến (`LiveWebSearch`) + Gemini tóm tắt ngắn gọn** khi hạn mức `google_search` grounding trên khóa API Google AI Studio miễn phí bị giới hạn (**HTTP 429**).

## Thay đổi chính
- **Fallback tra cứu web trực tuyến (`LiveWebSearch.kt`):**
  - Tự tải các đoạn kết quả mới nhất từ DuckDuckGo HTML (không cần thư viện mới, không cần API key search, tự kèm ngày hôm nay).
  - Pure-JVM parser kèm unit test (`LiveWebSearchTest.kt`).
- **Tích hợp vào `GeminiBrain.ask()` (`GeminiBrain.kt`):**
  - Khi `google_search` gặp 2 lần HTTP 429 liên tiếp (hoặc model trả không có `groundingMetadata`), tự thoát vòng lặp sớm → gọi `LiveWebSearch.search()` → gửi kết quả web mới nhất cho Gemini (dùng quota chat thường) để **tóm tắt 1–2 câu ngắn gọn**.
  - Vẫn giữ nguyên cơ chế không trả giá cũ từ bộ nhớ huấn luyện nếu cả tìm kiếm trực tuyến cũng thất bại.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.25` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
