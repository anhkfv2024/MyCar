# myCar v1.2.20

Sửa lỗi **Gemini không tìm được giá xăng/thông tin mới**, thêm nút **Kiểm tra kết nối Gemini**, khôi phục **kéo/pan và tìm kiếm trên Google Maps mod (`microG Maps`)** ở Mode chính, và cập nhật **la bàn tĩnh** khi xe đứng yên.

## Thay đổi chính
- **Gemini & nút Kiểm tra kết nối (`GeminiBrain.kt`, `AssistantSettings.kt`, `CarSettingsScreen.kt`, `AssistantVietnamese.kt`, `CarAssistant.kt`):**
  - Lưu khóa API & model tùy chỉnh ngay khi gõ/dán; thêm nút xem lại khóa (`ABC`/`••••`), cảnh báo nếu mục trên đang chọn trợ lý ngoài thay vì `myCar`, và nút **Kiểm tra kết nối Gemini** trên cả điện thoại lẫn màn hình xe (hiển thị model đang dùng, trạng thái Google Search, độ trễ và mã lỗi HTTP chi tiết).
  - Loại bỏ model ảo (`gemini-3.8-flash`, `gemini-3.7-flash`, `gemini-3.5-flash-lite`) khỏi danh sách dự phòng, dùng model thật (`gemini-2.5-flash`, `gemini-flash-latest`, ...), tăng timeout lên `22s` (watchdog `35s`), neo parser vào `"candidates"` và tránh nhận nhầm `"xem tin tức ..."` thành đọc tin nhắn.
- **Google Maps mod (`microG Maps`) trên Mode chính (`CarAppStage.kt`, `CarServices.kt`, `HomePager.kt`, `CarHomeScreen.kt`, `CarAppConnection.kt`, `TemplateChrome.kt`, `TemplateParts.kt`):**
  - Chặn `CarServices.browse` bind đè lên cùng app điều hướng đang chạy ở `CarServices.nav` và tự khôi phục surface khi quay lại trang bản đồ.
  - Gộp gesture trong `SurfaceHost` và consume chuyển động ở `PointerEventPass.Main` để `HorizontalPager` không cướp thao tác kéo bản đồ; tự bật `PanModeDelegate` khi kéo/zoom và đổi icon Pan sang mũi tên 4 hướng.
  - Thêm nút **Tìm kiếm** (tự ẩn khi rảnh) mở thanh tìm điểm đến + bàn phím `CarKeyboard` + nhập giọng nói gửi thẳng tới bản đồ.
- **La bàn tĩnh khi đứng yên (`HomeWidgets.kt`):**
  - Dùng cảm biến `TYPE_ROTATION_VECTOR` (fallback `TYPE_GEOMAGNETIC_ROTATION_VECTOR`) để cập nhật `Hướng` khi tốc độ `< 5 km/h`, tự chuyển sang GPS bearing khi xe chạy `≥ 5 km/h`.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.19` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
