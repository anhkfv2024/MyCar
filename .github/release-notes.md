# myCar v1.2.3

Bản cập nhật thiết kế lại giao diện bong bóng và thẻ cảnh báo **Vietmap Live Feed** theo phong cách kính tối bán trong suốt giống Vietmap Live, bổ sung 4 kiểu hiển thị linh hoạt.

## Cải tiến & Tính năng mới
- **Bong bóng cảnh báo trong suốt & màu quá tốc độ tinh tế**:
  - Sử dụng nền kính tối bán trong suốt (`alpha = 0.72`) nhìn xuyên bản đồ phía sau, bỏ khung tối quanh từng icon cảnh báo và dùng vạch ngăn mảnh.
  - Khi vượt tốc độ cho phép: bỏ nền đỏ bệt, chỉ chuyển số tốc độ sang màu đỏ (`#FF5252`) kèm viền sáng đỏ (đồng bộ cả trên thẻ Tốc độ của **Dashboard**).
- **4 kiểu hiển thị bong bóng giống Vietmap Live**:
  - **Thẻ 2 tầng** *(mặc định)*: tầng trên hiển thị biển giới hạn + tốc độ, tầng dưới hiển thị các cảnh báo sắp tới.
  - **Ngang đầy đủ**: tốc độ + biển giới hạn | vạch ngăn | các cảnh báo xếp ngang.
  - **Dọc**: xếp dọc từ trên xuống (biển giới hạn → tốc độ → các cảnh báo).
  - **Gọn ngang**: chỉ tốc độ + biển giới hạn.
  - Đổi kiểu dễ dàng tại **Cài đặt → Shizuku / Màn hình xe**, **Cài đặt trên xe** và **Dashboard → Tùy chỉnh (⚙️)**.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.2` / `v1.2.1` / `v1.2.0` / `v1.1.0` mà **giữ nguyên toàn bộ cài đặt**.
