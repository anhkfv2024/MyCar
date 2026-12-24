# myCar v1.1.0

Bản phát hành tùy chỉnh tiếp theo của myCar, bổ sung ứng dụng Shizuku ngay trên màn hình chính, trợ lý giọng nói tiếng Việt, nhạc/truyền hình Việt Nam và chữ ký release cố định.

## Tính năng mới
- **Ứng dụng Shizuku ngay trên Launcher & thanh Dock**: Các ứng dụng đã tích chọn trong **Cài đặt → Shizuku** xuất hiện trực tiếp trên màn hình ứng dụng xe (nhóm *Chia sẻ màn hình*), ghim được lên thanh Dock, mở thẳng vào màn hình ảo `VirtualDisplay` (tự chuyển sang phản chiếu nếu Shizuku chưa sẵn sàng) và mở được bằng giọng nói (*"Mở …"*).
- **Trợ lý giọng nói Tiếng Việt rảnh tay**: Hỗ trợ nhận lệnh và phản hồi tiếng Việt đầy đủ (dẫn đường, gọi điện, điều khiển nhạc, đọc & trả lời tin nhắn, hỏi giờ/thời tiết, mở ứng dụng, trợ giúp) qua mô hình Whisper small (offline) hoặc bộ nhận diện giọng nói của điện thoại.
- **Nhạc & Truyền hình Việt Nam**:
  - Thêm **Zing MP3** và **NhacCuaTui** vào danh sách dịch vụ nhạc Web.
  - Thêm phím chọn nhanh danh sách IPTV công khai (**Truyền hình Việt Nam** và **iptv-org · Tiếng Việt**) trong mục **Cinema → Truyền hình**.
- **Chữ ký Release cố định & Tự động kiểm tra cập nhật**:
  - Ký APK bằng khóa `release` cố định từ GitHub Secrets: từ bản `v1.1.0` trở đi, mọi bản cập nhật sau đều cài đè trực tiếp và **giữ nguyên toàn bộ cài đặt**.
  - Trỏ bộ kiểm tra cập nhật trong ứng dụng về `anhkfv2024/MyCar`.
  - *Lưu ý khi nâng cấp từ `v1.0.1`*: Do chuyển sang chữ ký cố định mới, bạn cần gỡ bản `v1.0.1` đúng 1 lần duy nhất trước khi cài `v1.1.0`. Từ các bản sau (`v1.1.1+`) chỉ cần cài đè.
