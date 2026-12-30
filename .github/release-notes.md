# myCar v1.2.31

Tự ẩn thanh Roger ở cạnh dưới khi mở ứng dụng (cho app dùng full chiều cao màn hình) và khắc phục lỗi trợ lý trả lời tiếng Anh khi hỏi âm lịch hoặc fallback Tavily.

## Thay đổi chính
- **Tự ẩn thanh Roger khi mở ứng dụng (`DockBubbles.kt`, `CarUi.kt`):**
  - Khi mở hoặc chuyển sang ứng dụng (`navigator.current != CarScreen.Home`), thanh Roger tự thu gọn, trả lại **100% chiều cao** cho app (`packFoot = 0.dp`).
  - Giữ nút mũi tên nhỏ mờ (`52×20 dp`) ở giữa cạnh dưới: chạm để mở thanh Roger (tự nhảy lên ngay phía trên thanh), chạm lại để thu gọn hoặc tự ẩn sau **6 giây**.
- **Trả lời thẳng âm lịch hôm nay offline (`GeminiBrain.kt`):**
  - Các câu hỏi *"Hôm nay âm lịch là ngày mấy"* được trả lời tức thì từ `LunarCalendar.today()` (100% tiếng Việt, không tốn quota, hoạt động cả khi offline).
- **Lọc ngôn ngữ thông minh cho fallback Tavily (`LiveWebSearch.kt`, `GeminiBrain.kt`):**
  - Không chặn cứng Tavily: vẫn giữ `tavily.answer` khi thực sự là tiếng Việt.
  - Khi `tavily.answer` là tiếng Anh (kể cả có lẫn tên riêng tiếng Việt như `"Bính Ngọ"`, `"Hà Nội"`), ưu tiên trả các snippet tiếng Việt; thêm unit test trong `LiveWebSearchTest.kt`.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.30` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
