# myCar v1.2.6

Bản sửa lỗi tập trung vào **Gemini tìm kiếm trực tuyến & thực thi hành động bằng giọng nói** và **khắc phục lỗi Cửa sổ nổi (PiP) bị co nhỏ vào góc** khi thoát và vào lại Car Preview.

## Sửa lỗi & Cải tiến
- **Gemini tìm kiếm trực tuyến (Google Search Grounding) & thực thi lệnh giọng nói:**
  - Bật công cụ `google_search` khi gọi Gemini API (tự bỏ `responseMimeType` để tương thích cả Gemini 2.5 và Gemini 3.x, tự fallback chế độ JSON nếu gặp HTTP 400).
  - Nâng cấp `GeminiResponseParser` bỏ qua phần suy nghĩ (`"thought": true`) và trích xuất JSON an toàn ngay cả khi phản hồi có kèm văn bản hoặc markdown fence.
  - Bổ sung các hành động giọng nói mới (`search_video`, `search_web`, `call`, `stop_navigation`), đưa danh sách màn hình xe, dịch vụ nhạc web (`WebMusic`), trang `Cinema` và ứng dụng `Shizuku` vào ngữ cảnh để AI điều hướng và mở đúng ứng dụng song ngữ Anh/Việt.
  - Tự mở Google Maps web trong trình duyệt tích hợp (`BrowserRequests`) khi không có app dẫn đường template hoặc Shizuku; chuyển tiếp các câu lệnh bị trợ lý tích hợp từ chối sang Gemini xử lý.
- **Sửa lỗi Cửa sổ nổi (PiP) bị co nhỏ vào một góc sau khi thoát & mở lại Car Preview:**
  - Theo dõi `displayId` của `VirtualDisplay` (`CinemaPip.onDisplayDisposed()` & `ensureWebViewForDisplay(...)`), hủy `WebView` gắn với màn hình cũ và tạo lại đúng mật độ/kích thước trên màn hình mới.
  - Tắt `useWideViewPort` / `loadWithOverviewMode` khi thu gọn PiP (khôi phục khi phóng to toàn màn hình), đồng thời nâng cấp JS trong PiP để ghi đè `<meta name="viewport">`, xóa `transform`/`contain`/`filter` ở các phần tử cha, ghim `<video>` full `100% × 100%` và theo dõi `<video>` SPA qua `MutationObserver`.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.5` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
