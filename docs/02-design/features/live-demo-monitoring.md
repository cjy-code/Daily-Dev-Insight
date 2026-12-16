# 라이브 데모 배포(GCP) + 모니터링 Design Document

> **Project**: dailyDevInsight
> **Date**: 2026-12-10
> **Status**: v0.3 — 구현·로컬 검증 완료, GCP 배포(2026-12-15) 후 §9 GCP 검증 반영(2026-12-16). 미실시·부분: V5·V9·V11 미실시, V7은 주요 포트만 확인(전체 스캔 미실시)
> **Related**: `docs/01-plan/live-demo-deployment.md`, `docs/02-design/features/ci-cd-pipeline.md`, `docs/02-design/features/openai-usage-guardrail.md`
> **Supersedes**: `ci-cd-pipeline.md` §3(Oracle Cloud A1 기준 데모 실행 환경), `live-demo-deployment.md` §5의 "클라우드 계정 = Oracle Cloud"

---

## Context Anchor

| Key | Value |
|-----|-------|
| **WHY** | 5년차 이직 포트폴리오에 "실제로 운영하고 지표를 본다"는 증거가 없다. README의 "라이브 데모: 준비 중"을 실제 URL로 바꾸고, 운영 지표를 면접관이 직접 볼 수 있게 한다 |
| **SUCCESS** | (1) HTTPS 공개 URL로 데모 접속 (2) Prometheus가 앱·호스트 지표를 수집 (3) Grafana 대시보드가 읽기 전용 공개 링크로 열림 (4) DB·Redis·앱·Prometheus·Grafana 관리 화면은 외부에서 접근 불가 |
| **SCOPE** | GCP Compute Engine VM 1대 + docker compose 단일 스택, Actuator/Micrometer, Prometheus, Grafana, Caddy(HTTPS) |
| **OUT OF SCOPE** | CD 자동화(`ci-cd-pipeline.md` §4, 수동 배포 성공 후), 알림(Alertmanager), 로그 수집(Loki), LLM·크롤링 커스텀 지표(다음 단계), 다중 인스턴스, 무중단 배포 |

> **사용자 결정 (2026-12-10)**: 클라우드는 GCP(AWS 검토 후 GCP로 확정). 모니터링은 같은 VM에 Prometheus+Grafana 직접 구축. Grafana 대시보드는 읽기 전용으로 외부 공개.
>
> **검사하지 않은 범위**: 실제 GCP 계정·크레딧·요금, Let's Encrypt 발급 가능 여부(도메인 확정 전), 8GB VM에서의 실측 메모리. 로컬 docker로 스택 기동만 검증한다.

---

## 1. 확인한 현재 상태

| 항목 | 결과 |
|---|---|
| CI 선행 조건 | `gradle-wrapper.jar` 커밋됨, `gradlew` 100755, `.gitattributes` LF 지정 — `ci-cd-pipeline.md` §2.1 완료 |
| Actuator | 의존성 없음. 지표 노출 수단 없음 |
| 보안 체인 | `/admin/**` 체인 + 나머지 전부 `hasRole("USER")` 체인. `/actuator/**`를 추가하면 로그인으로 리다이렉트됨 |
| 로컬 DB | `gvenzl/oracle-xe:21-slim-faststart` (amd64 전용, PDB `XEPDB1`) |
| 시간대 | `@Scheduled` cron과 `LocalDate.now()`가 JVM 기본 시간대 사용 → 운영에 `TZ=Asia/Seoul` 필요 |
| 업로드 파일 | `CRAWLER_THUMBNAIL_UPLOAD_DIR` 기본 `./uploads` → 볼륨 필요 |

## 2. 인프라 결정 (GCP)

### 2.1 VM

- 리전: `asia-northeast3`(서울)
- **x86_64 + 메모리 8GB**: `e2-standard-2`(2 vCPU, 8GB) 권장. 신규 가입 크레딧으로 초기 비용을 충당하고, 크레딧이 끝나기 전에 유지 여부를 다시 결정한다.
  - x86을 고르는 이유: 로컬과 같은 Oracle XE 21 이미지를 쓸 수 있다. arm64(T2A 등)는 `oracle-free:23`으로 바꿔야 하고 `ci-cd-pipeline.md` §3의 미검증 항목(마이그레이션 SQL 10개 + Runner)을 다시 떠안는다.
  - 8GB 근거(예상치, 배포 후 실측해 갱신): Oracle XE ~2.5GB, 앱 JVM ~0.8GB, Redis ~0.1GB, Prometheus ~0.3GB, Grafana ~0.2GB, OS·Docker ~1GB.
- OS: Ubuntu 24.04 LTS (x86_64)
- 디스크: Balanced persistent disk 30GB
- 고정 IP: 리전 고정 외부 IP(static external IP)를 예약해 VM에 연결
- 최종 머신 타입·요금은 사용자가 결정 (§8 미결정 사항)

### 2.2 네트워크 경계

| 포트 | 외부 공개 | 비고 |
|---|---|---|
| 22 | **내 IP만** | VPC 방화벽 규칙(네트워크 태그로 VM 지정). 기본 규칙 `default-allow-ssh`(0.0.0.0/0)는 삭제하거나 내 IP로 좁힌다 |
| 80, 443 | 전체 | VPC 방화벽 규칙 + Caddy만 호스트 포트에 바인딩 |
| 9090(앱), 9091(앱 관리 포트), 1521, 6379, Prometheus, 9100 | **없음** | compose 내부 네트워크만. `ports:` 선언 금지 |
| 3000(Grafana) | **없음** | `127.0.0.1:3000`에만 바인딩. 관리자는 SSH 터널로 접속 |

### 2.3 도메인·HTTPS

- Caddy 자동 HTTPS(Let's Encrypt). 도메인은 환경 변수 `SITE_DOMAIN`으로 받는다.
- 기존 결정("무료 서브도메인 우선")에 따라 1순위 `<고정 IP를 하이픈으로>.sslip.io`, 발급이 안 되면 DuckDNS. 정식 도메인은 나중에 `SITE_DOMAIN`만 바꿔 교체.
- Grafana는 **같은 도메인의 `/grafana` 하위 경로**로 둔다 → 인증서 1개.

## 3. 컨테이너 구성 (`deploy/docker-compose.yml`)

| 서비스 | 이미지 | 역할 |
|---|---|---|
| `db` | `gvenzl/oracle-xe:21-slim-faststart` | 로컬과 동일 |
| `redis` | `redis:7-alpine` | 캐시 |
| `app` | `backend/Dockerfile`로 빌드 | Spring Boot |
| `caddy` | `caddy:2-alpine` | 80/443, HTTPS, 리버스 프록시 |
| `prometheus` | `prom/prometheus` (버전 고정) | 15초 간격 수집, 보존 15일 |
| `grafana` | `grafana/grafana` (버전 고정) | 대시보드 |
| `node-exporter` | `prom/node-exporter` (버전 고정) | 호스트 CPU·메모리·디스크 |

- 모든 서비스 `restart: unless-stopped`, `TZ=Asia/Seoul`.
- 볼륨: `oracle_data`, `redis_data`, `uploads`, `caddy_data`, `prometheus_data`, `grafana_data`.
- 비밀값은 서버의 `deploy/.env`(git 미추적). 저장소에는 `deploy/.env.example`만.
- 앱은 `db` healthcheck 통과 후 기동(`depends_on: condition: service_healthy`).

### 3.1 앱 이미지 (`backend/Dockerfile`)

- 멀티 스테이지: `eclipse-temurin:21.0.13.1_2-jdk-noble`에서 `./gradlew bootJar -x test`(테스트는 CI 담당) → `eclipse-temurin:21.0.13.1_2-jre-noble`에서 실행. 베이스 이미지는 패치 버전까지 고정한다(서버 빌드 시점마다 JDK가 달라지지 않도록). JDK CPU(1·4·7·10월) 때 태그를 올린다.
- non-root 사용자, `/app/uploads` 디렉터리 소유권 부여
- JVM: `-XX:MaxRAMPercentage=75`, 컨테이너 메모리 제한 1GB

### 3.2 운영 환경 변수 (앱)

| 변수 | 값 |
|---|---|
| `DB_URL` | `jdbc:oracle:thin:@//db:1521/XEPDB1` |
| `REDIS_HOST` | `redis` |
| `SERVER_FORWARD_HEADERS_STRATEGY` | `framework` (Caddy 뒤 HTTPS 인식) |
| `SERVER_SERVLET_SESSION_COOKIE_SECURE` | `true` |
| `CRAWLER_THUMBNAIL_UPLOAD_DIR` | `/app/uploads` |
| `TZ` | `Asia/Seoul` |

## 4. 앱 계측 (Actuator + Micrometer)

### 4.1 의존성

- `spring-boot-starter-actuator`
- `io.micrometer:micrometer-registry-prometheus` (Boot BOM 버전)

### 4.2 설정

```yaml
management:
  server:
    port: ${MANAGEMENT_PORT:9091}       # 앱 포트(9090)와 분리. Caddy는 9090만 프록시
  endpoints:
    web:
      exposure:
        include: health,prometheus
  endpoint:
    health:
      probes:
        enabled: true
  metrics:
    tags:
      application: ${spring.application.name}
    distribution:
      percentiles-histogram:
        http.server.requests: true      # p95 계산용
```

### 4.3 보안

관리 포트 분리만으로는 부족하다. Boot는 관리 포트 자식 컨텍스트에도 `springSecurityFilterChain`을 적용하므로, 그대로 두면 `/actuator/prometheus`가 `hasRole("USER")` 체인에 걸려 로그인으로 리다이렉트된다.

`SecurityConfig`에 `@Order(0)` 체인을 추가한다.

- `securityMatcher("/actuator/**")`
- **요청이 관리 포트로 들어온 경우만** `permitAll`, 그 외(앱 포트로 들어온 `/actuator/**`)는 `denyAll`
- 판별: `request.getLocalPort()`를 **실제 기동된 관리 포트**와 비교한다. 설정값은 `0`(랜덤, 테스트)일 수 있으므로 `ManagementPortHolder`가 관리 서버의 `WebServerInitializedEvent`(namespace `management`)에서 포트를 받아 둔다. 관리 포트가 분리되지 않으면 전부 거부.
- 세션 생성 안 함(`STATELESS`), CSRF 비활성(GET 전용 엔드포인트)

방어선이 둘이다: ① Caddy가 관리 포트를 프록시하지 않음, ② 앱 포트로 `/actuator/**`가 와도 403.

## 5. Prometheus

- 수집 대상: `app:9091/actuator/prometheus`, `node-exporter:9100`, 자기 자신
- `scrape_interval: 15s`, `--storage.tsdb.retention.time=15d`
- 외부 공개 없음

## 6. Grafana 공개 방식

### 6.1 결정: 익명 로그인 대신 "외부 공유 대시보드(Shared/Public dashboard)"

| 방식 | 문제 |
|---|---|
| 익명 Viewer (`GF_AUTH_ANONYMOUS_ENABLED`) | Viewer도 `/api/ds/query`로 **임의 PromQL**을 실행할 수 있다. 로그인 화면·API 전체가 외부에 노출된다 |
| **외부 공유 대시보드** | 토큰 URL로 대시보드 1개만 공개. 쿼리는 패널에 고정된 것만 실행된다 |

- 익명 접근 비활성, 회원가입 비활성, 관리자 비밀번호는 `.env`.
- 대시보드·데이터소스는 provisioning 파일로 코드화(`deploy/grafana/provisioning/`).
- 외부 공유 설정은 배포 후 관리자가 UI에서 1회 켜고, 발급된 URL을 README에 건다.

### 6.2 Caddy 경로 허용 목록

`/grafana/*` 중 공유 대시보드에 필요한 경로만 통과시키고 나머지는 404. 관리자는 SSH 터널(`ssh -L 3000:localhost:3000`)로 접속한다.

허용 경로 (Grafana 13.4.0에서 확정, 2026-12-10): `/grafana/public-dashboards/*`(페이지), `/grafana/api/public/*`(대시보드·패널 쿼리 API), `/grafana/public/*`(정적 자산). 이 세 경로만으로 페이지·대시보드 API 200, 패널 쿼리 데이터 반환을 확인했다. 실제 브라우저 렌더링(추가 호출 경로 유무)은 GCP에서 정식 인증서로 확인한다(V11).

### 6.3 대시보드 패널 (provisioning JSON)

| 영역 | 패널 |
|---|---|
| 트래픽 | 초당 요청 수, URI별 p95 응답 시간, 5xx 비율 |
| JVM | Heap 사용량, GC 일시정지, 스레드 수 |
| DB 커넥션 | HikariCP active / idle / pending |
| 호스트 | CPU, 메모리, 디스크 사용률 |
| 상태 | 앱 업타임, 스크레이프 성공 여부 |

## 7. 배포 절차 (첫 수동 배포)

1. (사용자) GCP 프로젝트·결제 계정, 고정 외부 IP 예약, VM 생성, 방화벽 규칙 설정
2. Docker Engine + compose 플러그인 설치
3. 저장소 clone, `deploy/.env` 작성
4. `docker compose up -d db redis` → DB healthy 확인
5. 스키마 적용: `bash deploy/scripts/apply-schema.sh` (README §9.2, `Query.sql` 5~46행 + `docs/sql/` 0~10번)
6. `docker compose up -d` 전체 기동
7. **공개 전 게이트** (`ci-cd-pipeline.md` §5 4-게이트 그대로): admin01/user01 `1234` 로그인 실패, ADMIN_VIEWER POST 403, OpenAI 예산 한도 확인
8. 검증 (§9)
9. Grafana 외부 공유 켜고 README에 데모·대시보드 링크 반영

## 8. 미결정 사항 (사용자 결정 필요)

| 항목 | 선택지 |
|---|---|
| 머신 타입 | e2-standard-2(권장) / e2-medium(4GB, 메모리 부족 위험) / 그 외 |
| 도메인 | sslip.io / DuckDNS / 구매 |
| Oracle DB 백업 | 디스크 스냅샷 수동 / 스냅샷 일정(snapshot schedule) 일 1회 |

## 9. 검증 항목

| # | 항목 | 방법 | 환경 | 결과 (2026-12-10, 로컬) | GCP 결과 (2026-12-16) |
|---|---|---|---|---|---|
| V1 | 기존 테스트 통과 | `./gradlew check` | 로컬 | ✅ 443건(1건은 API 키 환경이라 skip), 커버리지 기준 통과 | (로컬 결과 유효, 최신 576건 통과) |
| V2 | 앱 포트 `/actuator/prometheus` 차단 | 앱 포트로 요청 → 403 | 테스트 + 로컬 compose | ✅ 403 (`ActuatorSecurityIntegrationTest`) | ✅ 컨테이너 안에서 앱 포트 9090 `/actuator/prometheus` → 403. 외부(Caddy 경유)는 `/actuator/prometheus`·`/actuator/health` 404 |
| V3 | 관리 포트 지표 노출 | 관리 포트로 요청 → 200, `http_server_requests` 포함 | 테스트 + 로컬 compose | ✅ | ✅ 컨테이너 안 관리 포트 9091 → `http_server_requests` 계열 640줄, `login_rate_limit_rejected_total` 포함 |
| V4 | Prometheus 타깃 전부 UP | `/api/v1/targets` | 로컬 compose | ✅ app·node·prometheus UP | ✅ app·node·prometheus 3개 UP |
| V5 | Grafana provisioning 대시보드 표시 | 로컬 3000 | 로컬 compose | ✅ | 미확인(3000은 서버 127.0.0.1에만 열림, SSH 터널로 확인 필요) |
| V6 | Caddy 경유 비공개 경로 404 | `/actuator/*`, `/grafana/login`, `/grafana/api/ds/query`, `/grafana/` | 로컬 compose | ✅ 전부 404 | ✅ `/actuator/health`·`/actuator/prometheus`·`/grafana/login`·`/grafana/api/ds/query`·`/grafana/` 전부 404 |
| V7 | 외부 포트 스캔 시 22(내 IP)·80·443만 열림 | `nmap` | GCP | 미실시 | ✅ 부분: nmap 대신 curl로 주요 포트만 외부 확인 — 443 응답, 22는 허용 IP에서 연결, 3000·8080·9090·9091·9100·1521·6379·20201·20202 외부 응답 없음(시간 초과). 서버 수신 포트: 22·80·443(전체), 3000(127.0.0.1), 20201·20202(GCP Ops Agent). 전체 포트 스캔은 미실시 |
| V8 | HTTPS 쿠키 `Secure` | 로그인 응답 | 로컬 compose → GCP 재확인 | ✅ 로컬: `Secure; HttpOnly`, 리다이렉트 `https://`, 로그인 시 세션 ID 교체 | ✅ `JSESSIONID ... Secure; HttpOnly`, HSTS `max-age=31536000`, HTTP→HTTPS 308 |
| V9 | 재부팅 후 전체 자동 복구 | `sudo reboot` | GCP | 미실시 | 미실시(서비스 중단 필요). 근거만 확인: 서버 `docker inspect`로 컨테이너 7개 모두 재시작 정책 `unless-stopped`, `systemctl is-enabled docker` → `enabled` |
| V10 | 실측 메모리 기록 | `docker stats` | 로컬 → GCP | 로컬 참고값: db ~2.0GB, app ~360MB, grafana ~250MB, prometheus ~35MB | db ~1.0GB, app ~376MB(한도 1GB), grafana ~240MB, prometheus ~51MB, caddy ~15MB, node-exporter ~13MB, redis ~3MB. 호스트 7.7GB 중 사용 2.2GB, 스왑 1.0GB 사용 |
| V11 | 공유 대시보드 브라우저 렌더링 | 실제 브라우저 | GCP | 미실시 (로컬은 curl로 페이지·API·패널 쿼리만 확인) | 미실시 |
| V12 | 빈 DB 스키마 재현성 | `apply-schema.sh` 후 앱 기동, 개발 DB와 컬럼·인덱스 diff | 로컬 compose | ✅ diff 0 | 해당 없음 — GCP DB는 빈 DB가 아니라 로컬 개발 DB를 Data Pump로 이관(2026-12-15 배포 작업) |
| V13 | 데모 계정 읽기 전용 | 데모 입장 후 화면·변경 요청 | GCP | — | ✅ (Claude 실측: 2026-12-16 브라우저+curl) 데모 입장 302→`/`, 배너 표시, 관리자 대시보드 200, `/admin/members`·`/hello` 403, 좋아요 POST 403 `READ_ONLY_ACCOUNT` (`demo-account.md`) |
| V14 | 로그인 요청 제한·전달 헤더 위조 | 전달 헤더 7종을 매번 바꿔 가며 `POST /login` 반복(R1은 6회, 실측은 7회) | GCP | — | ✅ (Claude 실측: 2026-12-16 curl) 6·7번째 429 + `Retry-After: 60`, 로그에 실제 접속 IP 기록 (`login-rate-limit.md` R1) |

## 10. 구현 중 발견한 문제 (빈 DB 재현성)

배포 절차 5단계를 로컬 빈 DB에서 먼저 연습하면서, 기존 README §9.2 절차로는 **빈 DB에서 서비스가 재현되지 않는다**는 것을 확인했다.

| 문제 | 원인 | 조치 |
|---|---|---|
| `daily_knowledge.view_count` 누락 → 시드 SQL ORA-00904 | 어떤 SQL에도 해당 DDL이 없음(기존 개발 DB는 다른 경로로 생성된 것으로 추정) | `docs/sql/2026-12-10_daily_knowledge_view_count_oracle.sql` 추가, 0번으로 실행 |
| `idx_tech_news_source` 누락 | README의 "Query.sql 5~45행" 범위가 46행의 인덱스를 빠뜨림 | 범위를 5~46행으로 정정 |
| SQL*Plus에서 `CREATE TABLE` 실패 | 본문 안의 빈 줄(`SQLBLANKLINES` 기본 OFF), 일부 파일 UTF-8 BOM | 스크립트에서 `SET SQLBLANKLINES ON`, BOM·CRLF 제거 |
| ORA-01408 2건 | UNIQUE 제약이 이미 만든 인덱스와 같은 컬럼에 `CREATE INDEX` | 무해. 스크립트가 이 코드만 허용하고 나머지 오류는 실패 처리 |

근본 해결은 마이그레이션 도구(Flyway 등) 도입이며 이 문서의 범위 밖이다.

## Version History

| Version | Date | Changes | Author |
|---|---|---|---|
| 0.3 | 2026-12-16 | §9에 GCP 검증 결과 열 추가(V1~V12), 데모 계정(V13)·로그인 요청 제한(V14) 항목 추가 | Claude |
| 0.2 | 2026-12-10 | 구현·로컬 검증 결과 반영, Grafana 허용 경로 확정, 빈 DB 재현성 문제(§10) 기록 | Claude |
| 0.1 | 2026-12-10 | 최초 작성 (클라우드 GCP 확정, 모니터링 추가) | Claude |
