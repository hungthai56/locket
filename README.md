# Locket — v0.2.0 (offline)

Ứng dụng ảnh cá nhân Android lấy cảm hứng từ bố cục Locket, không liên kết với Locket Labs. Không có tài khoản, máy chủ, Firebase, Google Drive, quảng cáo hoặc quyền INTERNET. Không thể tự gửi ảnh sang thiết bị khác.

## Sử dụng
- Mở app là camera vuông, nền tối, nút chụp viền vàng. Camera trước/sau, đèn flash, thư viện ảnh.
- Chụp / chọn ảnh → xem trước → thêm chú thích tùy chọn → lưu.
- Lịch sử dạng lưới, xem từng ảnh và xóa ảnh.
- Widget màn hình chính hiển thị ảnh mới nhất đã lưu. Thay đổi ngay khi lưu/xóa trong app; chạm widget để mở camera.
- Ảnh lưu trong thư mục riêng files/photos của ứng dụng, không xuất ảnh gốc ra thư viện. Chỉ lưu JPEG đã nén, tối đa 100.000 byte (100 KB thập phân), cạnh vuông tối đa 1080px. Giảm chất lượng JPEG rồi giảm kích thước nếu cần; ảnh có thể nhỏ hơn 100 KB. Camera đọc ảnh gốc trong RAM và không ghi bản gốc ra file. Ảnh chọn từ thư viện không bị sửa hoặc xóa bản gốc.
- Xóa dữ liệu app hoặc gỡ app sẽ mất toàn bộ ảnh đã lưu. Không tự sao lưu cloud. Chú thích là dữ liệu riêng; không lưu thêm bản ảnh lớn.
- Font hệ thống sans-serif gần phong cách Locket; không có font độc quyền hoặc tài sản lấy từ APK chính thức.

## Cài đặt
Android 8 trở lên. GitHub Actions → Build Locket APK → run thành công → Artifacts → Locket-v0.2.0 → giải nén và cài app-debug.apk. Đây là APK debug; các runner có thể dùng khóa ký khác nhau, nếu không cài đè được, hãy lưu lại ảnh quan trọng trước khi gỡ app. Chưa có cơ chế export/sao lưu trong bản này.

Cài local: JDK 17, Gradle 8.9, Android SDK 35; gradle :app:assembleDebug.

## Kiểm thử trên máy thật
- Tắt Wi-Fi/data, chụp ảnh trước/sau, chọn ảnh thư viện, lưu nhiều ảnh.
- Kiểm tra kích thước từng file trong màn hình chi tiết không vượt 100 KB.
- Khởi động lại app, kiểm tra lịch sử và chú thích.
- Thêm widget 2x2, lưu ảnh mới và xóa ảnh mới nhất, kiểm tra widget.
- Thử ảnh nhiều chi tiết, ảnh xoay, quyền camera bị từ chối, máy thiếu flash.
- Mã nguồn được build trên CI; thiết bị thật cần xác minh riêng.
