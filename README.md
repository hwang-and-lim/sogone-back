# sogone-back

## 배포 (미니 PC)

Docker Compose로 앱 + PostgreSQL + Redis + Caddy(HTTPS)를 함께 띄운다.

1. 서버에 Docker·Docker Compose 설치, 방화벽은 SSH·80·443만 연다.
2. 공유기에서 80·443을 서버로 포트포워딩하고, 도메인 DNS(A 레코드)를 서버 공인 IP로 지정한다.
3. 저장소를 받고 `.env.example`을 복사해 `.env`를 채운다 (`chmod 600 .env`, 절대 커밋하지 않기).
   - 운영 값: `DOMAIN`, `SPRING_PROFILES_ACTIVE=prod`, 새 `JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `KAKAO_REDIRECT_URI`, `APNS_SANDBOX=false`
   - `DB_URL`·`REDIS_HOST`는 compose가 컨테이너 주소로 덮어쓴다.
4. 실행: `docker compose -f docker-compose.prod.yaml up -d --build` (Flyway 마이그레이션은 기동 때 자동)
5. 확인: `docker compose -f docker-compose.prod.yaml logs -f sogone-backend`, `https://DOMAIN/api/genres`
6. 업데이트: `git pull && docker compose -f docker-compose.prod.yaml up -d --build`
7. 백업: `deploy/backup.sh`를 cron에 등록하고, 백업 파일은 서버 밖에도 보관한다.

포트포워딩이 어려우면 Caddy 대신 Cloudflare Tunnel로 `http://localhost:8080`을 연결한다.
