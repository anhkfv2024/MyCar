# myCar v1.2.25

Ngăn **Gemini** trả dữ liệu cũ khi hỏi **giá xăng, giá vàng, tỷ giá, thời tiết, tin tức hôm nay** bằng cách ép tìm kiếm trực tuyến (`google_search`) trên tất cả các model trước khi kết luận.

## Thay đổi chính
- **Ép tra Google Search cho câu hỏi thời gian thực (`GeminiBrain.kt`):**
  - Thêm `GeminiContextPolicy.isLiveQuery()` để nhận diện câu hỏi giá xăng, giá vàng, tỷ giá, chứng khoán, thời tiết, tin tức, *hôm nay*…
  - Thử **tất cả các model với `google_search = true` trước**. Nếu model đầu trả lời mà không có `groundingMetadata` hoặc gặp HTTP 400/429, tiếp tục thử model khác thay vì rớt ngay về trí nhớ cũ.
  - Với câu hỏi live, **không fallback sang `withSearchTool = false`**; nếu hết hạn mức `google_search` (HTTP 429) sẽ báo rõ *không trả dữ liệu cũ*.
- **Prompt & nhiệt độ chính xác hơn (`GeminiBrain.kt`):**
  - Luôn ghi rõ ngày hôm nay (`Today's date is yyyy-MM-dd`) trong system prompt, yêu cầu kèm ngày cập nhật / kỳ điều hành và cấm dùng giá cũ trong bộ nhớ huấn luyện.
  - Hạ `temperature` xuống `0.1` khi có `google_search`.
  - Không gửi và không lưu `history` cho câu hỏi live để tránh kéo số cũ sang lượt hỏi sau.
- **Unit test (`GeminiPolicyAndSwitchTest.kt`):**
  - Bổ sung test nhận diện `isLiveQuery()` và loại câu hỏi live khỏi `history`.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.24` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
