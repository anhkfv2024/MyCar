# myCar v1.2.28

Thêm hỗ trợ **Tavily Search API (tùy chọn)** để tra cứu chính xác **giá xăng, giá vàng, tin tức hôm nay** với nguyên tắc bảo mật chỉ gửi câu hỏi tìm kiếm, đồng thời dọn gọn fallback **Google News RSS**.

## Thay đổi chính
- **Tìm kiếm trực tuyến Tavily tùy chọn (`LiveWebSearch.kt`, `AssistantSettings.kt`, `CarSettings.kt`):**
  - Thêm ô **Khóa API Tavily** trong **Cài đặt > Giọng nói** (miễn phí 1.000 lượt/tháng từ `tavily.com`, để trống vẫn chạy như cũ).
  - **Bảo mật chặt:** chỉ gửi đúng chuỗi câu hỏi tìm kiếm — **không gửi** GPS, thông báo, tin nhắn, danh sách app, lịch sử hội thoại hay khóa Gemini. Không ghi log khóa, câu hỏi hay phản hồi.
  - Khi có khóa Tavily và hỏi câu thời gian thực (`isLive`, không nhắc tới tin nhắn), ưu tiên gọi Tavily trước → nhờ Gemini tóm tắt ngắn gọn 1–2 câu (nếu cả quota chat Gemini cũng lỗi 429 thì trả thẳng câu trả lời/snippet mới nhất từ Tavily).
- **Dọn gọn Google News RSS fallback (`LiveWebSearch.kt`, `GeminiBrain.kt`):**
  - Bỏ lặp tên nguồn ở cuối tiêu đề báo và **sắp xếp bài mới nhất trước**.
  - Chặn cả RSS fallback đối với câu hỏi có nhắc đến tin nhắn/thông báo.
- **Tài liệu & kiểm thử:**
  - Cập nhật `README.md`, `CUSTOM.md`, đủ 10 ngôn ngữ (`strings_smart.xml`) và mở rộng `LiveWebSearchTest.kt`.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.27` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
