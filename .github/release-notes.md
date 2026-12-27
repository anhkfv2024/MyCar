# myCar v1.2.8

Bản cập nhật bổ sung **nhận diện giọng nói online bằng Gemini (tự động fallback về offline khi mất mạng)** và **hoàn thiện dịch `strings_smart.xml` cho đầy đủ 10 ngôn ngữ**.

## Tính năng & Cải tiến
- **Nhận diện giọng nói Online bằng Gemini + Fallback Offline:**
  - `SpeechEngine` bổ sung hook `onlineTranscriber`: khi thu âm xong đoạn có tiếng nói, ứng dụng thử chuyển giọng nói thành văn bản qua Gemini trước (`GeminiBrain.transcribeAudio`, gửi WAV 16 kHz mono qua `inline_data`).
  - Giữ dấu tiếng Việt, tên đường, tên ứng dụng và tên bài hát chính xác hơn khi có mạng & khóa API Gemini.
  - Khi mất mạng, tắt Gemini hoặc gặp lỗi API, hệ thống tự động fallback mượt mà về model offline (`Whisper small` / `Parakeet` / `Canary` / `Kroko`).
- **Hoàn thiện đa ngôn ngữ cho `strings_smart.xml`:**
  - Dịch đầy đủ cho 8 locale còn lại (`de`, `el`, `es`, `fr`, `it`, `pt`, `ru`, `zh`), đồng bộ với `en` và `vi` (đã qua `python3 tools/check_strings.py`).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.7` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
