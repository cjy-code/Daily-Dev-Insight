# CI/CD 및 데모 배포 Design Document

> **Project**: dailyDevInsight
> **Date**: 2026-12-02
> **Status**: CI 파일 작성됨 (GitHub 실행 미검증, CD는 첫 수동 배포 후 확정)
> **Related**: `docs/01-plan/live-demo-deployment.md`, `docs/02-design/features/openai-usage-guardrail.md`

---

## Context Anchor

| Key | Value |
|-----|-------|
| **WHY** | 데모를 공개한 뒤 고도화 결과가 검증을 거쳐 자동 반영되게 한다 |
| **SUCCESS** | push/PR마다 빌드·테스트가 실행되고, 첫 수동 배포 후 `main` 변경이 자동 배포된다 |
| **SCOPE** | CI 상세 설계, 데모 실행 환경 조건, CD 방향 |
| **OUT OF SCOPE** | Kubernetes, 무중단 배포, DB 변경 자동화 |

> **검사하지 않은 범위**: GitHub Actions 실제 실행, ARM에서 Oracle 컨테이너·전체 마이그레이션 실행, Oracle Cloud 자원 가용성.

---

## 1. 확인한 사실

| 항목 | 결과 |
|---|---|
| 로컬 테스트 | JDK 21, `./gradlew test --rerun-tasks` 성공: 105건, 실패·오류 0 |
| DB 의존 | 테스트는 Mock/WebMvc 중심. 별도 DB·Redis 구성 없이 로컬에서 통과했으나 격리 환경 확인은 CI에서 함 |
| Gradle wrapper | `.gitignore`의 `*.jar` 때문에 **`gradle-wrapper.jar`가 저장소에 없음** → 새 clone에서 `./gradlew` 실패 |
| `gradlew` | Git 모드 `100644`(실행 권한 없음). 인덱스는 LF |
| `gvenzl/oracle-xe:21-slim-faststart` | Docker Hub 목록상 **amd64 전용** |
| `gvenzl/oracle-free:23-slim-faststart` | **amd64 + arm64** |
| Always Free A1 | 2026년 검색 결과 기준 2 OCPU / 12GB로 축소. 공식 페이지는 가입 시 직접 확인 |

## 2. CI (1단계)

### 2.1 선행 수정

1. `.gitignore`에 `!backend/gradle/wrapper/gradle-wrapper.jar` 예외를 추가하고 jar를 커밋.
2. 커밋 전 jar SHA-256을 Gradle 공식 8.2 wrapper 체크섬과 대조.
3. `git update-index --chmod=+x backend/gradlew`.
4. Gradle 배포본에 `distributionSha256Sum`을 지정.
5. `.gitattributes`에 `backend/gradlew text eol=lf` 추가.

### 2.2 워크플로 `.github/workflows/ci.yml`

- trigger: `main`, `develop` push와 두 브랜치 대상 PR
- `permissions: contents: read`, 같은 ref의 이전 실행 취소, timeout 15분
- `ubuntu-latest`, Temurin JDK 21, Gradle 캐시 및 wrapper 검증
- `backend`에서 `./gradlew build --no-daemon`
- 실패 시 테스트 리포트 업로드
- Secret을 사용하지 않음. OpenAI 호출 없음

완료 기준: 새 clone에서 성공하고, 일부러 실패시킨 테스트가 임시 브랜치에서 CI를 실패시킨다.

## 3. 데모 실행 환경 (2단계)

- VM: Ampere A1, 확인 시점의 무료 한도 내. Oracle·Redis·앱을 합친 실제 메모리를 측정.
- DB: 데모 compose에서 `gvenzl/oracle-free:23-slim-faststart` 사용, 구현 시 digest 고정. PDB는 `FREEPDB1`.
- `DB_URL`은 `jdbc:oracle:thin:@//<db-service>:1521/FREEPDB1`로 지정.
- HTTPS 배포에는 `SERVER_FORWARD_HEADERS_STRATEGY=framework`, `SERVER_SERVLET_SESSION_COOKIE_SECURE=true`를 지정하고 실제 쿠키를 확인. 앱 포트는 Caddy에서만 접근 가능해야 한다.
- 로컬 Oracle XE는 유지한다. **XE 볼륨을 Free에 재사용하지 않고** 새 DB에 스키마를 적용한다.
- Oracle Free에서 `backend/Query.sql` 5~45행과 README §9.2 SQL 적용, `OracleSchemaMigrationRunner` 기동을 검증해야 한다. `Query.sql` 전체 실행은 `DROP TABLE`이 있어 금지.
- DB(1521)·Redis(6379)·앱(9090)은 외부에 열지 않고 Caddy 80/443만 공개. SSH는 제한.
- 앱 이미지: JDK 21 빌드 → JRE 21 실행, non-root, `linux/arm64`.
- `uploads`, Oracle 데이터, Caddy 데이터는 volume. 백업은 복원까지 1회 확인.
- 운영 `TZ=Asia/Seoul`: 날짜·예약이 JVM 기본 시간대를 사용한다.
- 앱 헬스체크: 익명 접근 가능한 `/login`의 200을 사용하되 DB 상태 전체를 보장하지 않으므로 배포 후 로그인·홈 스모크를 추가.

## 4. CD (3단계, 첫 수동 배포 성공 후)

1. `main`의 CI 성공 커밋만 GHCR에 `sha-<commit>` 태그로 push (arm64)
2. GitHub `production` environment의 승인 후 SSH 배포
3. 기동 및 스모크 실패 시 이전 SHA 이미지로 복구
4. 배포 동시성 1, 진행 중 배포는 취소하지 않음

- SSH host key를 고정하고 배포 전용 키를 사용한다. 앱 비밀값은 서버 `.env`에 둔다.
- 기동 시 `OracleSchemaMigrationRunner`가 DDL을 자동 적용하므로 "DB 수동 승인"은 **별도 SQL에만** 적용된다. 이 runner를 바꾸는 배포는 백업과 수동 승인이 필요하며 이미지 롤백으로 스키마가 돌아가지 않는다.

## 5. 순서와 게이트

| 단계 | 작업 | 통과 조건 |
|---|---|---|
| 1 | CI | 새 clone 빌드 성공 |
| 2 | ADMIN_VIEWER·재시도 제한 | guardrail T1~T11 통과 |
| 3 | Oracle Free 로컬 검증 | 빈 DB에서 앱 기동·로그인 성공 |
| 4 | VM 수동 배포 | HTTPS 접속, DB 포트 차단, 백업 복원 확인 |
| 4-게이트 | **외부 포트 공개 전 필수** | admin01/user01의 1234 로그인 실패, ADMIN_VIEWER 생성·POST 403 확인, OpenAI 예산 확인, 기본 데이터 초기화 후 앱 재시작 |
| 5 | CD | 배포 및 실패 시 복구 확인 |
| 6 | 고도화 | CI를 거쳐 데모 반영 |

## Version History

| Version | Date | Changes | Author |
|---|---|---|---|
| 0.2 | 2026-12-02 | Codex 지적(공개 게이트, 쿠키, PDB, Gradle 해시) 반영 | Claude |
| 0.1 | 2026-12-02 | 최초 작성 | Claude |
