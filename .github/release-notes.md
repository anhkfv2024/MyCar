# myCar v1.2.36

Thêm **Điều khiển xe (dành cho người ngồi sau)** ngay trên màn chính điện thoại khi đang kết nối xe, cùng cài đặt **Bitrate âm thanh AAC-LC (128–320 kbps)** + ghi chú giải thích cho từng dòng và 2 bản sửa ổn định Shizuku.

## Thay đổi chính
- **Điều khiển xe cho người ngồi sau (`CarRemoteCard.kt`, `CarRemoteBridge.kt`, `CarUi.kt`, `HomeScreen.kt`):**
  - Chỉ hiện khi đang kết nối xe (`live == true`), **không tạo thêm VirtualDisplay / không tốn băng thông**.
  - Ô tìm kiếm bài hát / video hoặc dán link YouTube ngay bằng bàn phím điện thoại + 2 nút **`Tìm Cinema`** và **`Tìm web`**.
  - Thanh đang phát với 3 nút **Lùi · Phát/Tạm dừng · Qua bài**.
  - 4 nút chuyển màn nhanh gọn trong `FlowRow` (**`Bản đồ` · `Nhạc` · `Cinema` · `Ứng dụng`**) + nút **`Bật trợ lý giọng nói`**.
  - Dịch đủ 10 ngôn ngữ (`strings_remote.xml`).
- **Bitrate âm thanh AAC-LC (`WirelessQuality.kt`, `AacEncoder.kt`, `AudioLink.kt`, `WirelessQualityRows.kt`):**
  - Thêm 4 mức: `128 / 192 / 256 / 320 kbps` (mặc định `192 kbps`; mức `256–320 kbps` vẫn nhẹ hơn `PCM 1.536 kbps` gần **5×**).
  - Bổ sung ghi chú ngắn giải thích rõ ngay dưới từng dòng cài đặt chất lượng không dây & âm thanh (10 ngôn ngữ).
- **Ổn định Shizuku audio (`ShizukuAudioService.kt`, `ShizukuAudioCapture.kt`, `CarAudio.kt`):**
  - Thêm `HiddenApiBypass.addHiddenApiExemptions("L")` giúp `AudioPolicy` chạy tốt hơn trên Android 16 OriginOS.
  - Tự động **fallback về `MediaProjection`** nếu Shizuku `binderDied` giữa chuyến để không mất tiếng.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.35` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
