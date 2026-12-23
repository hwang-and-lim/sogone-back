#!/bin/sh
# PostgreSQL 백업 (cron용). 프로젝트 폴더에서 실행한다.
# 예) 매일 새벽 3시: 0 3 * * * cd /home/USER/sogone && ./deploy/backup.sh >> backups/backup.log 2>&1
# 복구: docker compose -f docker-compose.prod.yaml exec -T postgres sh -c 'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists' < backups/파일.dump
set -eu
BACKUP_DIR=${BACKUP_DIR:-./backups}
KEEP_DAYS=${KEEP_DAYS:-14}
mkdir -p "$BACKUP_DIR"
FILE="$BACKUP_DIR/sogon-$(date +%Y%m%d-%H%M%S).dump"
docker compose -f docker-compose.prod.yaml exec -T postgres \
  sh -c 'pg_dump -U "$POSTGRES_USER" -Fc "$POSTGRES_DB"' > "$FILE.tmp"
mv "$FILE.tmp" "$FILE"
find "$BACKUP_DIR" -name 'sogon-*.dump' -mtime +"$KEEP_DAYS" -delete
echo "$(date '+%F %T') 백업 완료: $FILE"
