# myCar v1.2.35

Hoàn thiện giao diện Shizuku, tăng tốc phản hồi trợ lý Gemini, thu gọn thanh nút nổi trong `WebMusicApp`, và hiển thị thông số kết nối thực tế ngay trong Cài đặt.

## Thay đổi chính
- **Giao diện & ghi chú Shizuku (`ShizukuSettings.kt`, `strings_shizuku.xml` 10 ngôn ngữ):**
  - Đổi hàng nút `Cấp quyền âm thanh xe` / `Mở Shizuku` sang `FlowRow` để không bị ép chữ dọc.
  - Cập nhật `shizuku_status_footer` nói rõ cần giữ Shizuku chạy sau mỗi lần khởi động lại khi dùng thu âm thanh xe qua Shizuku.
- **Cooldown `429`/`404` cho Gemini (`GeminiBrain.kt`):** model lỗi `429` nghỉ 2 phút, `404` nghỉ 30 phút để tránh lặp lại 6 model lỗi mỗi lần hỏi.
- **Hỗ trợ pipe `GUIDANCE` riêng trong `AudioPolicy` & trạng thái thực tế (`IShizukuAudioService.aidl`, `ShizukuAudioService.kt`, `ShizukuAudioCapture.kt`, `ShizukuSettings.kt`):** hiển thị chế độ Shizuku audio đang chạy thực tế (`AudioPolicy` / `REMOTE_SUBMIX` / `fallback`) và chỉ mở pipe thứ 2 khi có `guidanceConsumer`.
- **Thu gọn nút Back/Lyrics trong `WebMusicApp` (`WebMusicApp.kt`):** ẩn thành tab `›` nhỏ gọn ở góc trên trái, tự thu lại sau 5 giây để không đè header NhacCuaTui / Zing MP3 ở `800×480`.
- **Hiển thị thông số kết nối thực tế gần nhất (`WirelessQuality.kt`, `WirelessQualityRows.kt`, `MyCarRunner.kt`):** hiện độ phân giải, fps, bitrate cap, codec âm thanh và loại kết nối (`Wi-Fi`/`USB`) ngay dưới mục Bitrate video không dây.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.34` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
