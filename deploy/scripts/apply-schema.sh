#!/usr/bin/env bash
# 빈 Oracle DB에 기본 스키마를 적용한다 (README §9.2 순서 그대로).
# 설계: docs/02-design/features/live-demo-monitoring.md §7 (배포 절차 5단계)
#
# 사용법 (저장소 루트에서): bash deploy/scripts/apply-schema.sh
#
# SQL*Plus로 실행할 때 원본 SQL이 그대로는 실패하는 두 가지를 보정한다.
#  - CREATE TABLE 본문 안의 빈 줄: SQLBLANKLINES ON
#  - 일부 파일의 UTF-8 BOM, CRLF 줄바꿈: 제거
# 테이블이 이미 있으면 중단한다(재실행으로 기존 데이터를 건드리지 않기 위해).
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
COMPOSE=(docker compose -f "$ROOT_DIR/deploy/docker-compose.yml")
ENV_FILE="$ROOT_DIR/deploy/.env"

DB_USERNAME="$(grep -E '^DB_USERNAME=' "$ENV_FILE" | cut -d= -f2- || true)"
DB_USERNAME="${DB_USERNAME:-dailydev}"
DB_PASSWORD="$(grep -E '^DB_PASSWORD=' "$ENV_FILE" | cut -d= -f2-)"
CONNECT="$DB_USERNAME/$DB_PASSWORD@//localhost:1521/XEPDB1"

MIGRATIONS=(
  2026-12-10_daily_knowledge_view_count_oracle.sql  # 기반 테이블 누락 보정. 반드시 첫 번째
  2026-04-13_insight_engagement_mvp_oracle.sql
  2026-04-15_insight_comment_reply_migration_oracle.sql
  2026-04-15_admin_generation_tables_oracle.sql
  2026-04-15_users_user_id_migration_oracle.sql
  2026-04-15_daily_knowledge_attachment_seed_oracle.sql
  2026-04-15_tech_news_attachment_seed_oracle.sql
  2026-04-16_prompt_template_soft_delete_oracle.sql
  2026-04-17_crawl_management_tables_oracle.sql
  2026-04-17_crawl_management_preset_extension_oracle.sql
  2026-04-23_generation_schedule_duplicate_policy_oracle.sql
)

run_sql() {
  "${COMPOSE[@]}" exec -T db sqlplus -S "$CONNECT"
}

existing="$(printf "SET HEADING OFF FEEDBACK OFF\nSELECT COUNT(*) FROM user_tables WHERE table_name = 'USERS';\nEXIT\n" | run_sql | tr -d '[:space:]')"
if [ "$existing" != "0" ]; then
  echo "USERS 테이블이 이미 있습니다. 빈 DB에서만 실행하세요." >&2
  exit 1
fi

strip() { sed -e '1s/^\xEF\xBB\xBF//' -e 's/\r$//' "$1"; }

LOG_FILE="$(mktemp)"

{
  echo "SET SQLBLANKLINES ON"
  echo "SET FEEDBACK ON"
  # 기존 SQL은 무해한 오류(ORA-01408)를 만나도 계속 진행하는 전제로 작성되어 있어 끝까지 실행한 뒤 로그로 판정한다.
  echo "WHENEVER SQLERROR CONTINUE"
  # Query.sql: 1~3행(DROP)과 48행 이후(ALTER SYSTEM, 샘플 데이터)는 제외하고 5~46행(기반 테이블 3개 + 인덱스)만
  strip "$ROOT_DIR/backend/Query.sql" | sed -n '5,46p'
  for file in "${MIGRATIONS[@]}"; do
    echo
    echo "PROMPT ===== $file"
    strip "$ROOT_DIR/docs/sql/$file"
  done
  echo
  echo "COMMIT;"
  echo "EXIT SUCCESS"
} | run_sql > "$LOG_FILE" 2>&1

# 허용 오류: ORA-01408(UNIQUE 제약이 같은 컬럼에 이미 인덱스를 만들어 둔 상태에서 CREATE INDEX)
# 그 외 ORA-/SP2-/PLS- 오류가 하나라도 있으면 실패. ORA-06512/06550은 PL/SQL 위치 정보라 원인 코드로만 판정한다.
unexpected="$(grep -oE '(ORA|SP2|PLS)-[0-9]+' "$LOG_FILE" | grep -vE '^ORA-(01408|06512|06550)$' | sort | uniq -c || true)"
allowed="$(grep -c 'ORA-01408' "$LOG_FILE" || true)"

if [ -n "$unexpected" ]; then
  echo "스키마 적용 실패. 예상하지 못한 오류:" >&2
  echo "$unexpected" >&2
  echo "전체 로그: $LOG_FILE" >&2
  exit 1
fi

echo "스키마 적용 완료 (허용된 ORA-01408 ${allowed}건, 로그: $LOG_FILE)"
