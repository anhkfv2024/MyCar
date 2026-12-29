# myCar v1.2.15

Khắc phục triệt để lỗi TTS đọc tiếng Anh/sai giọng trên máy **vivo / iQOO nội địa Trung**, bổ sung **cảnh báo quá tốc độ bằng bíp kép + giọng nói + dung sai**, và thêm **Xuất / Nhập toàn bộ cài đặt**.

## Thay đổi chính
- **Sửa lỗi TTS trên ROM Trung Quốc (vivo / iQOO) (`TtsLocaleHelper.kt`, `CarAssistant.kt`, `DirectionsVoice.kt`, `GeminiBrain.kt`):**
  - Mở rộng nhận diện engine nội địa (`com.vivo.*`, `com.iqoo.*`, `com.iflytek.*`, `com.baidu.duersdk.opensdk`, `com.sogou.speech`), tự bỏ qua khi có engine khác (như Google TTS) cho ngôn ngữ khác tiếng Trung.
  - Kiểm tra thực tế danh sách `engine.voices` đã cài đúng ngôn ngữ trước khi tin `LANG_AVAILABLE`.
  - Tự fallback sang **Gemini TTS** cho cả `CarAssistant.say(...)` (đọc tin nhắn đến & nhắc lệnh) khi máy không có giọng tiếng Việt cục bộ.
  - Cập nhật `PhoneVoiceRow.kt` kiểm tra đúng ngôn ngữ app, hiển thị engine đang dùng và thêm nút **Thử giọng đọc**.
- **Cảnh báo quá tốc độ bằng âm thanh & giọng nói (`VmFeed.kt`, `CarScreenSettings.kt`):**
  - Nâng cấp `VmAlertSound` thành **bíp kép** (cooldown 10s) kết hợp **giọng nói cảnh báo** (`CarAssistant.sayWarning`, cooldown 20s) chỉ đọc khi trợ lý/đọc tin đang rảnh.
  - Tách công tắc **Đọc cảnh báo quá tốc độ** và thêm chọn **Dung sai tốc độ cảnh báo** (`+0` / `+3` / `+5 km/h`).
- **Xuất & Nhập toàn bộ cài đặt (`SettingsBackup.kt`, `SettingsBackupSection.kt`, `SettingsScreen.kt`):**
  - Thêm mục **Sao lưu & khôi phục** trong **Cài đặt > Chung** dùng SAF (không cần quyền bộ nhớ) để xuất/nhập toàn bộ `mycar_settings` + `vehicles.json` ra file JSON.
- **Bản địa hóa 10 ngôn ngữ:**
  - Cập nhật mô tả `voice_model_whisper_detail` (hỗ trợ cả tiếng Trung & tiếng Việt) và bổ sung đầy đủ chuỗi mới cho cả 10 locale.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.14` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
