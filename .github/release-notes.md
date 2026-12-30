# myCar v1.2.29

Tối ưu giao diện chia đôi màn hình (`800×480`), bỏ khoảng đệm dư ở đáy để hiển thị **full chiều cao**, thêm **tay nắm mũi tên thu gọn** cho nút nổi bên phải (YouTube / Shizuku) và dãy bong bóng dock bên trái (Roger), cùng chỉnh tiêu đề màn xem trước.

## Thay đổi chính
- **Full chiều cao & tự ẩn thanh chấm trang (`HomePager.kt`):**
  - Bỏ `bottomClearance` dư ở đáy (`= 0.dp`) để 2 ô Vietmap Live và YouTube kéo sát full chiều cao.
  - Thu gọn `PageDots` (`44.dp` → `26.dp`) và cho **tự ẩn sau 3 giây** trên các trang của tài xế (hiện lại khi chuyển trang).
  - Giảm khe giữa các ô xuống `4.dp` trên màn thấp (`<= 520.dp`).
- **Tay nắm thu gọn `‹` cho ô YouTube & Shizuku (`HomePager.kt`, `WebApp.kt`):**
  - Thêm `CollapsibleTileControls` ở mép giữa bên phải (`CenterEnd`), thay cục `← / ⛶` ở góc trên phải để không che icon đầu trang YouTube hay góc trên phải bản đồ.
  - Chạm để bung `←`, `⛶`, `×` và tự thu gọn sau 4 giây.
- **Tối ưu DPI cho ô Shizuku hẹp (`HomePager.kt`):**
  - Với ô có chiều rộng `<= 480px` (như chia đôi trên `800×480`), tự hạ DPI xuống `0.75×` (sàn `120 dpi`) để Vietmap Live có thêm không gian hiển thị, giảm đè chữ giữa cảnh báo tốc độ và đồng hồ.
- **Tay nắm mũi tên `›` / `‹` cho bong bóng dock bên trái (`DockBubbles.kt`):**
  - Trên màn Home, dãy bong bóng dock mặc định ẩn gọn sau tay nắm `›` (`20×44.dp`) ở mép giữa bên trái (`CenterStart`); chạm để bung ra và tự thu gọn sau 6 giây.
- **Tiêu đề màn "Xem trước màn hình xe" (`CarPreviewScreen.kt`):**
  - Đổi sang `titleLarge` trên 1 dòng gọn gàng (`maxLines = 1`, `TextOverflow.Ellipsis`).

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.28` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
