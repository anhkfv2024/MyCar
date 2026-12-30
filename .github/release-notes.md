# myCar v1.2.21

Khắc phục lỗi **Gemini `HTTP 429` do quota Google Search Free Tier** và **khóa vuốt `HorizontalPager` trên trang Bản đồ chính** để kéo/di chuyển bản đồ ổn định với mọi kiểu taskbar.

## Thay đổi chính
- **Gemini `HTTP 429` fallback (`GeminiBrain.kt`):**
  - Khi bật `google_search` gặp `HTTP 429` (hoặc `400`), tự động thử lại không kèm `google_search` thay vì bỏ qua ngay.
  - Mở rộng danh sách thử tự động lên 6 model (bao gồm `gemini-2.5-flash-lite`, `gemini-2.5-flash`, `gemini-flash-latest`) để tự chọn model còn quota.
- **Khóa vuốt trang trên Bản đồ chính (`HomePager.kt`):**
  - Đặt `userScrollEnabled = !changing && besideMap` cho `HorizontalPager` để khi đang ở trang Bản đồ chính (`PageLayout.MAP`), thao tác kéo ngang luôn đi thẳng vào bản đồ (kể cả khi dùng taskbar cố định).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.20` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
