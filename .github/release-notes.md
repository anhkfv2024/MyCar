# myCar v1.2.9

Bản cập nhật nâng cấp **nhận diện giọng nói tiếng Việt 100% offline bằng VietASR (Zipformer2 int8, 82 MB)** và gỡ bỏ STT online chậm qua Gemini.

## Tính năng & Cải tiến
- **Nhận diện giọng nói tiếng Việt offline nhanh & nhẹ hơn (`VietASR int8`):**
  - Thêm `Model.VIET_ASR` (`dangvansam/viet-asr` bản `int8`, tổng ~82 MB, nhẹ hơn ~4.4 lần so với `Whisper small` 358 MB) chạy qua `sherpa-onnx` hoàn toàn offline.
  - Tự động xuất chữ viết hoa, dấu câu và chuẩn hóa số; tốc độ xử lý nhanh hơn nhiều lần thời gian thực.
  - Đặt `VietASR` làm model mặc định khuyên dùng cho tiếng Việt (`recommended()`) và ưu tiên sử dụng trước `Whisper small` trong `finalFor()`.
- **Gỡ STT online qua Gemini:**
  - Bỏ bước upload audio WAV lên Gemini API để giảm độ trễ khi ra lệnh giọng nói (Gemini vẫn giữ nguyên vai trò trợ lý trả lời & tìm kiếm sau khi nhận dạng xong văn bản).
- **Đa ngôn ngữ:**
  - Bổ sung chuỗi `voice_model_viet_asr` và `voice_model_viet_asr_detail` cho đầy đủ 10 ngôn ngữ.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.8` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
