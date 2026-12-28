# myCar v1.2.10

Bản sửa nhỏ thu hẹp bộ lọc `AndroidAuto.matches()` để không ẩn nhầm các ứng dụng bên thứ ba.

## Sửa lỗi
- **Không lọc nhầm ứng dụng bên thứ ba:**
  - `AndroidAuto.matches()` chỉ loại đúng package `com.google.android.projection.gearhead` (Android Auto của Google) thay vì khớp chuỗi con `android.auto` / `androidauto` / `android auto` trong package hoặc tên ứng dụng.
  - Áp dụng đồng bộ cho `CarAppCatalog`, `MediaCatalog`, `MessagingCatalog` và `PhoneApps`.
  - Google Maps và các ứng dụng không tương thích host ngoài vẫn được lọc riêng qua `KnownApps.isHidden` / `KnownApps.wontStart`.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.9` và các bản cũ hơn mà **giữ nguyên toàn bộ cài đặt**.
