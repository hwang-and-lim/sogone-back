# sogone-back

## 배포 (미니 PC)

앱·PostgreSQL·Redis는 Docker Compose로, HTTPS는 호스트에 설치한 Nginx + certbot이 맡는다.

1. 서버에 Docker·Docker Compose·Nginx 설치, 방화벽은 SSH·80·443만 연다 (`ufw allow OpenSSH`, `ufw allow 'Nginx Full'`).
2. 공유기에서 80·443을 서버로 포트포워딩하고, 도메인 DNS(A 레코드)를 서버 공인 IP로 지정한다.
3. 저장소를 받고 `.env.example`을 복사해 `.env`를 채운다 (`chmod 600 .env`, 절대 커밋하지 않기).
   - 운영 값: `SPRING_PROFILES_ACTIVE=prod`, 새 `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `KAKAO_REDIRECT_URI`, `APNS_SANDBOX=false`
   - `DB_URL`·`REDIS_HOST`는 compose가 컨테이너 주소로 덮어쓴다.
4. 앱 실행: `docker compose -f docker-compose.prod.yaml up -d --build` (Flyway 마이그레이션은 기동 때 자동, 앱은 `127.0.0.1:8080`에만 열림)
5. Nginx: `deploy/nginx/sogone.conf`를 `/etc/nginx/sites-available/sogone`로 복사해 `server_name`을 바꾸고 켠 뒤, `sudo certbot --nginx -d 도메인 --redirect`로 HTTPS를 붙인다 (갱신 자동).
6. 확인: `docker compose -f docker-compose.prod.yaml logs -f sogone-backend`, `https://도메인/api/genres`
7. 업데이트: `git pull && docker compose -f docker-compose.prod.yaml up -d --build`
8. 백업: `deploy/backup.sh`를 cron에 등록하고, 백업 파일은 서버 밖에도 보관한다.

Nginx 대신 Caddy로 HTTPS를 처리하려면 `.env`에 `DOMAIN`을 넣고 `--profile caddy`를 붙여 실행한다 (호스트 Nginx는 끄기).
포트포워딩이 어려우면 Cloudflare Tunnel로 `http://localhost:8080`을 연결한다.
