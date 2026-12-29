# myCar v1.2.17

Bổ sung **Widget Đồng hồ tốc độ + Biển báo + La bàn + Trip** trên trang Home chia ô, **Tự động lưu vị trí đỗ xe ("Tìm xe của tôi")** trên điện thoại, và **Chip gợi ý 1 chạm** trên màn Trợ lý.

## Thay đổi chính
- **Widget Đồng hồ tốc độ + Biển báo Vietmap + La bàn + Trip (`TripCompass.kt`, `HomeWidgets.kt`, `HomePages.kt`, `HomePager.kt`, `CarPagesSettings.kt`):**
  - Thêm widget `widget:speedometer` để gắn vào các trang Home chia ô (tốc độ số lớn, biển báo giới hạn Vietmap đổi màu theo dung sai, la bàn 8 hướng, quãng đường & thời gian chuyến đi).
  - Chạm để đặt lại chuyến đi; nhấn giữ để đổi nội dung ô Home. Chỉ lắng nghe GPS khi widget đang hiển thị.
- **Tự động lưu vị trí đỗ xe (`ParkedCar.kt`, `ParkedCarCard.kt`, `HomeScreen.kt`, `WirelessLink.kt`):**
  - Tự động ghim tọa độ GPS cuối cùng khi xe ngắt kết nối Bluetooth (**0% pin nền**).
  - Hiển thị thẻ **Vị trí đỗ xe** ngay trên màn chính điện thoại kèm nút **Chỉ đường** (đi bộ Google Maps), **Chia sẻ** và **Xóa**.
- **Chip gợi ý 1 chạm trên màn Trợ lý (`AssistantOverlay.kt`):**
  - Khi bấm micrô, hiện dãy nút cuộn ngang: *⛽ Cây xăng · ⚡ Trạm sạc · 🍜 Quán ăn · 💰 Giá xăng*, bấm là gửi lệnh trực tiếp qua `CarAssistant.runPhrase(...)`.
- **Bản địa hóa 10 ngôn ngữ:**
  - Bổ sung đầy đủ 10 chuỗi mới (`car_widget_speedometer`, `car_widget_trip_reset_hint`, `parked_car_*`, `assistant_chip_*`) trên cả 10 locale.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.16` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
