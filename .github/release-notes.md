# myCar v1.2.18

Thiết kế lại hoàn toàn **Widget Đồng hồ tốc độ** theo phong cách buồng lái xe hơi và luôn hiển thị thẻ **Vị trí đỗ xe** trên màn chính điện thoại kèm nút **Lưu vị trí** thủ công.

## Thay đổi chính
- **Thiết kế lại `SpeedometerWidget` (`HomeWidgets.kt`):**
  - Nền tối gradient độ tương phản cao để chữ & vòng cung nổi bật trên mọi hình nền.
  - Vòng cung đồng hồ tốc độ 260° vẽ bằng `Canvas` có vạch chia, hiệu ứng glow, tự đổi màu theo tốc độ (*xanh dương → vàng gần chạm giới hạn → đỏ quá tốc độ*), kèm nhãn `VM LIVE` / `GPS`.
  - Tự co giãn theo kích thước ô: ô rộng chia 2 cột gồm đồng hồ tốc độ bên trái và cụm **Giới hạn (Vietmap)**, **Hướng (la bàn)**, **3 thẻ Trip** (*Quãng đường · Thời gian · Tối đa km/h*) bên phải; ô nhỏ tự xếp gọn 3 tầng.
- **Nâng cấp thẻ Vị trí đỗ xe (`ParkedCarCard.kt`):**
  - Luôn hiển thị trên màn chính điện thoại (kể cả khi chưa ngắt Bluetooth xe) với nút **Lưu vị trí** thủ công.
  - Báo rõ khi chưa lấy được GPS gần nhất; khi đã lưu hiện **Chỉ đường / Chia sẻ / Xóa**.
- **Bản địa hóa 10 ngôn ngữ:**
  - Bổ sung đầy đủ 8 chuỗi mới (`car_widget_speed_limit`, `car_widget_compass`, `car_widget_trip_*`, `parked_car_empty_detail`, `parked_car_save_button`, `parked_car_no_gps`) trên cả 10 locale.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.17` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
