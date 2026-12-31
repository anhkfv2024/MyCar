# myCar v1.2.34

Thêm đủ **2 chế độ thu âm thanh xe qua Shizuku** (Android 12+, không cần root, **không hiện hộp thoại *"Share màn hình"***) lấy cảm hứng từ kiến trúc `ShellAudioService` của AARE.

## Thay đổi chính
- **2 mode thu âm thanh qua Shizuku (`IShizukuAudioService.aidl`, `ShizukuAudioService.kt`, `ShizukuAudioCapture.kt`):**
  - **`REMOTE_SUBMIX`:** thu thẳng `MediaRecorder.AudioSource.REMOTE_SUBMIX` qua quyền `shell` (UID 2000) — thu cả nhạc lẫn giọng chỉ đường, tắt loa điện thoại, ổn định nhất trên Android 12+.
  - **`AudioPolicy`:** đăng ký `AudioPolicy` qua reflection để bắt nhạc, game, chỉ đường và trợ lý; **tự lùi về `REMOTE_SUBMIX`** nếu ROM chặn API ẩn.
- **Tự fallback an toàn (`CarAudio.kt`, `MyCarApplication.kt`):** ưu tiên Shizuku khi bật và đang chạy; nếu Shizuku chưa chạy hoặc lỗi thì tự lùi về `MediaProjection` cũ để không mất tiếng.
- **Cài đặt trong `Cài đặt → Shizuku` (`ShizukuSettings.kt`):** mục **Thu âm thanh xe qua Shizuku** (3 lựa chọn: `Tắt` / `REMOTE_SUBMIX` / `AudioPolicy`), dịch đủ 10 ngôn ngữ (`strings_shizuku_audio.xml`).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.33` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
