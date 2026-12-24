#!/usr/bin/env bash
# 운영 배포. GitHub Actions(deploy.yml)가 SSH로 실행한다.
# - 커밋 SHA: SSH_ORIGINAL_COMMAND (직접 실행할 때는 첫 번째 인자)
# - GHCR 토큰: 표준 입력
# Actions 로그는 공개되므로 앱 로그나 .env 값은 출력하지 않는다.
set -euo pipefail

IMAGE=${IMAGE:-ghcr.io/hwang-and-lim/sogone-back}
CURRENT=sogone-backend:current
PREVIOUS=sogone-backend:previous
SERVICE=sogone-backend

dc() { docker compose -f docker-compose.prod.yaml "$@"; }
log() { echo "[deploy] $*"; }
fail() { log "실패: $*"; exit 1; }
start() { dc up -d --no-build --wait --wait-timeout 240; }

# 실행 중에 git이 이 파일을 바꿔도 안전하도록 전체를 함수로 읽은 뒤 실행한다
main() {
  local sha=${SSH_ORIGINAL_COMMAND:-${1:-}}
  [[ $sha =~ ^[0-9a-f]{40}$ ]] || fail "커밋 SHA가 아닙니다"

  cd "$(dirname "$(readlink -f "$0")")/.."
  exec 9> .git/deploy.lock
  flock -n 9 || fail "다른 배포가 진행 중입니다"

  # 1. main에 있는 커밋만 배포한다
  git fetch -q origin main
  git merge-base --is-ancestor "$sha" origin/main || fail "main에 없는 커밋입니다"
  git switch -q main
  git merge -q --ff-only "$sha"

  # 2. 새 이미지 받기 (이때까지는 기존 앱이 계속 동작한다). 로그인 정보는 남기지 않는다
  log "이미지 받는 중"
  DOCKER_AUTH=$(mktemp -d)
  trap 'rm -rf "$DOCKER_AUTH"' EXIT
  if [[ ! -t 0 ]]; then
    local token
    token=$(cat)
    if [[ -n $token ]]; then
      printf '%s' "$token" | docker --config "$DOCKER_AUTH" login "${IMAGE%%/*}" -u github-actions --password-stdin > /dev/null 2>&1 \
        || fail "이미지 저장소 로그인"
    fi
  fi
  docker --config "$DOCKER_AUTH" pull -q "$IMAGE:$sha" > /dev/null || fail "이미지를 받지 못했습니다"

  # 3. DB 백업
  ./deploy/backup.sh < /dev/null

  # 4. 되돌릴 이미지를 남기고 교체
  local container old_previous=""
  container=$(dc ps -aq "$SERVICE")
  if [[ -n $container ]]; then
    old_previous=$(docker image inspect -f '{{.Id}}' "$PREVIOUS" 2> /dev/null || true)
    docker tag "$(docker inspect -f '{{.Image}}' "$container")" "$PREVIOUS"
  fi
  docker tag "$IMAGE:$sha" "$CURRENT"
  docker rmi "$IMAGE:$sha" > /dev/null

  log "앱 교체 중"
  if start; then
    # 두 단계 전 이미지만 정리한다 (쓰는 곳이 있으면 지워지지 않는다)
    if [[ -n $old_previous && $old_previous != "$(docker image inspect -f '{{.Id}}' "$PREVIOUS")" ]]; then
      docker rmi "$old_previous" > /dev/null 2>&1 || true
    fi
    log "완료: $sha"
    return
  fi

  [[ -n $container ]] || fail "새 버전이 정상 상태가 되지 않았습니다 (되돌릴 이전 버전 없음)"
  log "새 버전이 정상 상태가 되지 않아 이전 이미지로 되돌립니다"
  docker tag "$PREVIOUS" "$CURRENT"
  start || fail "이전 버전으로 되돌리지 못했습니다. 서버에서 직접 확인하세요"
  fail "이전 버전으로 되돌렸습니다. 서버에서 로그를 확인하세요"
}

main "$@"
exit
