# myCar v1.2.7

Bản sửa lỗi tập trung vào **tự động phát nhạc khi khởi động / nút Phát WebMusic** và **đọc tin nhắn đến, kết quả tìm kiếm bằng tiếng Việt**.

## Sửa lỗi & Cải tiến
- **Tự phát nhạc khi khởi động & bấm Phát trên WebMusic:**
  - `CarServices.autoplayIfDue()` gọi thẳng `media.play()` thay vì `media.togglePlay()`, tránh gửi nhầm lệnh tạm dừng khi trình phát đang ở trạng thái buffering.
  - Bổ sung fallback bấm nút Phát đang hiển thị (bỏ qua nút Tạm dừng) và xử lý Promise `el.play()` trong `WebMusicScripts` cho các dịch vụ không có selector player bar riêng (YouTube Music, Zing MP3, NhacCuaTui, Apple Music, Deezer, SoundCloud, TIDAL, Qobuz).
  - Cho phép thao tác bấm Phát thủ công trong `WebMusicPage` tự thử lại ngắn hạn khi trang vừa tải xong chưa kịp gắn script hoặc nút điều khiển.
- **Đọc tin nhắn đến & phản hồi TTS đúng tiếng Việt:**
  - `CarAssistant` dùng ngôn ngữ giao diện ứng dụng (`VoiceLanguages.current`) làm ngôn ngữ dự phòng cho TTS thay vì phụ thuộc vào việc đã tải model nhận diện giọng nói offline (`VoiceLanguages.effective`).
  - `VoiceReply` và `GeminiBrain` tạo câu đọc tin nhắn đến ("… nói: …", "Cuộc gọi nhỡ từ …") và thông báo lỗi theo đúng ngôn ngữ đã chọn của ứng dụng.
  - `TtsLocaleHelper.detectReplyLanguage` nhận diện từ khóa tiếng Việt không phụ thuộc `fallback == ZH`, tránh rơi nhầm về giọng đọc tiếng Anh.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.6` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
