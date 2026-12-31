# myCar v1.2.32

Thêm bộ 3 cài đặt tối ưu kết nối không dây trong **Cài đặt → Kết nối** để giảm lag/nghẽn bộ đệm ACK trên các đầu xe như Mitsubishi Xforce.

## Thay đổi chính
- **Cài đặt mới trong `Cài đặt → Kết nối` (`WirelessQuality.kt`, `WirelessQualityRows.kt`):**
  - **Độ phân giải không dây:** `HD 720p` (khuyên dùng mặc định) / `Tối đa 1080p` / `Nhẹ 480p` — giảm 2,25× số pixel đầu xe phải giải mã khi chạy không dây.
  - **Bitrate video không dây:** `4 Mbps` (khuyên dùng mặc định) / `2,5 Mbps` / `6 Mbps` / `Tự động tới 8 Mbps`.
  - **Codec âm thanh xe:** `PCM` (mặc định, tương thích mọi xe) / **`AAC-LC`** (192 kbps — nhẹ hơn **8×** so với PCM thô 1536 kbps nếu xe hỗ trợ).
- **Tích hợp lõi:** `MyCarApplication.kt`, `MyCarRunner.kt`, `ServiceDiscovery.kt`, `VideoSource.kt`; dịch đủ 10 ngôn ngữ (`strings_wireless_quality.xml`) và unit test (`WirelessQualityTest.kt`).
- Kết nối cáp USB giữ nguyên không đổi.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.31` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
