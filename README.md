# SocialX

REST API cho tài khoản người dùng, phân quyền và các tương tác bài viết. Dự án sử dụng Java 21, Spring Boot 4, Spring Security, JPA, MySQL, Lombok và MapStruct.

## Chạy bằng Java

Cần JDK 21 trở lên, Maven 3.9 và MySQL. Tạo database trước khi chạy:

```sql
CREATE DATABASE socialx CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

Thiết lập biến môi trường trong PowerShell:

```powershell
$env:DBMS_CONNECTION = "jdbc:mysql://localhost:3306/socialx"
$env:DBMS_USERNAME = "root"
$env:DBMS_PASSWORD = "your-database-password"
$keyBytes = New-Object byte[] 64
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($keyBytes)
$env:JWT_SIGNER_KEY = [Convert]::ToBase64String($keyBytes)
$env:ADMIN_USERNAME = "admin"
$env:ADMIN_PASSWORD = "your-admin-password"
mvn spring-boot:run
```

Ứng dụng chạy tại `http://localhost:8001/identity`. Swagger UI nằm tại `/identity/swagger-ui/index.html`.

`ADMIN_PASSWORD` chỉ dùng để tạo tài khoản admin khi username đó chưa tồn tại. Nếu không đặt biến này, ứng dụng vẫn tạo role `USER`, `ADMIN` và permission `READ`, nhưng không tạo tài khoản admin. Thay đổi biến này không đổi mật khẩu của tài khoản đã tồn tại.

`JWT_SIGNER_KEY` phải có ít nhất 64 byte UTF-8. Các lần khởi động và các instance phải dùng cùng một key để xác thực được token đã cấp. Spring đọc trực tiếp biến môi trường; file `.env` chỉ được Docker Compose sử dụng.

## Chạy bằng Docker Compose

```powershell
Copy-Item .env.example .env
```

Điền mật khẩu database và `JWT_SIGNER_KEY` vào `.env`. Có thể tạo giá trị key bằng đoạn PowerShell ở trên rồi lấy `$env:JWT_SIGNER_KEY`. Điền `ADMIN_PASSWORD` nếu cần tạo tài khoản quản trị.

```powershell
docker compose up --build -d
docker compose logs -f app
```

API dùng cổng `8001`; MySQL có thể truy cập từ máy chủ qua `localhost:3307`. Dữ liệu MySQL được giữ trong volume `mysql-data`.

## API tài khoản

Các đường dẫn dưới đây có tiền tố `/identity`.

| Method | Đường dẫn | Chức năng | Quyền |
| --- | --- | --- | --- |
| POST | `/users` | Đăng ký | Công khai |
| POST | `/auth/token` | Đăng nhập | Công khai |
| POST | `/auth/log-in` | Đăng nhập bằng đường dẫn cũ | Công khai |
| POST | `/auth/introspect` | Kiểm tra token | Công khai |
| POST | `/auth/refresh` | Đổi token | Công khai, cần JWT hợp lệ cho refresh |
| POST | `/auth/logout` | Vô hiệu hóa token | Công khai |
| GET | `/users/my-info` | Thông tin tài khoản hiện tại | Đã đăng nhập |
| GET | `/users` | Danh sách tài khoản | Admin |
| GET | `/users/{id}` | Chi tiết tài khoản | Chính chủ hoặc admin |
| PUT | `/users/{id}` | Cập nhật tài khoản | Chính chủ hoặc admin |
| DELETE | `/users/{id}` | Xóa tài khoản | Admin |
| GET | `/roles` | Danh sách role | Admin hoặc permission `READ` |
| POST, DELETE | `/roles`, `/roles/{name}` | Quản lý role | Admin |
| GET, POST, DELETE | `/permissions`, `/permissions/{name}` | Quản lý permission | Admin |

Đăng ký:

```json
{
  "username": "student01",
  "password": "password123",
  "email": "student@example.com",
  "dob": "2003-05-20"
}
```

Username dài 4–50 ký tự; mật khẩu có ít nhất 8 ký tự và không quá 72 byte UTF-8. Email và ngày sinh là tùy chọn; nếu gửi ngày sinh thì tuổi phải từ 10 trở lên. Tài khoản mới luôn nhận role `USER`.

Đăng nhập:

```json
{"username": "student01", "password": "password123"}
```

Response sử dụng cấu trúc riêng của SocialX:

```json
{
  "code": 1101,
  "message": "Đăng nhập thành công",
  "data": {"token": "<jwt>", "authenticated": true}
}
```

Gửi token khi gọi API được bảo vệ:

```http
Authorization: Bearer <jwt>
```

Introspect, refresh và logout đều nhận body `{"token":"<jwt>"}`. Introspect trả về `data.valid`; token sai định dạng cũng trả về `false`.

Khi cập nhật tài khoản, trường không được gửi sẽ giữ nguyên. Chỉ admin được gửi trường `roles`; người dùng thường không thể tự cấp quyền. Không trả mật khẩu hoặc password hash trong response.

## JWT và phân quyền

JWT được ký HS512, có `iss = socialx`, `sub = userId`, `iat`, `exp`, `jti` và `scope`. Role được đưa vào scope dưới dạng `ROLE_USER`, `ROLE_ADMIN`; permission giữ tên gốc, ví dụ `READ`. Spring Security chuyển các giá trị này thành authority mà không thêm prefix.

Token mặc định có hiệu lực truy cập API trong 3.600 giây. Chính token đó có thể được dùng để refresh trong 36.000 giây tính từ `iat`, kể cả khi đã hết hạn truy cập API. Mỗi lần refresh tạo token mới và vô hiệu hóa token cũ. Không có một refresh token riêng.

Logout lưu `jti` vào bảng `invalidated_token`. Bản ghi được giữ đến hết thời hạn refresh của token. Gọi logout nhiều lần có cùng kết quả. API được bảo vệ kiểm tra danh sách token đã vô hiệu hóa ở mỗi request; ứng dụng không dùng HTTP session để đăng nhập.

Role và permission nằm trong token tại thời điểm cấp. Sau khi admin thay đổi quyền, tài khoản cần đăng nhập lại hoặc refresh để nhận scope mới.

## Cấu trúc code

```text
controller/   Nhận request và trả ApiResponse
service/      Xử lý tài khoản, JWT và nghiệp vụ tương tác
repository/   Truy cập database bằng Spring Data JPA
entity/       User, Role, Permission, InvalidatedToken và dữ liệu bài viết
dto/          Dữ liệu đầu vào và đầu ra của API
mapper/       Chuyển DTO và entity bằng MapStruct
config/       Security, CORS, JWT decoder và dữ liệu khởi tạo
validator/    Kiểm tra tuổi từ ngày sinh
exception/    Chuyển lỗi nghiệp vụ và validation thành HTTP response
```

`User` liên kết nhiều-nhiều với `Role`; `Role` liên kết nhiều-nhiều với `Permission`. Phần bài viết, bình luận và lượt thích lấy `userId` từ JWT để xác định người thao tác.

## Kiểm thử và build

```powershell
mvn test
mvn clean verify
```

Test dùng H2 ở chế độ MySQL và cấu hình riêng trong `src/test/resources/application-test.yaml`, không cần MySQL đang chạy. Bộ test kiểm tra đăng ký, mật khẩu, JWT, refresh, logout, phân quyền, cập nhật hồ sơ, CORS và API bài viết. Các test này không thay thế việc kiểm tra database MySQL khi triển khai.
