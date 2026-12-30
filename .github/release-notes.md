# myCar v1.2.27

Đổi nguồn fallback `LiveWebSearch` từ **DuckDuckGo HTML** (bị chặn CAPTCHA) sang **Google News RSS** và thêm đọc thẳng 2 tiêu đề mới nhất nếu cả quota chat thường của Gemini cũng bị HTTP 429.

## Thay đổi chính
- **Chuyển `LiveWebSearch.kt` sang Google News RSS:**
  - Dùng feed RSS công khai `news.google.com/rss/search?...&when:7d` (`hl=vi&gl=VN&ceid=VN:vi` cho tiếng Việt, `en-US` cho tiếng Anh) — không CAPTCHA, không cần API key search, trả tiêu đề có ngày cập nhật mới nhất cho giá xăng, giá vàng, tin tức.
  - Pure-JVM XML parser + cập nhật unit test (`LiveWebSearchTest.kt`).
- **Fallback trực tiếp khi Gemini hết quota chat (`GeminiBrain.kt`):**
  - Vẫn ưu tiên nhờ Gemini tóm tắt ngắn gọn 1–2 câu từ kết quả RSS.
  - Nếu quota chat thường của Gemini cũng bị lỗi/429, đọc thẳng 2 tiêu đề mới nhất kèm nguồn & ngày cập nhật thay vì báo lỗi 429.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.26` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
