# Hung Locket v0.1.0

Ứng dụng Android native Kotlin chia sẻ ảnh riêng tư giữa bạn bè, dùng một Google Drive của chủ ứng dụng. Mã nguồn Android, API PHP/MySQL và GitHub Actions.

## Trạng thái
Bản MVP: tài khoản, kết bạn bằng mã, camera CameraX, chọn ảnh, nén JPEG vuông tối đa 1080px, gửi cho nhiều bạn, lịch sử, widget ảnh nhận gần nhất, Firebase tùy chọn và đồng bộ nền dự phòng. Chưa có QR, reaction, chat, widget riêng từng bạn, tài khoản khôi phục mật khẩu hoặc bản phát hành ký chính thức. Không phải ứng dụng Locket chính thức.

## 1. Build APK
- GitHub → Actions → Build Hung Locket APK → Run workflow (hoặc chạy tự động khi push main).
- Mở run thành công, tải artifact Hung-Locket-v0.1.0, giải nén và cài app-debug.apk.
- Android 8 trở lên. APK debug dùng thử; khóa debug trên runner có thể thay đổi, nên chưa bảo đảm cài đè các bản khác. Không xóa dữ liệu app nếu chưa cần.
- Nếu build local: JDK 17, Android SDK 35, Gradle 8.9, chạy gradle :app:assembleDebug.

## 2. Cài API trên cPanel
1. Tạo MySQL database và user có quyền trên database. Import server/schema.sql vào database trống qua phpMyAdmin.
2. Copy nội dung **server/public/** (index.php và .htaccess) vào thư mục web mới, ví dụ public_html/locket/. Không upload cả server/ vào web root.
3. Copy server/config.example.php thành **/home/CPANEL_USER/hung-locket-config.php**, nằm ngoài public_html (hoặc đặt biến môi trường HUNG_LOCKET_CONFIG trỏ đến file private). Nếu domain có document root khác, đặt biến môi trường phù hợp. Điền DSN, DB user, DB password, mã tham gia dài ngẫu nhiên ít nhất 16 ký tự.
4. PHP 8.3 với PDO MySQL, curl, mbstring, openssl. Bật HTTPS; bảo đảm PHP nhận Authorization header. Không tắt xác minh TLS.
5. Mở https://YOUR-DOMAIN/locket/index.php?a=health để kiểm tra route. Health không xác minh DB hoặc Drive.
6. Trong app nhập https://YOUR-DOMAIN/locket/ (hoặc đường dẫn đầy đủ index.php). Đăng ký bằng mã tham gia, tạo ít nhất 2 tài khoản. Từng người đăng nhập riêng.

## 3. Dùng Google Drive cá nhân làm kho ảnh
- Tạo dự án Google Cloud, bật Google Drive API.
- Cấu hình Google Auth Platform / consent screen. Tạo OAuth client loại Web application. Thêm chính xác redirect URI https://developers.google.com/oauthplayground vào Authorized redirect URIs.
- Vào https://developers.google.com/oauthplayground/ → Settings → Use your own OAuth credentials → nhập client ID/secret trực tiếp tại Google.
- Authorize scope https://www.googleapis.com/auth/drive.file, đăng nhập đúng tài khoản Drive dùng chung, cấp quyền, Exchange authorization code for tokens.
- Copy client ID, secret và refresh token vào config private trên hosting; không gửi qua chat, không commit. Không dùng service account để thay cho Drive cá nhân.
- Mặc định ảnh nằm ở My Drive root, tên locket-*.jpg. drive_folder_id để trống hoặc dùng folder do cùng OAuth client tạo (drive.file không tự cấp quyền truy cập folder bất kỳ).
- External OAuth ở Testing thường có refresh token hết hạn sau 7 ngày; khi vận hành lâu dài cần cấu hình publishing phù hợp và tuân thủ yêu cầu Google.
- Không bật chia sẻ công khai. API kiểm tra người gửi/người nhận trước khi tải ảnh.
- Drive có giới hạn quota/dung lượng; dành cho nhóm nhỏ. Bảo vệ config và sao lưu DB riêng, vì DB chứa ánh xạ ảnh, tài khoản và quyền xem.

## 4. Firebase (để cập nhật gần tức thì)
APK vẫn chạy nếu chưa có Firebase; WorkManager đồng bộ dự phòng khoảng 15 phút trở lên tùy Android.
1. Tạo Firebase project, thêm app Android package vn.hung.locket, tải google-services.json.
2. Build local: đặt file tại app/google-services.json. GitHub: mã hóa Base64 file, tạo repository Actions secret GOOGLE_SERVICES_JSON_BASE64 (không upload file vào repo).
3. Tạo Firebase service account key có quyền gửi FCM HTTP v1. Lưu JSON private ngoài public_html trên hosting, điền đường dẫn tuyệt đối vào firebase_credentials. Bật FCM API. Không dùng credential này cho Drive.
4. Build lại APK. Đăng nhập trên mỗi máy để app đăng ký FCM token. Cấp quyền thông báo nếu Android yêu cầu.
5. Thêm widget: nhấn giữ màn hình chính → Widgets → Hung Locket → kéo ra màn hình. Gửi ảnh từ tài khoản A sang B; kiểm tra khi app B đóng (không force-stop). Android Doze có thể trì hoãn.

## 5. Smoke test
- Đăng ký A/B, sao chép mã của B, thêm ở A (mã bí mật 16 ký tự hoạt động như lời mời, hai bên tự thành bạn).
- Gửi một ảnh đến B, mở lịch sử ở B, kiểm tra Drive có đúng một file.
- Đăng nhập tài khoản C không được gửi ảnh: API image phải trả 404 nếu C đoán ID.
- Đăng xuất B: widget phải trở về placeholder. Login lại → làm mới widget.
- Không cấp FCM thì dùng nút làm mới hoặc chờ lần chạy nền; có FCM kiểm tra thông báo và widget.
- Chưa có kiểm thử thiết bị thật hoặc tích hợp Google Drive thật khi chưa cung cấp môi trường.

## Bảo mật và giới hạn MVP
Mật khẩu băm bằng password_hash, phiên ngẫu nhiên lưu dạng hash trên server, mã tham gia hạn chế đăng ký, token lưu riêng trong app, HTTPS bắt buộc. Không có mã hóa đầu cuối; chủ Drive/server có thể đọc ảnh. Mã kết bạn cần giữ riêng. Không công khai server trước khi bổ sung kiểm thử, hạn mức gửi ảnh, cơ chế thu hồi bạn bè/tài khoản, quản lý phiên, phân trang đầy đủ, chính sách lưu/xóa dữ liệu và ký APK ổn định. Các thao tác gửi có thể chậm vì FCM gửi đồng bộ. Build và tích hợp thật cần kiểm tra.
