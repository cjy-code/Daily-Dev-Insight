# OpenAI 사용 권한 분리 (ADMIN_VIEWER) Design Document

> **Project**: dailyDevInsight
> **Date**: 2026-12-02
> **Status**: 사용자 승인·Codex 설계 교차검증 반영, 구현됨 (배포 전 운영 항목 미완료)
> **Plan**: `docs/01-plan/features/openai-usage-guardrail.md`

---

## Context Anchor

| Key | Value |
|-----|-------|
| **WHY** | 공개 저장소 README에 `admin01/1234`가 노출되어 있어, 그대로 데모를 공개하면 누구나 OpenAI 비용을 발생시킬 수 있다 |
| **SUCCESS** | 공개 열람 계정은 관리자 화면 조회만 가능하고 모든 변경 요청은 서버에서 403으로 차단된다. 예약 생성 실패가 무제한 OpenAI 호출로 이어지지 않는다 |
| **SCOPE** | 역할 분리, 열람 계정 UX, 예약 생성 재시도 제한, 공개 전 계정 정리 |
| **OUT OF SCOPE** | Redis 일일 상한(Plan 옵션 B, 상한 값 미확정), 전체 RBAC 개편, LLM 타임아웃, 공개 회원가입 |

> **검사하지 않은 범위**: 실제 DB의 `users.role` 제약(저장소 DDL만 확인), 브라우저 동작, 실제 OpenAI 호출.

---

## 1. 확인한 현재 상태

- `SecurityConfig.java`: `/admin/**`는 로그인·정적 경로 외 전부 `hasRole("ADMIN")`. 로그인 성공 핸들러도 `ROLE_ADMIN`만 허용.
- `CustomUserDetailsService`: DB `role`을 `ROLE_` + 값으로 변환. 새 역할에 변경 불필요.
- `backend/Query.sql`: `users.role VARCHAR2(20)`, CHECK 제약 없음.
- `AdminManagementService.normalizeRole`: `USER`/`ADMIN`만 허용. `members.html` select도 동일.
- `AuthController.resolveLogoutRedirectUrl`: `ROLE_ADMIN`만 관리자 로그인 화면으로 이동.
- `processAdminAccessDenied`: 권한 거부를 로그인 화면으로 302 처리. `fetch`는 리다이렉트를 따라가 HTML을 JSON으로 파싱하려다 실패한다.
- 관리자 변경 요청은 모두 POST이며 LLM을 직접 호출하는 GET은 없다.
- `members.html`은 전체 회원 이메일을 표시한다. 공개 열람 계정에는 개인정보 노출이다.

## 2. 설계

### 2.1 권한 매트릭스

| 요청 | ADMIN | ADMIN_VIEWER | USER / 익명 |
|---|---|---|---|
| `GET`,`HEAD /admin/members` 및 하위 | 허용 | **403** | 기존 거부 |
| 그 외 `GET`,`HEAD /admin/**` | 허용 | 허용 | 기존 거부 |
| POST 등 나머지 메서드 | 허용 | **403** | 기존 거부 |
| `/admin/login` | 허용 | 허용 | 허용 |
| 사용자 화면(`/`) | 기존 거부 | 거부 | 기존대로 |

회원 화면 차단은 Plan에 없던 **추가 제안**이다(승인 필요).

매처 순서:

1. 기존 permitAll 경로
2. `/admin/members`, `/admin/members/**` → `hasRole("ADMIN")`
3. `GET`, `HEAD /admin/**` → `hasAnyRole("ADMIN", "ADMIN_VIEWER")`
4. `anyRequest()` → `hasRole("ADMIN")`

기본이 거부이므로 이후 추가되는 변경 endpoint도 자동 차단된다. **GET은 LLM 호출이나 업무 데이터 변경을 하지 않는다**를 규칙으로 유지한다. 기본 템플릿·스케줄을 멱등 생성하는 기존 GET은 예외로 허용한다.

### 2.2 로그인·로그아웃·거부 응답

- 관리자 로그인 성공 핸들러는 허용 역할 집합(`ROLE_ADMIN`, `ROLE_ADMIN_VIEWER`)을 받도록 변경.
- 로그아웃은 두 역할 모두 `/admin/login?logout`으로 이동.
- `ADMIN_VIEWER`의 권한 거부(CSRF 제외)는 302 대신 **403**. `fetch`(JSON) 요청은 JSON `{message}`, 화면 요청은 `/admin/dashboard` 링크가 있는 안내를 반환.
- 기존 CSRF 처리와 USER의 관리자 접근 처리는 유지.

### 2.3 역할 부여

- 열람 계정은 운영자가 SQL로 만든다. `normalizeRole`과 회원 화면 select에 `ADMIN_VIEWER`를 추가해, 운영자가 열람 계정을 저장할 때 USER로 바뀌는 것을 막는다.
- 열람 계정은 POST가 차단되므로 자기 승격이 불가능하다.
- 역할·상태 변경은 **이미 로그인된 세션에 즉시 반영되지 않는다**. 회수 시 앱 재시작이 필요하다.

### 2.4 화면

- 회원 메뉴는 숨기고 "열람 전용" 배지를 표시. 변경 폼은 DOM을 유지한 채 `inert`로 비활성화해 기존 JS의 null 참조를 피한다.
- 수동 생성 새창의 입력·생성 영역도 `inert` 처리한다.
- 화면 처리는 UX 보조이며 서버 매처가 본체다.

### 2.5 예약 생성 재시도 제한

확인 사실: `ScheduledGenerationExecutor`는 매분 조건을 검사하고 성공 시에만 `markExecuted`를 호출한다. `isExecutionDue`는 마지막 실행 이후의 예정 시각이 지났는지 보므로, 실행 이력이 있는 상태에서 실패하면 **성공할 때까지 매분 재실행**된다. 트렌드 LLM도 매번 다시 호출되며, 이미지 생성은 실패 지점에 따라 달라진다.

결정안: **LLM 호출 전에 `markExecuted`를 호출**해 실패·예외·기동 중단에도 재시도되지 않게 한다. 크롤링 실행기와 같은 정책이다. 자동 재시도는 없어지고 다음 예정 시각까지 기다리며, 필요 시 관리자가 수동 생성한다.

- 기존 `ScheduledGenerationExecutorTest`에 실패 시 미기록을 기대하는 검증이 있으면 새 정책으로 교체.
- `live-demo-deployment.md` §6의 "다음 분 재시도" 서술도 갱신.

### 2.6 공개 전 운영 계정

- `admin01`, `user01`의 공개된 비밀번호를 교체하거나 비활성화.
- 데모 DB에 공개용 `ADMIN_VIEWER` 계정을 별도 생성. 실제 비밀번호는 커밋하지 않음.
- 공개 전 운영자가 생성·크롤링 화면을 한 번 열어 기본 데이터를 만든다. GET의 멱등 초기화가 열람 계정에서 실행되지 않게 하기 위함이다.
- 비밀번호·역할 변경 후에는 앱을 재시작해 기존 세션을 폐기한다.
- OpenAI 전용 프로젝트 키와 월 예산을 설정. 예산이 하드 차단인지 알림인지 콘솔에서 확인 필요.

## 3. 테스트

| ID | 시나리오 | 기대 |
|---|---|---|
| T1 | VIEWER 관리자 로그인 | `/admin` 이동 |
| T2 | VIEWER 사용자 로그인 | 거부 |
| T3 | VIEWER GET dashboard/generation/crawling | 200 |
| T4 | VIEWER GET members | 403 |
| T5 | VIEWER가 유효 CSRF로 LLM endpoint 5개 POST | 403, 서비스 미호출 |
| T6 | VIEWER가 유효 CSRF로 회원 변경·스케줄·크롤링 POST | 403, 서비스 미호출 |
| T7 | VIEWER JSON 요청 거부 | 403 JSON, 302 아님 |
| T8 | ADMIN GET/POST, USER 차단, CSRF 실패 | 기존 동작 유지 |
| T9 | VIEWER 로그아웃 | `/admin/login?logout` |
| T10 | 예약 생성 실패 또는 예외 | `markExecuted` 1회 호출 |
| T11 | `normalizeRole` | 세 역할 허용, 그 외 거부 |

T5·T6은 `SecurityConfig`를 import한 MockMvc에서 실행해야 한다. 필터를 끈 테스트는 증거로 인정하지 않는다.

## 4. 승인 완료 (2026-12-02 사용자)

1. 열람 계정의 회원 화면 차단 (§2.1)
2. 예약 생성 실패 시 자동 재시도 제거 (§2.5)
3. Redis 일일 상한을 후속으로 분리

## Version History

| Version | Date | Changes | Author |
|---|---|---|---|
| 0.2 | 2026-12-02 | 승인 3건, Codex 교차검증, 구현 방식 반영 | Claude |
| 0.1 | 2026-12-02 | 최초 작성 | Claude |
