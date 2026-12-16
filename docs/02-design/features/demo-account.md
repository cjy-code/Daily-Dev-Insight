# 공개 데모 계정 (DEMO 역할 + 원클릭 입장) Design Document

> **Project**: dailyDevInsight
> **Date**: 2026-12-15
> **Status**: v0.3 — Codex 교차검증 3회(최종: 블로커 없음, "구현 진행 가능"), 사용자 결정 3건 반영. §5 승인 완료. 구현 완료(feat/demo-account, 미커밋) · `./gradlew check` 통과 · Codex 구현 검증 3회(최종 "커밋 가능") · 수동 브라우저 확인(D18) 완료(2026-12-16, 로컬)
> **선행 설계**: `openai-usage-guardrail.md`(ADMIN_VIEWER), `live-demo-monitoring.md`(GCP 데모)

---

## Context Anchor

| Key | Value |
|-----|-------|
| **WHY** | 데모 링크를 이력서에 넣는다. 이력서를 본 불특정 다수가 접속하므로, 공유 계정을 주면 누군가 비밀번호 변경·탈퇴로 계정을 망가뜨리거나 공개 사이트에 글을 남길 수 있다 |
| **SUCCESS** | 방문자가 로그인 화면의 버튼 한 번으로 사용자 화면과 관리자 콘솔을 둘러볼 수 있고, 계정 변경·댓글·좋아요·북마크·관리자 변경 요청은 서버에서 403으로 차단된다 |
| **SCOPE** | `DEMO` 역할, 원클릭 입장 endpoint, 권한 매처, 거부 응답, 데모 배너·비활성 UI, 역할 관리 화면, 운영 절차 |
| **OUT OF SCOPE** | 공개 회원가입, 소셜 로그인, 데모 데이터 주기 초기화, 전체 RBAC 개편, 요청 속도 제한 구현(§3에서 후속 필수 항목으로 고정) |

> **사용자 결정 (2026-12-15)**
> 1. 계정 하나로 사용자 화면+관리자 콘솔을 보는 **통합 DEMO 역할**
> 2. ID/PW 입력 대신 **"데모로 둘러보기" 버튼**
> 3. **데모 배너**
> 4. **댓글 차단**
> 5. **좋아요·북마크 차단** (완전한 읽기 전용)
> 6. 상세 조회 시 **조회수 증가는 허용** (의도된 부수효과)
> 7. 관리자 생성·크롤링 화면 GET의 **기본값 멱등 생성은 허용**, 이미 있으면 아무것도 바꾸지 않음을 테스트로 고정
>
> **검사하지 않은 범위**: 브라우저 동작, 서버 DB의 실제 `users` 컬럼 제약(저장소 DDL과 로컬 DB만 확인), 관리자 GET 화면 중 §1에 적지 않은 화면의 부수효과(대표 화면만 확인, 나머지는 기존 guardrail 규칙을 신뢰).

---

## 1. 확인한 현재 상태

- `SecurityConfig`
  - 관리자 체인(`/admin/**`): members는 `ADMIN`만, 그 외 `GET`/`HEAD`는 `ADMIN`·`ADMIN_VIEWER`, 나머지는 `ADMIN`. 거부 시 `ADMIN_VIEWER`는 403(`writeViewerDenied`). JSON 여부를 **요청 `Content-Type`만으로** 판별한다(`SecurityConfig.java:217`).
  - 사용자 체인: 로그인·정적 경로 외 **모든 요청이 `hasRole("USER")`**. accessDeniedHandler 없음. 로그인 성공 핸들러는 `ROLE_USER`만 허용.
  - CSRF 기본 활성. 세션은 앱 메모리(spring-session 없음). Spring Boot 3.2 / Security 6.
- 사용자 쪽 GET 경로(전수): `/`, `/index`, `/hello`, `/insights/{type}/{id}`, `/mypage`, `/mypage/profile|password|activity|withdraw`, `GET /api/insights`, `GET /api/insights/{type}/{id}`, `/login`, `/admin/login`.
- 사용자 쪽 변경 요청(전수): 좋아요·북마크 토글 `POST`, 댓글 작성 `POST`·삭제 `DELETE`, `/mypage/profile|password|withdraw` `POST`, `/auth/logout` `POST`.
- **GET 부수효과**
  - `GET /insights/{type}/{id}`: 세션별 첫 조회 시 조회수를 DB에서 1 증가(`InsightPageController.java:125`, `InsightDetailService.incrementViewCount`).
  - `GET /admin/generation`: 기본 프롬프트 템플릿·생성 스케줄이 없으면 생성(`AdminPageController.java:171`, `GenerationScheduleService.getOrCreateSchedule`).
  - `GET /admin/crawling`: 기본 크롤링 스케줄이 없으면 생성(`CrawlScheduleService.java:47`).
  - 기존 guardrail §2.1도 이 멱등 생성을 "예외로 허용"이라고 명시한다.
- 역할 관리: `AdminManagementService.normalizeRole`은 `USER`/`ADMIN`/`ADMIN_VIEWER`만 허용(`:705`). `members.html` select에도 `DEMO` 옵션이 없다.
- 댓글 UI: 원 댓글 폼 외에 기존 댓글의 "답글" 버튼과 `insight-detail.js`가 동적으로 만드는 답글 폼이 있다.
- `CustomUserDetailsService`: `"ROLE_" + users.role`, `status != ACTIVE`면 disabled.
- `OracleSchemaMigrationRunner.ensureSeedUserPasswordsHashed`: id 9001/9002만 평문을 BCrypt로 재기록. 새 계정은 대상이 아니다.
- 관리자 열람 UI: `adminNav.html`의 `data-admin-readonly` 배지 → `admin-nav.js`가 변경 폼 비활성화. `generation-compose.html`은 `hasRole('ADMIN_VIEWER')`로 안내·`inert`.
- `AuthController.resolveLogoutRedirectUrl`: `ADMIN`·`ADMIN_VIEWER`는 `/admin/login?logout`, 그 외 `/login?logout`.
- `LoginController`: `demoUnavailable` 파라미터 처리 없음.

## 2. 설계

### 2.1 역할

- 새 역할 `DEMO` (`users.role = 'DEMO'`, 권한 `ROLE_DEMO`). DDL 변경 없음.
- `ADMIN_VIEWER`는 그대로 둔다(운영자용 관리자 열람 계정). `DEMO`는 **공개 방문자 전용** 역할이다.
- `normalizeRole`과 `members.html` select에 `DEMO`를 추가한다. 운영자가 회원 화면에서 데모 계정을 저장할 때 역할이 바뀌지 않게 하기 위함이다.

### 2.2 권한 매트릭스

| 요청 | USER | DEMO | ADMIN_VIEWER | ADMIN |
|---|---|---|---|---|
| 사용자 GET 허용 목록(§2.3) `GET`/`HEAD` | 허용 | **허용** | 기존 거부 | 기존 거부 |
| 그 밖의 사용자 GET | 허용 | **403** | 기존 거부 | 기존 거부 |
| 좋아요·북마크 토글 `POST` | 허용 | **403** | 거부 | 거부 |
| 댓글 작성 `POST`, 삭제 `DELETE` | 허용 | **403** | 거부 | 거부 |
| `/mypage/profile`·`password`·`withdraw` `POST` | 허용 | **403** | 거부 | 거부 |
| `POST /auth/logout` | 허용 | 허용 | 허용 | 허용 |
| `/admin/members` 및 하위 | 거부 | **403** | 403 | 허용 |
| 그 외 `/admin/**` `GET`/`HEAD` | 거부 | **허용** | 허용 | 허용 |
| `/admin/**` 변경 요청 | 거부 | **403** | 403 | 허용 |
| 아이디·비밀번호 폼 로그인 | 허용 | **거부** | 관리자 폼만 | 관리자 폼만 |

**허용하는 부수효과 (사용자 결정 6·7)**

| 경로 | 부수효과 | 판단 |
|---|---|---|
| `GET /insights/{type}/{id}` | 조회수 +1 (세션당 1회) | 정상 열람 통계. 계정·콘텐츠를 훼손하지 않음 |
| `GET /admin/generation`, `/admin/crawling` | 기본값이 **없을 때만** 생성 | 이미 있으면 변경 없음을 테스트(D7)로 고정. 서버는 이관 데이터로 이미 초기화됨 |

이 둘 외의 GET이 DB를 바꾸면 결함으로 본다.

### 2.3 매처

사용자 체인 (순서 중요):

1. 기존 permitAll 경로 + `POST /auth/demo-login`
2. `/auth/logout` → `authenticated()`
3. `GET`, `HEAD` 허용 목록 → `hasAnyRole("USER", "DEMO")`. **실제 컨트롤러 경로를 하나씩** 열거한다(`/**` 와일드카드 금지).
   - `/`, `/index`
   - `/insights/*/*` (`InsightPageController` 상세)
   - `/mypage`, `/mypage/profile`, `/mypage/password`, `/mypage/activity`, `/mypage/withdraw`
   - `/api/insights` (`DailyInsightRestController`), `/api/insights/*/*` (`InsightDetailRestController` 상세 상태)
4. `anyRequest()` → `hasRole("USER")`

`GET /**`나 하위 와일드카드가 아니라 **경로 단위 허용 목록**을 쓴다. 나중에 추가되는 GET은 하위 경로라도 `DEMO`에게 기본으로 막히고(안전한 실패), 데모에 보여줄 화면이면 목록에 명시적으로 추가한다. `/hello`는 테스트용 화면이라 넣지 않는다. 정적·에러 경로(`/error`, `/css/**`, `/js/**`, `/images/**`, `/fonts/**`, `/uploads/**`)와 `/login`, `/admin/login`은 기존 permitAll 그대로다.

관리자 체인: 기존 3번 매처(`GET`/`HEAD /admin/**`)를 `hasAnyRole("ADMIN", "ADMIN_VIEWER", "DEMO")`로 확장. members 매처와 `anyRequest().hasRole("ADMIN")`은 그대로다.

### 2.4 거부 응답

- 판별 함수 `isReadOnlyAccount(auth)` = `ROLE_ADMIN_VIEWER` 또는 `ROLE_DEMO`.
- 관리자 체인: `processAdminAccessDenied`의 열람 계정 분기를 `isReadOnlyAccount`로 바꾼다. CSRF 실패 처리가 먼저인 순서는 유지.
- 사용자 체인: `DEMO`일 때만 403을 반환하는 accessDeniedHandler를 추가한다. 그 외 역할은 Spring 기본 동작을 유지한다. CSRF 실패는 기본 처리.
- JSON 판별: 요청 `Content-Type`이 JSON이거나 **`Accept`에 `application/json`이 포함**되면 JSON으로 응답한다. 기존 `writeViewerDenied`도 같은 조건으로 바꾼다(ADMIN_VIEWER 동작이 넓어지는 방향이라 기존 테스트와 충돌하지 않는지 D13으로 확인).
- 문구: DEMO는 "데모 계정에서는 사용할 수 없는 기능입니다.", ADMIN_VIEWER는 기존 문구. `errorCode: READ_ONLY_ACCOUNT` 공통. HTML 안내의 돌아가기 링크는 사용자 체인 `/`, 관리자 체인 `/admin/dashboard`.

### 2.5 원클릭 입장 `POST /auth/demo-login`

설정 (기본은 꺼짐):

| 프로퍼티 | 환경변수 | 기본값 |
|---|---|---|
| `demo.enabled` | `DEMO_ENABLED` | `false` |
| `demo.user-id` | `DEMO_USER_ID` | `demo` |

처리 순서:

1. CSRF 토큰 필수. 사용자 체인의 CSRF 필터가 **컨트롤러보다 먼저** 검사하므로, 토큰이 없으면 설정과 관계없이 403이다.
2. (컨트롤러) `demo.enabled=false`면 404.
3. `UserDetailsService.loadUserByUsername(demo.user-id)`로 사용자 정보를 읽는다. 계정이 없으면 4번 실패 처리.
4. **최종 판정은 로드한 `UserDetails` 기준**: 권한이 정확히 `ROLE_DEMO` 하나이고 `isEnabled()`(= `status ACTIVE`)일 때만 진행한다. 설정이 실수로 다른 계정을 가리켜도 `DEMO`가 아니면 거부한다. 이 endpoint가 관리자 로그인 우회로가 되지 않게 하는 핵심 조건이다. 실패 시 `/login?demoUnavailable`.
5. 인증 객체 생성: `UsernamePasswordAuthenticationToken.authenticated(userDetails, null, userDetails.getAuthorities())`.
6. 세션 처리 (Spring Security 6, 폼 로그인과 같은 후처리):
   - 세션 고정 방지: `ChangeSessionIdAuthenticationStrategy`
   - CSRF 토큰 교체: `CsrfAuthenticationStrategy`(체인에 등록된 `CsrfTokenRepository` 사용)
   - 위 두 전략을 `CompositeSessionAuthenticationStrategy`로 묶어 `onAuthentication` 호출
   - `SecurityContextHolder.createEmptyContext()`에 인증 객체를 넣고 `SecurityContextHolder`에 설정
   - 사용자 체인과 **같은** `SecurityContextRepository`(기본 `DelegatingSecurityContextRepository`: `HttpSession` + request attribute)로 `saveContext` 명시 호출
7. `target` 파라미터: `user`(→ `/`)와 `admin`(→ `/admin`)만 허용한다. 누락·빈 값·그 밖의 값(`//evil`, 절대 URL, 복수 값 포함)은 `/`. 사용자가 입력한 문자열을 리다이렉트 주소로 쓰지 않는다.
8. 이미 다른 계정으로 로그인한 상태에서 눌러도 6번 절차로 데모 인증으로 교체된다.

폼 로그인 차단: 사용자·관리자 로그인 성공 핸들러의 허용 역할 집합에 `ROLE_DEMO`를 넣지 않는다. 기존 `processRoleBoundLoginSuccess`가 허용 역할이 아니면 로그아웃 후 `?error`로 보내므로 추가 코드는 없다(Codex 확인, `SecurityConfigLoginFlowTest`의 교차 로그인 테스트와 같은 경로).

### 2.6 화면

- 로그인 화면(`views/login.html`, `views/admin-login.html`):
  - `LoginController`가 `demoEnabled`(= `demo.enabled`) 모델 값을 넣고, 참일 때만 **"데모로 둘러보기"** 버튼을 보인다. 폼은 `th:action`으로 CSRF 토큰 자동 포함, `target`은 각각 `user`/`admin`. 아래에 "읽기 전용 데모 계정으로 입장합니다" 안내.
  - (2026-12-16 사용자 피드백 반영) 로그인 카드에 **[계정 로그인 | 데모 체험]** 전환 탭(라디오+CSS, JS 없음)을 두고, 선택된 쪽 패널만 보인다. 기본 탭은 **데모 체험**(이력서 링크 방문자 대상). 단, 로그인 실패(`loginError`, 관리자는 `adminLoginError`·`adminDeniedError`·`adminCsrfError`)로 돌아온 경우는 **계정 로그인** 탭을 먼저 연다. 제목 아래 안내 문구도 탭에 맞춰 바뀐다. 데모 버튼은 아이콘·"방문자 추천" 배지·설명이 들어간 카드형(관리자 화면은 주황 테마). `demo.enabled=false`면 탭 없이 기존 입력 폼만 보인다.
  - `demoUnavailable` 파라미터가 있으면 "지금은 데모를 이용할 수 없습니다." 메시지를 보인다.
- 데모 배너: `hasRole('DEMO')`일 때 사용자 헤더(`fragments/header.html`)와 관리자 내비(`fragments/adminNav.html`)에 "데모 모드 · 읽기 전용" 표시. 사용자 쪽에는 **관리자 콘솔 둘러보기**(`/admin`), 관리자 쪽에는 **사용자 화면으로**(`/`) 링크.
- 관리자 열람 UI 재사용: `adminNav.html`의 `data-admin-readonly` 배지와 `generation-compose.html`의 안내·`inert` 조건을 `hasAnyRole('ADMIN_VIEWER','DEMO')`로 확장. members 메뉴는 이미 `hasRole('ADMIN')`이라 숨겨진다.
- 사용자 쪽 (`DEMO`일 때):
  - 상세 페이지 루트 요소에 `data-read-only="true"`를 붙인다(`th:attr`, `hasRole('DEMO')`). 서버 템플릿과 JavaScript가 이 값 하나를 공통 기준으로 쓴다.
  - 좋아요·북마크 버튼: 템플릿에서 `disabled` + "데모에서는 사용할 수 없습니다" 툴팁. `insight-detail.js`의 클릭 처리기는 읽기 전용이면 요청을 보내지 않는다. 숫자 표시는 유지.
  - 댓글 (서버 렌더링): 입력 폼과 "답글"·삭제 버튼을 렌더링하지 않고 "데모에서는 댓글을 작성할 수 없습니다" 안내.
  - 댓글 (JavaScript 재렌더링): `insight-detail.js`는 페이지 진입 직후 `GET /api/insights/{type}/{id}`로 댓글을 **다시 그린다**(`:383`). 이때 `buildCommentHtml`이 답글 버튼을 조건 없이(`:102`), 본인 댓글 삭제 버튼을 조건부로(`:99`) 만든다. 읽기 전용이면 `buildCommentHtml`이 답글·삭제 버튼을 만들지 않고, 답글 폼 생성·댓글 제출 처리기를 등록하지 않는다. 폼 요소가 없을 때 null 참조가 없도록 기존 `querySelector` 결과를 확인한다.
  - 마이페이지 프로필·비밀번호·탈퇴 폼: `inert` + 안내.
- 화면 처리는 UX 보조이며 서버 매처가 본체다.

### 2.7 로그아웃

`DEMO`는 `/login?logout`으로 이동한다. `resolveLogoutRedirectUrl`은 변경하지 않는다.

### 2.8 운영

- 데모 계정 생성(운영자, 서버 DB에서 1회):
  - `user_id='demo'`, `role='DEMO'`, `status='ACTIVE'`, 이름 "데모 방문자", 이메일 `demo@example.invalid`.
  - 비밀번호는 아무도 모르는 무작위 값의 BCrypt 해시(`{bcrypt}$2...`). 폼 로그인이 막혀 있어 쓰이지 않지만, `{id}` 접두어가 없는 값은 `DelegatingPasswordEncoder`에서 예외가 나므로 형식은 지킨다.
  - 실제 SQL과 해시는 커밋하지 않는다. 생성 절차만 README 배포 절차에 적는다.
- `.env`에 `DEMO_ENABLED=true`. `deploy/.env.example`과 `deploy/docker-compose.yml` app 환경변수에 `DEMO_ENABLED`(기본 `false`) 추가.
- 데모 닫기: `status='INACTIVE'`면 새 입장이 막힌다. 이미 열린 세션은 유지되므로 즉시 끊으려면 앱을 재시작한다(guardrail §2.3과 같은 제약). 더 빠른 차단은 `DEMO_ENABLED=false` 후 앱 재생성.

## 3. 위험과 판단

| 위험 | 판단 |
|---|---|
| 공개 endpoint 반복 호출로 메모리 세션·DB 조회 누적 | 로그인 화면 GET도 이미 방문마다 세션을 만들므로 새 종류의 위험은 아니지만, 공개 데모에서 실재하는 위험이다. **이력서 링크 공개 전 후속 필수 항목**으로 고정: Caddy 또는 앱 단의 `/auth/demo-login`·`/login` 요청 속도 제한, 또는 세션 상한. 이 설계의 구현 범위에는 넣지 않는다 |
| 관리자 GET에 확인하지 않은 부수효과 | §2.2 허용 표 외의 GET 부수효과는 결함. 대표 화면은 D6·D7로 확인. 그 밖의 관리자 GET은 기존 guardrail 규칙을 신뢰(검사하지 않은 범위) |
| 마이페이지 조회 화면 노출 | 데모 계정 자신의 가짜 정보(무효 도메인 이메일)만 보인다 |
| 역할·상태 변경이 열린 세션에 즉시 반영 안 됨 | 앱 재시작 또는 `DEMO_ENABLED=false`로 대응(§2.8) |

## 4. 테스트

`SecurityConfig`를 적용한 MockMvc(필터 활성)에서 실행한다. 필터를 끈 테스트는 증거로 인정하지 않는다.

**입장 (§2.5)**

| ID | 시나리오 | 기대 |
|---|---|---|
| D1 | `demo.enabled=false`에서 **유효한 CSRF를 포함한** `POST /auth/demo-login` | 404, 인증 안 됨 |
| D2 | CSRF 없이 POST (활성·비활성 각각) | 403(CSRF 필터가 먼저 거부), 인증 안 됨 |
| D3 | 활성, DEMO·ACTIVE 계정, `target` = `user` / `admin` / 누락 / 빈 값 / `//evil` / `https://evil` / 복수 값 | 인증됨, 각각 `/`, `/admin`, 나머지 전부 `/` |
| D4 | 설정 계정이 없음 / role `ADMIN` / role `USER` / status `INACTIVE` | 인증 안 됨, `/login?demoUnavailable` |
| D5 | 입장 전후 세션 ID, 입장 후 다음 요청의 인증, 입장 전 CSRF 토큰으로 POST | 세션 ID 변경, 다음 요청 DEMO로 인증 유지, 이전 토큰은 거부 |
| D5b | USER로 로그인한 상태에서 데모 입장 | 인증이 DEMO로 교체됨 |

**권한 (§2.2, §2.3)**

| ID | 시나리오 | 기대 |
|---|---|---|
| D6 | DEMO로 §2.3 허용 목록 **전 경로**(`/`, `/index`, 상세, `/mypage` 5개, `/api/insights`, `/api/insights/{type}/{id}`) GET·HEAD, 관리자 GET(dashboard, generation, crawling) | 200 |
| D6b | DEMO로 허용 목록 하위의 존재하지 않는 경로(예: `/mypage/x`, `/api/insights/a/1/x`) | 403 (와일드카드로 열리지 않음) |
| D7 | 기본값이 이미 있는 상태에서 DEMO가 `/admin/generation`, `/admin/crawling` GET | 템플릿·스케줄 행 수와 내용 변화 없음 |
| D7b | DEMO가 상세 GET 두 번 | 조회수 1 증가(세션당 1회, 허용된 부수효과) |
| D8 | DEMO로 좋아요·북마크 토글, 댓글 작성·삭제, 마이페이지 POST 3종 | 403, 해당 서비스 `verifyNoInteractions` |
| D9 | DEMO로 `/admin/members` GET, 관리자 POST 전수(컨트롤러 매핑 목록 기준, LLM 생성 포함) | 403, 해당 서비스 `verifyNoInteractions` |
| D10 | DEMO로 허용 목록 밖 GET(`/hello`) | 403 |
| D11 | DEMO 거부 시 `Content-Type: application/json` 또는 `Accept: application/json` | 403 JSON, 302 아님 |
| D12 | `demo` 계정으로 사용자·관리자 폼 로그인 | `?error` 리다이렉트, `unauthenticated()`, 이후 보호 URL 접근 거부 |
| D13 | USER·ADMIN·ADMIN_VIEWER 기존 동작 | 변화 없음(기존 테스트 통과) |
| D13b | ADMIN_VIEWER 거부 시 `Content-Type` 없이 `Accept: application/json`만 | 403 JSON (§2.4 새 분기) |

**역할·화면**

| ID | 시나리오 | 기대 |
|---|---|---|
| D14 | `CustomUserDetailsService`가 `DEMO`를 `ROLE_DEMO`로 변환 | 통과 |
| D15 | `normalizeRole("DEMO")`, members 화면에서 DEMO 계정 저장 | 역할 유지 |
| D16 | `demo.enabled` false/true에 따른 로그인 화면 버튼 노출, `demoUnavailable` 메시지, 기본 탭(데모 체험)·로그인 실패 시 계정 로그인 탭 | 조건대로 렌더링 |
| D17 | DEMO 서버 렌더링(MockMvc): 배너·상호 링크, members 메뉴 없음, 상세 루트 `data-read-only="true"`, 댓글 폼·답글·삭제 버튼 없음, 좋아요·북마크 `disabled`, 마이페이지 폼 `inert` | 조건대로 렌더링 |
| D18 | **브라우저 수동 확인**(JavaScript 재렌더링): DEMO로 댓글이 있는 상세를 열고 API 재렌더링 후에도 답글·삭제 버튼과 답글 폼이 없음, 좋아요·북마크 클릭 시 네트워크 요청 없음, 콘솔 오류 없음 | 조건대로 동작 |

D18은 이 프로젝트에 JavaScript 테스트 도구가 없어 MockMvc로 검출할 수 없으므로, 구현 후 로컬 브라우저에서 확인하고 결과를 분석 문서에 기록한다. 서버 매처(D8)가 실제 차단을 보장하므로 D18 실패는 UX 결함이며 보안 결함은 아니다.

## 5. 승인 완료 (2026-12-15 사용자)

1. 관리자 로그인 화면에도 데모 버튼 표시 (§2.6)
2. JSON 거부 판별에 `Accept` 헤더 추가, 기존 `ADMIN_VIEWER` 응답도 같이 적용 (§2.4)

## Version History

| Version | Date | Changes | Author |
|---|---|---|---|
| 0.3 | 2026-12-15 | Codex 2차 교차검증 반영: GET 허용 목록을 경로 단위로 축소(와일드카드 제거, D6b), CSRF 선검사 순서 정정(D1·D2), 댓글 JavaScript 재렌더링 차단 설계(`data-read-only`, D18 수동 확인), ADMIN_VIEWER `Accept` 회귀 테스트(D13b) | Claude |
| 0.2 | 2026-12-15 | Codex 1차 교차검증 반영(GET 부수효과, 허용 목록, Security 6 세션·CSRF 후처리, 역할 관리, 댓글 답글 UI, Accept 판별, 실패 안내, 테스트 확장), 사용자 결정 3건(조회수 허용, 관리자 GET 멱등 생성 허용, 좋아요·북마크 차단) | Claude |
| 0.1 | 2026-12-15 | 최초 작성 | Claude |
