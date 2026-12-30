#!/bin/sh
# DB를 백업해 외부 저장소에도 올린다 (cron용). 배포 때 실행하는 backup.sh와 따로 둬서 저장소 장애가 배포를 막지 않는다.
# 준비: rclone을 설치하고 `rclone config`로 저장소를 등록한 뒤 .env에 아래 값을 넣는다.
#   BACKUP_REMOTE=저장소이름:버킷/폴더
#   BACKUP_PING_URL=성공했을 때 부를 주소 (선택. 정해진 시간에 신호가 없으면 알려 주는 서비스에서 발급)
# 예) 매일 새벽 3시: 0 3 * * * /home/USER/sogone-back/deploy/backup-offsite.sh >> /home/USER/sogone-back/backups/backup.log 2>&1
set -eu
cd "$(dirname "$(readlink -f "$0")")/.."

env_value() { sed -n "s/^$1=//p" .env | tail -n 1 | tr -d "\"'\r"; }

REMOTE=$(env_value BACKUP_REMOTE)
PING_URL=$(env_value BACKUP_PING_URL)
REMOTE_KEEP_DAYS=${REMOTE_KEEP_DAYS:-30}
[ -n "$REMOTE" ] || { echo ".env에 BACKUP_REMOTE가 없습니다"; exit 1; }

BACKUP_DIR=./backups
export BACKUP_DIR
./deploy/backup.sh
FILE=$(ls -t "$BACKUP_DIR"/sogon-*.dump | head -n 1)

rclone copy "$FILE" "$REMOTE"
rclone delete "$REMOTE" --min-age "${REMOTE_KEEP_DAYS}d" --include 'sogon-*.dump'
echo "$(date '+%F %T') 외부 저장소 업로드 완료: $(basename "$FILE")"

if [ -n "$PING_URL" ]; then
  curl -fsS -m 10 --retry 3 -o /dev/null "$PING_URL" || echo "성공 신호를 보내지 못했습니다"
fi
