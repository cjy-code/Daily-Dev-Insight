# Daily Dev Insight

[![CI](https://github.com/cjy-code/Daily-Dev-Insight/actions/workflows/ci.yml/badge.svg)](https://github.com/cjy-code/Daily-Dev-Insight/actions/workflows/ci.yml)
![Coverage](.github/badges/jacoco.svg)
![Branches](.github/badges/branches.svg)

RSS로 개발자 뉴스를 수집하고, OpenAI API로 일일 지식과 일간 AI 트렌드를 생성해
관리자 CMS와 사용자 화면에 제공하는 Spring Boot + Thymeleaf 서비스입니다.

- 포트폴리오: [Notion 요약](https://mini-hawthorn-6e0.notion.site/DailyDevInsight-RSS-AI-3b8806eb2ec081d6be8fd464578b8f4e)
- 시연 화면: [docs/portfolio/demo.md](docs/portfolio/demo.md)
- 문제 해결 사례: [docs/portfolio/problem-solving.md](docs/portfolio/problem-solving.md)
- 아키텍처 상세: [docs/portfolio/architecture.md](docs/portfolio/architecture.md)
- **라이브 데모: <https://34-158-205-231.sslip.io>**

> **가입 없이 바로 둘러보기**: 로그인 화면의 **[데모 체험]** 탭에서 **"데모로 둘러보기"**를 누르면 읽기 전용 데모 계정으로 입장합니다.
> 사용자 화면과 관리자 콘솔(`/admin/login`의 "관리자 데모 둘러보기")을 모두 볼 수 있고, 글 작성·댓글·좋아요·설정 변경 같은 변경 요청은 서버에서 차단됩니다.
> 데모는 GCP VM 한 대에서 Docker Compose로 운영하며, 매일 RSS 크롤링과 AI 콘텐츠 생성이 예약 실행됩니다.

---

## 0. 포트폴리오 문서 안내

Notion은 3~5분 안에 읽는 요약 페이지로 두고, 상세 설명과 시연 화면은 GitHub 문서로 분리했습니다.

| 문서 | 역할 |
|---|---|
| [Notion 요약](https://mini-hawthorn-6e0.notion.site/DailyDevInsight-RSS-AI-3b8806eb2ec081d6be8fd464578b8f4e) | 채용담당자/면접관이 빠르게 보는 포트폴리오 요약 |
| [시연 화면](docs/portfolio/demo.md) | 기능별 화면, 시연 GIF, 단계별 설명 |
| [문제 해결 사례](docs/portfolio/problem-solving.md) | SSRF/XXE, 댓글 성능 판단, AI 콘텐츠 파이프라인 |
| [아키텍처 상세](docs/portfolio/architecture.md) | 서비스 흐름, ERD, 운영상 한계 |

## 1. 프로젝트 소개

개발 관련 뉴스를 매일 자동으로 수집하고, 그 뉴스를 근거로 AI가 오늘의 개발 트렌드와 학습 콘텐츠를 생성해 보여주는 서비스입니다. 빠르게 바뀌는 개발 생태계에서 "오늘 무슨 일이 있었고, 그래서 무엇을 배워야 하는지"를 하나의 흐름으로 연결하는 것이 핵심 목표입니다.

기획(Plan) → 설계(Design) → 구현(Implementation) → 검증(Verification)까지 전 과정을 문서로 남기며 개발했고, 일부 기능은 Claude Code가 설계·검증을, Codex CLI가 구현을 맡는 교차검증 파이프라인으로 진행했습니다. 관련 워크플로우: [`docs/01-plan/features/codex-collab-workflow.md`](docs/01-plan/features/codex-collab-workflow.md)

## 2. 주요 기능

### 사용자 영역
- 메인 페이지: 날짜/기간/키워드/검색타입 기반 인사이트 조회
- 인사이트 상세: 조회수 집계, 좋아요/북마크 토글, 댓글/대댓글 작성 및 삭제
- 콘텐츠 타입 분리: Daily Knowledge / Tech News
- **오늘의 개발 트렌드**: 당일(부족 시 최근 3일) 크롤링 뉴스를 AI가 분석해 키워드+요약으로 홈에 노출. 해당 날짜에 트렌드가 정상 생성되어 있으면, 관리자가 프롬프트 템플릿을 수정하지 않아도 서버가 그날의 Daily Knowledge 생성 프롬프트에 자동으로 반영함(트렌드가 없거나 생성 실패 시에는 트렌드 없이 기존 방식으로 생성)

### 인증/권한
- 사용자 로그인: `/login`
- 관리자 로그인: `/admin/login`
- 사용자/관리자 보안 체인 분리 운영 (로그인·정적 리소스 제외 전 경로 인증 필요)
- 읽기 전용 데모 계정(`DEMO` 역할): 로그인 화면의 "데모로 둘러보기" 버튼으로 입장, 조회만 가능하고 모든 변경 요청은 403 (설계: `docs/02-design/features/demo-account.md`)

### 마이페이지
- 내 프로필 조회/수정
- 비밀번호 변경
- 활동(좋아요/북마크) 조회
- 회원 탈퇴

### 관리자 영역
- 대시보드: 운영 지표 조회
- 게시글 관리: Daily Knowledge / Tech News 수정·삭제·썸네일 업로드
- 회원 관리: 권한/상태 변경
- 생성 관리: 프롬프트 템플릿 관리, LLM 미리보기, 이미지 재생성, 결과 저장, 생성 스케줄
- 크롤링 관리: 실행, 조건 프리셋, 스케줄, 이력
- 오늘의 개발 트렌드 관리: 기준일 지정 생성/재생성, 노출 여부 토글, 생성 시도 이력(성공/실패) 조회 (크롤링 관리 화면 내)
- 통계: 조회수 / 북마크 통계 화면 분리

## 3. 기술 스택

- Backend: Java 21, Spring Boot 3.2.0, Spring MVC, Spring Security, Spring Data JPA
- View: Thymeleaf, Vanilla JS, CSS
- Data: Oracle XE 21 (ojdbc11), Redis 7 (Spring Cache)
- Crawling: jsoup 1.17.2
- AI: OpenAI API (기본 모델 `gpt-4.1-mini`), Mock 클라이언트로 로컬 개발 지원
- Build/Test: Gradle 8.2, JUnit 5

## 4. 서비스 아키텍처

```mermaid
flowchart LR
    RSS[RSS 피드] --> Crawler[크롤링 서비스] --> DB[(Oracle)]

    subgraph 관리자 트리거 흐름
        AdminC[관리자 Controller/Service] --> TrendSvc[일간 트렌드 생성]
        TrendSvc <--> OpenAI[OpenAI API]
        TrendSvc --> DB
        AdminC --> GenSvc[일일 지식 생성]
        DB -->|당일 저장된 트렌드 조회| GenSvc
        GenSvc <--> OpenAI
        GenSvc --> DB
    end

    subgraph 사용자 조회 흐름
        UserC[사용자 Controller/Service] -. 일부 조회 캐시 .-> Cache[(Redis)]
        DB --> UserC --> SSR[Thymeleaf SSR] --> Users[사용자 화면]
    end
```

크롤링된 뉴스가 Oracle에 쌓이면, 관리자 트리거로 일간 트렌드 생성 서비스가 이를 요약해 저장합니다. 일일 지식 생성 서비스는 트렌드 서비스를 직접 호출하는 것이 아니라, 같은 날짜에 저장된 트렌드를 Repository로 다시 조회해 프롬프트에 합칩니다. 사용자 조회 경로 일부에는 Redis 캐시가 적용되며, 관리자 화면은 항상 Controller/Service 계층을 거쳐 DB에 접근합니다(직접 연결 아님). 상세 설계: [`docs/02-design/features/daily-trend-insight.md`](docs/02-design/features/daily-trend-insight.md)

### 운영 배포 구성 (라이브 데모)

```mermaid
flowchart LR
    Visitor[방문자] -->|HTTPS 443| Caddy[Caddy<br/>자동 HTTPS · 전달 헤더 정리]
    Caddy --> App[Spring Boot 앱]
    App --> Oracle[(Oracle XE)]
    App --> Redis[(Redis)]
    Prometheus[Prometheus] -->|관리 포트 9091| App
    Prometheus --> Node[Node Exporter]
    Grafana[Grafana] --> Prometheus
```

- GCP Compute Engine 한 대(e2-standard-2)에서 Docker Compose로 컨테이너 7개 운영. 외부에는 Caddy의 80/443만 공개
- Actuator 지표는 별도 관리 포트로만 노출하고, 외부 경로 `/actuator/*`는 차단
- 공개 데모 보호: 읽기 전용 `DEMO` 역할, 로그인·데모 입장 IP별 요청 횟수 제한(1분 5회/10회, 초과 시 429)
- 상세 설계와 검증 결과: [`live-demo-monitoring.md`](docs/02-design/features/live-demo-monitoring.md), [`demo-account.md`](docs/02-design/features/demo-account.md), [`login-rate-limit.md`](docs/02-design/features/login-rate-limit.md)

## 5. 핵심 ERD

```mermaid
erDiagram
    users ||--o{ insight_like : "user_id -> id"
    users ||--o{ insight_bookmark : "user_id -> id"
    users ||--o{ insight_comment : "user_id -> id"
    insight_comment |o--o{ insight_comment : "parent_comment_id -> id (자기참조, nullable)"

    users {
        bigint id PK
        varchar user_id
        varchar email
        varchar password
        varchar role
        varchar status
    }
    daily_knowledge {
        bigint id PK
        date knowledge_date
        varchar category
        varchar title
        clob summary
        clob detail
        bigint view_count
    }
    tech_news {
        bigint id PK
        date news_date
        varchar source
        varchar title
        varchar url
        bigint view_count
    }
    daily_trend_insight {
        bigint id PK
        date trend_date
        varchar keywords
        varchar summary
        int source_news_count
        boolean is_visible
    }
    insight_like {
        bigint id PK
        varchar content_type
        bigint content_id
        bigint user_id FK
    }
    insight_bookmark {
        bigint id PK
        varchar content_type
        bigint content_id
        bigint user_id FK
    }
    insight_comment {
        bigint id PK
        varchar content_type
        bigint content_id
        bigint user_id FK
        bigint parent_comment_id FK
        clob content
    }
```

- `insight_like`/`insight_bookmark`/`insight_comment`의 `user_id → users.id`, `insight_comment`의 자기참조(`parent_comment_id → id`, nullable — 최상위 댓글은 부모 없음)는 실제 Oracle FK 제약으로 존재합니다(JPA `@ManyToOne` 매핑은 사용하지 않고 컬럼만으로 참조).
- `content_type` + `content_id`는 `daily_knowledge` 또는 `tech_news`를 가리키는 **논리적 다형 참조**이며 물리 FK가 아닙니다(애플리케이션 레벨에서 타입 분기 처리).
- `daily_trend_insight`는 다른 테이블과 직접적인 FK 관계가 없습니다. 생성 시점에 `tech_news`를 날짜 조건으로 조회해 참조할 뿐 저장된 연관관계는 없습니다.

## 6. 시연 화면

기능별 시연 화면은 [docs/portfolio/demo.md](docs/portfolio/demo.md)에 분리했습니다.

- 홈 피드: 오늘의 지식, 기술 뉴스, 일일 개발 트렌드가 한 화면에 노출되는 흐름
- 인사이트 상세: 상세 조회, 좋아요, 북마크, 댓글/대댓글 작성 흐름
- 관리자 크롤링: 조건 프리셋 선택, 수동 크롤링 실행, 실행 이력 확인 흐름
- AI 생성: 생성 결과 미리보기, 수정, 저장 흐름
- 일일 트렌드 인사이트: RSS 뉴스 → 트렌드 → 일일 지식 생성 프롬프트 연결 흐름

현재 캡처 파일은 `docs/images/`에 보관하고, README에는 반복 노출하지 않습니다.

## 7. 주요 기술 개선 이력

짧은 요약만 두고, 상세 내용은 커밋과 설계 문서를 참고하세요.

| 커밋 | 요약 | 관련 문서 |
|---|---|---|
| `10cdb43` | 로그인·데모 입장 IP별 요청 횟수 제한. Caddy가 그대로 넘기던 `Forwarded` 헤더를 위조하면 IP 제한을 우회할 수 있다는 점을 설계 교차검증에서 발견해 신뢰 경계(Caddy)에서 제거 | [login-rate-limit.md](docs/02-design/features/login-rate-limit.md) |
| `15933ff` | 읽기 전용 데모 계정(`DEMO` 역할)과 원클릭 데모 입장. 조회 허용 목록을 경로 단위로 고정하고, 모든 변경 요청이 403인지 테스트로 전수 확인 | [demo-account.md](docs/02-design/features/demo-account.md) |
| `e6eb174` | GCP 라이브 데모 배포(Docker Compose, Caddy HTTPS)와 Prometheus·Grafana 모니터링, 빈 DB에서 스키마가 재현되지 않던 문제 수정 | [live-demo-monitoring.md](docs/02-design/features/live-demo-monitoring.md) |
| `73e8a05` | 크롤링 뉴스 분석 기반 "오늘의 개발 트렌드" 추가, 일일 지식 생성 프롬프트에 자동 연동. Plan → Codex 교차검증(2회) → 구현 → 독립 검증(빌드/테스트/실브라우저) 전 과정 진행 | [daily-trend-insight.md](docs/02-design/features/daily-trend-insight.md) |
| `1789bd4` | 크롤링 트랜잭션-외부 I/O 분리, 스케줄러 무한 재시도 수정 | [crawling-transaction-io-separation.md](docs/02-design/features/crawling-transaction-io-separation.md) |
| `76ec0c8` | 크롤링 SSRF/XXE 방어 강화 | [crawling-security-hardening.md](docs/02-design/features/crawling-security-hardening.md) |
| `f9b4124` | `NoOpPasswordEncoder` → BCrypt 마이그레이션 | - |
| `dab3c37` | 관리자/마이페이지 페이지네이션, 통계 캐시, 댓글 조회 인덱스 개선 | - |
| `a9bfc44` | 크롤링 미리보기 경로의 불필요한 `@Transactional` 제거 | - |

## 8. 실행 환경

- JDK 21
- Oracle DB
- Redis
- (선택) Docker / Docker Compose

## 9. 로컬 실행 방법

### 9.1 Oracle·Redis 컨테이너 실행 (선택)

프로젝트 루트에서:

```powershell
docker compose up -d
```

- Oracle 포트: `1521`
- Redis 포트: `6379`
- Compose 기본 계정: `dailydev / password`

### 9.2 DB 스키마 적용

**빈 DB라면 스크립트 사용을 권장합니다.** 아래 사전 단계와 0~10단계를 순서대로 적용하고, 무해한 중복 인덱스 오류(ORA-01408) 외의 오류가 있으면 실패로 처리합니다. 빈 Oracle XE 21에서 적용 후 기존 개발 DB와 컬럼·인덱스가 일치함을 확인했습니다(2026-12-10).

```bash
# deploy/.env 의 DB 계정을 사용, deploy/docker-compose.yml 의 db 컨테이너 대상
bash deploy/scripts/apply-schema.sh
```

수동으로 적용할 때는 SQL*Plus 기준으로 `SET SQLBLANKLINES ON`이 필요합니다(`CREATE TABLE` 본문에 빈 줄이 있음).

**사전 단계(필수, 신규 Oracle 인스턴스인 경우)**: 아래 `docs/sql/` 마이그레이션들은 `users`/`daily_knowledge`/`tech_news` 기반 테이블이 이미 존재한다고 가정합니다(예: 1번 파일이 `tech_news`를 `ALTER TABLE`). 이 3개 테이블의 `CREATE TABLE`은 `backend/Query.sql` 5~46행에만 있습니다. 해당 파일을 통째로 실행하지 말고, **5~46행(테이블 3개 생성 + 인덱스)만** 먼저 실행하세요 — 1~3행은 기존 테이블 삭제(`DROP TABLE ... CASCADE CONSTRAINTS`, 신규 DB에서는 오류만 나고 불필요), 48행 이후는 테스트/조회용 샘플 데이터라 스키마 구축에는 필요 없습니다. `idx_daily_knowledge_date`는 UNIQUE 제약과 컬럼이 겹쳐 ORA-01408이 나는데 무시해도 됩니다.

그다음 아래 SQL을 Oracle에서 순서대로 적용하세요.

0. `docs/sql/2026-12-10_daily_knowledge_view_count_oracle.sql` — `daily_knowledge.view_count` 누락 보정. 이 파일 없이 진행하면 5번이 ORA-00904로 실패합니다
1. `docs/sql/2026-04-13_insight_engagement_mvp_oracle.sql`
2. `docs/sql/2026-04-15_insight_comment_reply_migration_oracle.sql`
3. `docs/sql/2026-04-15_admin_generation_tables_oracle.sql`
4. `docs/sql/2026-04-15_users_user_id_migration_oracle.sql`
5. `docs/sql/2026-04-15_daily_knowledge_attachment_seed_oracle.sql`
6. `docs/sql/2026-04-15_tech_news_attachment_seed_oracle.sql`
7. `docs/sql/2026-04-16_prompt_template_soft_delete_oracle.sql`
8. `docs/sql/2026-04-17_crawl_management_tables_oracle.sql`
9. `docs/sql/2026-04-17_crawl_management_preset_extension_oracle.sql`
10. `docs/sql/2026-04-23_generation_schedule_duplicate_policy_oracle.sql`
11. (선택) `docs/sql/2026-08-23_daily_knowledge_portfolio_seed_oracle.sql` — 포트폴리오 소개 문서 스크린샷용 `daily_knowledge` 샘플 6건(카테고리별, 날짜 분산) 시드. 운영 배포에는 불필요.

> ※ `weekly_ai_insight`, `daily_trend_insight` 등 일부 테이블/시퀀스는 별도 SQL 파일이 없습니다 — 애플리케이션 기동 시 `OracleSchemaMigrationRunner`가 자동 생성합니다.
> ※ `crawl_condition_preset`의 `Default`/`AI 키워드 필터` 프리셋(Hacker News RSS, `https://hnrss.org/frontpage`)도 별도 SQL 실행 없이, 애플리케이션 기동 시 `OracleSchemaMigrationRunner`가 없으면 자동으로 시드합니다(`docs/sql/2026-08-23_crawl_condition_preset_default_seed_oracle.sql`은 참고 기록용).

### 9.3 애플리케이션 실행

```powershell
cd backend
.\gradlew.bat bootRun
```

- 기본 주소: `http://localhost:9090`

## 10. 환경 변수

`backend/src/main/resources/application.yml` 기준 주요 환경 변수:

- `DB_URL` (default: `jdbc:oracle:thin:@//localhost:1521/xepdb1`) — `gvenzl/oracle-xe` 이미지의 PDB 서비스명은 `xepdb1`입니다(`ORCLPDB` 아님)
- `DB_USERNAME` (default: `dailydev`, `docker-compose.yml`의 `APP_USER`와 동일)
- `DB_PASSWORD` (default: `password`, `docker-compose.yml`의 `APP_USER_PASSWORD`와 동일)
- `DB_DRIVER` (default: `oracle.jdbc.OracleDriver`)
- `REDIS_HOST` (default: `127.0.0.1`)
- `REDIS_PORT` (default: `6379`)
- `REDIS_TIMEOUT` (default: `3s`)
- `JPA_DDL_AUTO` (default: `none`)
- `LLM_PROVIDER` (default: `openai`, 로컬 개발 시 `mock`으로 설정하면 OpenAI 키 없이 고정 결과로 동작)
- `OPENAI_BASE_URL` (default: `https://api.openai.com`)
- `OPENAI_MODEL` (default: `gpt-4.1-mini`)
- `OPENAI_API_KEY`
- `OPENAI_CONNECT_TIMEOUT` (default: `10s`)
- `OPENAI_READ_TIMEOUT` (default: `120s`)
- `CRAWLER_USER_AGENT` (default: `DailyDevInsightBot/1.0`)
- `CRAWLER_THUMBNAIL_UPLOAD_DIR` (default: `./uploads`)
- `DEMO_ENABLED` (default: `false`) — `true`면 로그인 화면에 "데모로 둘러보기" 버튼이 보이고 `POST /auth/demo-login`이 열립니다
- `DEMO_USER_ID` (default: `demo`) — 데모 입장에 쓸 계정. 역할이 정확히 `DEMO`이고 `ACTIVE`인 계정만 입장시킵니다
- `RATE_LIMIT_ENABLED` (default: `true`) — 로그인·데모 입장 POST의 IP별 요청 한도. 넘으면 429 (설계: `docs/02-design/features/login-rate-limit.md`)
- `RATE_LIMIT_LOGIN_PER_MINUTE` (default: `5`) — `POST /login`·`/admin/login` 합산, IP당 1분
- `RATE_LIMIT_DEMO_LOGIN_PER_MINUTE` (default: `10`) — `POST /auth/demo-login`, IP당 1분

## 11. 개발용 계정

`docs/sql/2026-04-15_users_user_id_migration_oracle.sql` 기준:

- 사용자: `user01 / 1234`
- 관리자: `admin01 / 1234`

### 공개 데모 계정 (DEMO)

데모 버튼을 켜기 전에 서버 DB에 데모 계정을 한 번 만듭니다. 실제 SQL과 비밀번호 해시는 저장소에 커밋하지 않습니다.

1. `users`에 행 추가: `user_id='demo'`, `role='DEMO'`, `status='ACTIVE'`, 이름 `데모 방문자`, 이메일 `demo@example.invalid`
2. `password`는 아무도 모르는 무작위 값의 BCrypt 해시를 `{bcrypt}$2a$...` 형식으로 넣습니다. 데모 계정은 폼 로그인이 막혀 있어 비밀번호를 쓰지 않지만, `{id}` 접두어가 없으면 `DelegatingPasswordEncoder`가 예외를 냅니다.
3. `deploy/.env`에 `DEMO_ENABLED=true` → `docker compose -f deploy/docker-compose.yml up -d app`

데모를 닫으려면 `status='INACTIVE'`(새 입장 차단, 열린 세션은 앱 재시작 시 종료)로 바꾸거나, `DEMO_ENABLED=false`로 바꾼 뒤 app 컨테이너를 다시 만듭니다.

## 12. 테스트

외부 API·DB·캐시에 의존하지 않고 `./gradlew test` 한 번으로 **576개 테스트**가 실행됩니다. 단, `OPENAI_API_KEY` 환경 변수가 설정된 환경에서는 "API 키 없음" 테스트 1개를 건너뜁니다.

### 계층별 테스트 전략

| 계층 | 도구 | 무엇을 검증하나 | 테스트 수 |
|------|------|----------------|-----------|
| Service / 도메인 로직 | JUnit5 + Mockito + AssertJ | 비즈니스 규칙, 경계값(빈 목록·null·최대치), 예외 분기, 캐시 무효화 호출 | 197 |
| Controller | `@WebMvcTest` + MockMvc + Spring Security Test | 정상 응답, 입력 검증 실패(잘못된 날짜·JSON·누락 파라미터 → 400), 서비스 예외 → HTTP 상태 매핑, CSRF·권한(ADMIN / ADMIN_VIEWER / USER) | 133 |
| Repository | `@DataJpaTest` + H2 | 직접 작성한 `@Query` 전부(집계·벌크 UPDATE·coalesce), 정렬·경계일 포함 여부 | 26 |
| 외부 연동 | OkHttp MockWebServer | OpenAI·RSS·썸네일 다운로드의 정상 / 타임아웃 / 잘못된 응답(malformed JSON·XML) / 빈 응답 / 재시도, SSRF·XXE 차단 | 81 |
| 통합 | `@SpringBootTest` + H2 + 메모리 캐시 + Mock LLM | 보안 필터 → Controller → Service → JPA가 실제로 연결되는지 (2~3개 시나리오만) | 3 |

- 새로 작성한 테스트는 한글 `@DisplayName`과 given / when / then 구조로 작성했습니다. 기존 테스트에는 `@DisplayName`만 추가했습니다 (`DailyKnowledgeServiceTest`, `InsightCacheInvalidationRiskTest` 제외).
- 반복되는 엔티티·응답 생성은 `fixture/`(`UserFixtures`, `ContentFixtures`, `OpenAiFixtures`, `RssFixtures`)로 분리했습니다.
- **외부 API 격리:** OpenAI 클라이언트는 base URL과 타임아웃을 생성자로, RSS 클라이언트는 피드 URL과 타임아웃을 `crawlArticles()` 인자로 받습니다. 테스트에서는 여기에 로컬 MockWebServer 주소를 넘겨 실제 네트워크 호출 없이 응답 지연·오류·깨진 본문을 재현합니다. DB는 H2, Redis 캐시는 메모리 캐시로 대체해 테스트가 외부 인프라 없이 돌아갑니다.

### 실행 방법

```bash
cd backend
./gradlew test     # 테스트 + JaCoCo 리포트 생성
./gradlew check    # 테스트 + 커버리지 기준 검증 (전체 라인 70%, Service 라인 80% 미만이면 실패)
sh scripts/coverage-summary.sh   # 계층별 커버리지 표 출력
```

- HTML 리포트: `backend/build/reports/jacoco/test/html/index.html`
- CI(GitHub Actions): `main`·`develop` 브랜치로의 push와 PR에서 테스트·커버리지 검증을 실행하고, 계층별 커버리지를 Job Summary에 남기며 HTML 리포트를 `jacoco-report` 아티팩트로 올립니다. main에 반영되면 커버리지 배지를 자동 갱신합니다.

### 커버리지 (JaCoCo, 2026-12-09 기준)

| 계층 | 라인 | 브랜치 |
|------|------|--------|
| Controller | 95.1% | 76.2% |
| Service | 81.1% | 66.9% |
| Entity | 61.8% | 20.0% |
| **전체** | **82.4%** | **67.1%** |

- 측정 제외: `config/`, `dto/`, `DailyDevInsightApplication`, Lombok 생성 코드(getter/builder 등)
- 상단 배지는 main 브랜치 CI가 JaCoCo instruction(바이트코드 명령어) 기준으로 생성하므로 위 라인 수치와 조금 다를 수 있습니다. (main 첫 반영 전에는 표시되지 않습니다)
- Repository는 Spring Data 인터페이스라 JaCoCo가 측정할 클래스가 없습니다. 대신 `@DataJpaTest`로 쿼리를 직접 검증합니다.
- Service에서 남은 미커버 구간은 `DailyKnowledgeGenerationService`(미리보기 이미지 재생성, 생성 실패 이력 저장)와 `AdminManagementService`(대시보드·통계 집계, 테크 뉴스 수정·썸네일 교체)에 몰려 있습니다. 다음 보강 대상으로 두고, 수치만 올리기 위한 테스트는 넣지 않았습니다.

### 테스트로 발견해 수정한 문제

- **크롤링 키워드 조건 오류:** 키워드별 연산자 목록에 중복 제거가 적용되어 `A AND B AND C`가 `A OR B OR C`로 필터링되던 버그 (수동 크롤링·예약 크롤링·조건 프리셋 세 곳)
- **OpenAI 401 오류 원인 누락:** 기본 `HttpURLConnection`이 401 응답 본문을 버려 `invalid_api_key` 대신 `http_401`만 기록되던 문제 → JDK `HttpClient` 기반으로 교체하면서 연결/응답 타임아웃(기본 10s / 120s)도 함께 설정

## 13. 문서

- 포트폴리오 요약: [Notion 요약](https://mini-hawthorn-6e0.notion.site/DailyDevInsight-RSS-AI-3b8806eb2ec081d6be8fd464578b8f4e)
- 포트폴리오 상세:
  - [시연 화면](docs/portfolio/demo.md)
  - [문제 해결 사례](docs/portfolio/problem-solving.md)
  - [아키텍처 상세](docs/portfolio/architecture.md)
- API 명세: `docs/API_SPEC.md`는 초기 MVP 기준 계약입니다. 현재 전체 API 계약은 `docs/MVP_SCOPE.md`에 기록된 불일치(상세·좋아요·북마크·댓글 API 누락, 인증 요구사항 누락, 뉴스 조회 범위·응답 필드 불일치 등)를 반영해 최신화 예정입니다.
- 구현 범위 문서 부채 현황: `docs/MVP_SCOPE.md` (2026-08-03 스캔 기준 — 일부 항목은 이후 커밋으로 이미 해결되어 최신 코드와 다를 수 있습니다. 예: 뉴스 조회 범위 서술, 비밀번호 인코더 관련 서술)
- SQL 스크립트: `docs/sql/`
- 기능별 기획/설계/검증 문서 (PDCA): `docs/01-plan/`(기획) → `docs/02-design/`(기능·화면 설계) → `docs/03-analysis/`(Gap 분석) → `docs/04-report/`(완료 보고서)
  - 대표 예시(가장 최근, Plan→Design→Codex 교차검증→구현→독립검증까지 진행. Analysis/Report 문서는 아직 별도 작성 전): [daily-trend-insight Plan](docs/01-plan/features/daily-trend-insight.md) / [Design](docs/02-design/features/daily-trend-insight.md)
  - 전체 페이지/기능 소급 문서화 계획: `docs/01-plan/features/full-documentation-initiative.md`
  - 문서화 과정에서 발견된 코드 이슈 백로그: `docs/03-analysis/full-documentation-initiative-code-findings.md`

## 14. Known Issues & Next Steps

- 로그아웃 처리가 `AuthService`와 `MyPageController.processWithdraw()` 두 곳에 중복 구현되어 있습니다.
- AI 콘텐츠 저장과 생성 이력 저장이 하나의 트랜잭션으로 묶여 있지 않습니다.
- 크롤링 중복 방지가 다중 인스턴스 환경을 고려하지 않았습니다. ([crawling-security-hardening.md §4](docs/02-design/features/crawling-security-hardening.md))
- SSRF 방어 적용 후에도 DNS 리바인딩(TOCTOU) 잔여 위험이 남아 있습니다. (위 문서 동일)
- 실제 부하 테스트는 아직 실시하지 않았습니다.
- LLM 호출의 재시도와 프롬프트 인젝션 방어는 아직 구현되지 않았습니다. (연결/응답 타임아웃은 `OPENAI_CONNECT_TIMEOUT`, `OPENAI_READ_TIMEOUT`으로 설정)
- 테스트 작성 중 확인한 미수정 이슈:
  - 크롤링 뉴스 썸네일 다운로드(`NewsThumbnailStorageService`)에는 RSS 수집과 달리 SSRF 주소 검증이 없고, 5MB 초과로 중단되면 일부만 받은 파일이 남습니다.
  - OpenAI 이미지 URL 다운로드(`OpenAiImageGenerationClient`)는 `URL.openStream()`을 써서 타임아웃이 없습니다.
  - `InsightDetailService`의 일부 한글 오류 메시지(401 등)와 기본 작성자명이 인코딩 깨진 상태로 저장되어 있습니다.
- 오늘의 개발 트렌드 수동 생성 저장 시 트렌드 스냅샷이 아닌 참조 ID만 보존되어, 미리보기~저장 사이 트렌드가 재생성되면 근거가 어긋나는 좁은 race window가 있습니다. ([daily-trend-insight.md §13](docs/02-design/features/daily-trend-insight.md))
- 그 외 알려진 이슈는 `docs/03-analysis/full-documentation-initiative-code-findings.md`의 findings 백로그를 참고하세요.
