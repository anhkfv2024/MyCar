# myCar v1.2.1

Bản sửa lỗi giúp nhận tín hiệu **Vietmap Live Feed (`org.ungoogled.VM_FEED`)** ổn định trên Android 11–17, giữ bong bóng cảnh báo luôn hiển thị và bổ sung công cụ kiểm tra nhanh.

## Khắc phục & Cải tiến
- **Khắc phục không nhận broadcast trên Android 11–17**:
  - Thêm `android:forceQueryable="true"`, khai báo `<queries>` cho `vn.vietmap.live` / `vn.vietmap.live.feed` / `org.ungoogled.VM_FEED` và bổ sung `VmFeedManifestReceiver` (`exported="true"`).
  - Tăng cường đọc danh sách `alerts` (`Bundle[]` / fallback `Parcelable[]` / `ArrayList`) an toàn trên mọi phiên bản Android.
- **Bong bóng cảnh báo luôn hiển thị khi bật**:
  - Không còn biến mất khi chưa nhận gói tin đầu tiên hoặc khi dừng đèn đỏ: hiển thị tốc độ GPS hiện tại kèm huy hiệu `VM` trong lúc chờ tín hiệu `org.ungoogled.VM_FEED`, kéo thả mượt mà và không bị gián đoạn khi số lượng cảnh báo thay đổi.
  - TTL thông minh dùng đồng hồ đơn điệu (`elapsedRealtime`): 30 giây khi xe chạy (`> 3 km/h`), 5 phút khi xe dừng (`<= 3 km/h`).
- **Mặc định bật & dễ tìm hơn**:
  - Mặc định bật **Cảnh báo từ Vietmap Live** và **Bong bóng cảnh báo nổi** (vẫn có công tắc tắt hoàn toàn để về nguyên bản).
  - Hiển thị công tắc ngay trong **Dashboard → Tùy chỉnh (⚙️)**, **Cài đặt → Shizuku** và **Cài đặt → Màn hình xe**.
  - Thêm dòng trạng thái nhận tín hiệu trực tiếp và nút **Thử cảnh báo mẫu** để kiểm tra ngay khi đỗ xe.

## Cập nhật
- Ký bằng chữ ký `release` cố định: cài đè trực tiếp lên `v1.2.0` / `v1.1.0` mà **giữ nguyên toàn bộ cài đặt**.
