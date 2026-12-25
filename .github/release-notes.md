# myCar v1.2.0

Bản phát hành tích hợp cảnh báo giao thông trực tiếp từ **Vietmap Live Feed** lên Dashboard và bong bóng cảnh báo nổi kéo thả được trên mọi màn hình ứng dụng (bao gồm Google Maps mở qua Shizuku).

## Tính năng mới
- **Tích hợp Vietmap Live Feed (`org.ungoogled.VM_FEED`)**:
  - Nhận tốc độ thực tế, biển giới hạn tốc độ, trạng thái vượt tốc độ và danh sách cảnh báo giao thông (camera phạt nguội, biển báo sắp tới/đang hiệu lực kèm icon và khoảng cách).
  - Tự động ẩn/chuyển về tốc độ GPS mặc định sau 30 giây nếu ngừng nhận dữ liệu từ Vietmap Live.
- **Nâng cấp thẻ Tốc độ trên Dashboard**: Hiển thị biển tốc độ giới hạn, đổi nền đỏ khi quá tốc độ và liệt kê đầy đủ các icon cảnh báo + khoảng cách ngay trên Dashboard.
- **Bong bóng cảnh báo nổi kéo di chuyển được**:
  - Hiển thị nổi đè lên các ứng dụng trong myCar và ứng dụng mở qua **Shizuku (`VirtualDisplay`)** (như Google Maps).
  - Hỗ trợ chạm giữ và kéo để di chuyển vị trí tự do trên màn hình xe, tự động lưu lại vị trí đã đặt.
- **Cài đặt bật/tắt linh hoạt (hỗ trợ đủ 10 ngôn ngữ)**:
  - Bổ sung mục **Vietmap Live Feed** trong **Cài đặt** (trên cả điện thoại và màn hình xe) với 2 công tắc độc lập: **Cảnh báo từ Vietmap Live** (mặc định tắt — khi tắt mọi thứ hoạt động nguyên bản như cũ) và **Bong bóng cảnh báo nổi**.

## Cập nhật
- Ký bằng chữ ký `release` cố định: người dùng đang ở `v1.1.0` có thể cài đè trực tiếp hoặc cập nhật qua trình kiểm tra cập nhật trong ứng dụng mà **giữ nguyên toàn bộ cài đặt**.
