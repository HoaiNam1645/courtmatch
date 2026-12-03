Với dự án Courtly hiện tại, nên deploy theo mô hình:

```text
Nginx
├── /              → React build tĩnh
├── /api/*         → Spring Boot :8080
└── /api/v1/media  → Spring Boot phục vụ ảnh

Spring Boot :8080
├── PostgreSQL + PostGIS
└── FastAPI AI :8001 (chỉ localhost)
```

## 1. Chuẩn bị server

Khuyến nghị Ubuntu, tối thiểu 2 GB RAM:

```bash
apt update
apt install -y nginx postgresql postgresql-contrib postgis \
  openjdk-21-jdk nodejs npm python3 python3-venv git certbot python3-certbot-nginx
```

Tạo user và thư mục:

```bash
adduser --system --group --home /opt/courtly courtly

mkdir -p /opt/courtly/backend
mkdir -p /opt/courtly/user-web
mkdir -p /opt/courtly/ai-service/artifacts
mkdir -p /opt/courtly/uploads

chown -R courtly:courtly /opt/courtly
```

## 2. Cấu hình domain

Trên DNS, tạo bản ghi:

```text
A  @    → 134.209.105.52
A  www  → 134.209.105.52
```

Thay domain ví dụ bên dưới bằng domain thực tế, chẳng hạn `courtmatch.tech`.

## 3. Chuẩn bị database

```bash
sudo -u postgres psql
```

```sql
CREATE USER courtly WITH PASSWORD 'MAT_KHAU_DATABASE_MANH';
CREATE DATABASE courtly OWNER courtly;

\c courtly

CREATE EXTENSION postgis;
CREATE EXTENSION btree_gist;
CREATE EXTENSION pg_trgm;
CREATE EXTENSION unaccent;

GRANT ALL ON SCHEMA public TO courtly;
```

Flyway của backend sẽ tự tạo và cập nhật bảng khi backend khởi động.

## 4. Đưa source code lên server

```bash
cd /opt/courtly
git clone git@github.com:HoaiNam1645/courtmatch.git source
chown -R courtly:courtly source
```

Hoặc cập nhật source đã có:

```bash
cd /opt/courtly/source
sudo -u courtly git pull origin main
```

## 5. Cấu hình backend

Tạo `/opt/courtly/source/backend/.env`:

```properties
DB_URL=jdbc:postgresql://localhost:5432/courtly
DB_USERNAME=courtly
DB_PASSWORD=MAT_KHAU_DATABASE_MANH

JWT_SECRET=CHUOI_NGAU_NHIEN_TOI_THIEU_32_KY_TU
JWT_EXPIRATION_MINUTES=1440

CORS_ALLOWED_ORIGINS=https://courtmatch.tech,https://www.courtmatch.tech
PUBLIC_BASE_URL=https://courtmatch.tech
UPLOAD_DIR=/opt/courtly/uploads

SEED_ENABLED=false
SERVER_PORT=8080

MAIL_ENABLED=true
MAIL_HOST=smtp-relay.brevo.com
MAIL_PORT=2525
MAIL_USERNAME=TAI_KHOAN_BREVO
MAIL_PASSWORD=SMTP_KEY_BREVO
MAIL_FROM_ADDRESS=noreply@courtmatch.tech
MAIL_FROM_NAME=Courtly

AI_SERVICE_ENABLED=true
AI_SERVICE_URL=http://127.0.0.1:8001
AI_SERVICE_TOKEN=TOKEN_DUNG_CHUNG_VOI_AI
AI_ARTIFACT_DIR=/opt/courtly/source/ai-service/artifacts
```

Sinh JWT và AI token:

```bash
openssl rand -hex 32
```

Lưu ý: Courtly hiện thanh toán trực tiếp giữa người chơi và chủ sân, không dùng luồng SePay cũ. Không cần cấu hình các biến `SEPAY_*` dù chúng vẫn còn trong file mẫu.

Build backend:

```bash
cd /opt/courtly/source/backend
sudo -u courtly ./mvnw clean package -DskipTests
```

## 6. Tạo service backend

Tạo `/etc/systemd/system/courtly-backend.service`:

```ini
[Unit]
Description=Courtly Backend
After=network.target postgresql.service

[Service]
User=courtly
Group=courtly
WorkingDirectory=/opt/courtly/source/backend
Environment=SPRING_PROFILES_ACTIVE=prod
ExecStart=/usr/bin/java -Xms256m -Xmx768m -jar target/courtly-backend-0.0.1-SNAPSHOT.jar
Restart=on-failure
RestartSec=10
NoNewPrivileges=true

[Install]
WantedBy=multi-user.target
```

Khởi động:

```bash
systemctl daemon-reload
systemctl enable --now courtly-backend
systemctl status courtly-backend
```

Kiểm tra:

```bash
curl http://127.0.0.1:8080/actuator/health
journalctl -u courtly-backend -f
```

## 7. Deploy AI service

Không cần huấn luyện trên server. Huấn luyện local rồi upload artifact.

Trên server:

```bash
cd /opt/courtly/source/ai-service
python3 -m venv .venv
.venv/bin/pip install -r deploy/requirements-serve.txt
```

Tạo `/opt/courtly/source/ai-service/.env`:

```properties
AI_SERVICE_TOKEN=TOKEN_DUNG_CHUNG_VOI_BACKEND
```

Điều chỉnh đường dẫn trong [courtly-ai.service](/Users/mac/Booking/ai-service/deploy/courtly-ai.service) cho khớp `/opt/courtly/source/ai-service`, sau đó:

```bash
cp deploy/courtly-ai.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now courtly-ai
```

Kiểm tra:

```bash
curl http://127.0.0.1:8001/health
journalctl -u courtly-ai -f
```

Nếu chưa có model AI, backend vẫn sử dụng thuật toán baseline. Có thể tạm đặt:

```properties
AI_SERVICE_ENABLED=false
```

## 8. Build frontend

```bash
cd /opt/courtly/source/user-web
```

Tạo `.env.production`:

```properties
VITE_API_BASE_URL=https://courtmatch.tech
```

Build:

```bash
npm ci
npm run lint
npm run build
```

Copy kết quả:

```bash
mkdir -p /var/www/courtly
cp -r dist/. /var/www/courtly/
chown -R www-data:www-data /var/www/courtly
```

## 9. Cấu hình Nginx

Tạo `/etc/nginx/sites-available/courtly`:

```nginx
server {
    listen 80;
    server_name courtmatch.tech www.courtmatch.tech;

    root /var/www/courtly;
    index index.html;

    client_max_body_size 6M;

    location / {
        try_files $uri $uri/ /index.html;
    }

    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;

        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;

        proxy_connect_timeout 10s;
        proxy_read_timeout 60s;
    }
}
```

Kích hoạt:

```bash
ln -s /etc/nginx/sites-available/courtly /etc/nginx/sites-enabled/courtly
nginx -t
systemctl reload nginx
```

## 10. Bật HTTPS

```bash
certbot --nginx \
  -d courtmatch.tech \
  -d www.courtmatch.tech
```

Kiểm tra tự gia hạn:

```bash
certbot renew --dry-run
```

## 11. Kiểm tra sau deploy

```bash
curl https://courtmatch.tech/api/v1/venues
curl http://127.0.0.1:8080/actuator/health
curl http://127.0.0.1:8001/health
```

Trên giao diện cần kiểm tra tối thiểu:

- Đăng ký và nhận email xác minh.
- Đăng nhập ba vai trò.
- Tìm kiếm sân, bản đồ và marker.
- Chọn lịch, tạo booking và chủ sân duyệt.
- Thanh toán trực tiếp và xác nhận đã nhận tiền.
- Ghép cặp nhiều người chơi bằng các phiên trình duyệt riêng.
- Tạo và ghi nhận trận đấu.
- Upload và hiển thị ảnh sân.
- Trang quản trị và các scheduled job.

## Quy trình cập nhật lần sau

```bash
cd /opt/courtly/source
git pull origin main

cd backend
./mvnw clean package -DskipTests
systemctl restart courtly-backend

cd ../user-web
npm ci
npm run build
rsync -a --delete dist/ /var/www/courtly/

systemctl reload nginx
```

Trước mỗi lần cập nhật database:

```bash
sudo -u postgres pg_dump -Fc courtly \
  > /opt/courtly/backups/courtly-$(date +%Y%m%d-%H%M).dump
```

Không nên chạy nhiều instance backend ở thời điểm hiện tại vì scheduled job và giới hạn OTP đang thiết kế cho một instance.