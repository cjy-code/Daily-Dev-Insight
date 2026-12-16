# 로그인·데모 입장 요청 횟수 제한 Design Document

> **Project**: dailyDevInsight
> **Date**: 2026-12-16
> **Status**: v0.4 — Codex 설계 교차검증 3회(최종 "구현 진행 가능"). 구현 완료(feat/login-rate-limit, 미커밋) · `./gradlew check` 통과 (576개, 실패 0) · Codex 구현 검토 5회(최종 "커밋 가능")
> **선행 설계**: `demo-account.md` §3(공개 전 후속 필수 항목), `live-demo-monitoring.md`(Caddy·배포 구조)

---

## Context Anchor

| Key | Value |
|-----|-------|
| **WHY** | 데모 링크를 이력서에 공개하면 로그인 화면이 불특정 다수에게 열린다. 지금은 ① `POST /login`·`/admin/login`에 비밀번호를 무한정 대입할 수 있고 ② `POST /auth/demo-login`을 반복 호출하면 인증 세션이 메모리에 계속 쌓인다 |
| **SUCCESS** | 같은 IP에서 정해진 횟수를 넘긴 로그인·데모 입장 POST는 컨트롤러·인증 처리 전에 429로 거절되고, 일반 방문(조회 GET)과 정상적인 로그인은 영향받지 않는다 |
| **SCOPE** | 앱 서블릿 필터 하나(IP별 1분 고정 창 카운터), Caddy 전달 헤더 정리(`Forwarded`·`X-Forwarded-Prefix`·`-Port`·`-Ssl` 제거), 설정값, 429 응답, 거절 지표, 테스트 |
| **OUT OF SCOPE** | Caddy 플러그인 방식, Redis 공유 카운터(서버 1대), 계정 단위 잠금, CAPTCHA, 세션 수 상한, 조회 GET 제한 |

> **사용자 결정 (2026-12-16)**: 앱 안에서 IP별로 세는 방식(B안). 기준값 데모 입장 1분 10회, 로그인 1분 5회(사용자가 바꿀 수 있음).
>
> **검사하지 않은 범위**: 실제 서버에서 Caddy가 클라이언트가 보낸 전달 헤더를 덮어쓰거나 지우는지(`X-Forwarded-For/Proto/Host` 덮어쓰기, `Forwarded`·`X-Forwarded-Prefix`·`-Port`·`-Ssl` 제거)(Caddy 2.11 기본 동작을 근거로 설계, §5 R1 수동 확인으로 검증), 부하 상황의 메모리 사용량 측정.

---

## 1. 확인한 현재 상태 (구현 전, 2026-12-16 기준)

> 아래는 이 기능을 넣기 전 상태다. 위조 가능 헤더 문제는 §2.3에서 Caddyfile에 제거 설정을 넣어 해결했다.

- 배포 구조: 외부 포트는 Caddy(80/443)만 열려 있고 app(9090)은 compose 내부 네트워크 전용(`deploy/docker-compose.yml`). Caddy는 `reverse_proxy app:9090`.
- Caddy 이미지 `caddy:2.11.9-alpine`(서버 실측 v2.11.9). Caddy 2.x는 `trusted_proxies`를 설정하지 않으면 클라이언트가 보낸 `X-Forwarded-For`·`-Proto`·`-Host`를 무시하고 자체 값으로 채운다. **단, 표준 `Forwarded` 헤더와 `X-Forwarded-Prefix`는 일반 헤더로 그대로 통과시킨다.** 이 저장소의 Caddyfile에는 `trusted_proxies`도 헤더 제거도 없다.
- Spring `ForwardedHeaderFilter`는 `Forwarded: for=...`를 `X-Forwarded-For`보다 **우선**한다. 따라서 지금 구조에서는 클라이언트가 `Forwarded`를 위조해 `getRemoteAddr()`를 바꿀 수 있다(Codex 1차 지적) → §2.3에서 Caddy가 제거한다.
- app 환경변수 `SERVER_FORWARD_HEADERS_STRATEGY: framework` → Spring `ForwardedHeaderFilter`(최우선 순서)가 `X-Forwarded-For`의 첫 값을 `request.getRemoteAddr()`로 바꿔 준다. 로컬 실행(프록시 없음)에서는 설정이 없어 접속 IP 그대로다.
- 로그인 처리: `POST /login`(사용자), `POST /admin/login`(관리자)은 Spring Security 폼 로그인, `POST /auth/demo-login`은 `DemoLoginController`. 셋 다 보안 필터 체인(`springSecurityFilterChain`, 순서 -100)을 거친다.
- 지표: Actuator + Micrometer Prometheus가 이미 있고 Grafana로 본다(`live-demo-monitoring.md`).

## 2. 설계

### 2.1 제한 대상과 기준값

| 그룹 | 대상 요청 | 기본 한도 (IP 하나당) |
|---|---|---|
| `demo` | `POST /auth/demo-login` | 1분 10회 |
| `login` | `POST /login`, `POST /admin/login` (두 경로가 한 카운터를 공유) | 1분 5회 |

- 메서드가 POST이고 경로가 정확히 일치할 때만 센다. GET(로그인 화면 보기)과 그 외 모든 요청은 대상이 아니다.
- 성공·실패를 구분하지 않고 **시도 횟수**를 센다(인증 결과를 알기 전, 컨트롤러·인증 처리보다 먼저 거르기 위해). 사람이 1분에 5번 넘게 로그인할 일은 거의 없다.
- `login` 그룹을 두 경로가 공유하는 이유: 사용자·관리자 화면을 번갈아 쓰면 한도가 두 배가 되므로.

### 2.2 카운터

- 고정 창(fixed window) 1분: 키 `그룹:IP`마다 (창 시작 시각, 횟수)를 `ConcurrentHashMap`에 둔다. 창이 지났으면 새 창으로 시작한다. 원자성은 `compute`로 보장한다.
- 창 경계에서 최대 2배까지 몰릴 수 있지만(59초에 5회 + 61초에 5회), 목적(무한 대입·세션 폭증 차단)에는 충분하다.
- 시간은 `java.time.Clock`을 주입받아 테스트에서 고정·이동할 수 있게 한다.
- 정리: 만료된 창 정리는 **1분에 최대 한 번**만 돈다(`AtomicLong` 마지막 정리 시각을 CAS로 선점한 요청 하나만 순회). 요청마다 맵 전체를 도는 일이 없게 한다.
- 크기 상한(soft cap) 100,000개: 맵이 상한 이상이면 **새 키는 기록하지 않고 통과**시킨다(fail-open). 이미 추적 중인 키의 제한은 유지되고, 전체를 비우지 않는다. 동시 요청 때문에 상한을 약간 넘을 수 있어 엄격한 상한이 아니라 soft cap으로 정의한다. 상한 도달은 1분에 한 번 WARN으로 남긴다.
- 앱 재시작 시 카운터는 초기화된다(1분 창이라 문제 없음). 서버가 1대라 공유 저장소는 쓰지 않는다.

### 2.3 필터 위치

- `config/LoginRateLimitFilter`(`OncePerRequestFilter`)를 `FilterRegistrationBean`으로 등록한다. 순서는 `ForwardedHeaderFilter`(최우선) **다음**, `springSecurityFilterChain`(-100) **앞**(-110). 그래서 IP는 실제 방문자 IP로 바뀐 뒤 읽고, 인증·CSRF 검사·세션 생성 전에 거른다.
- 등록은 별도 `@Configuration`(`LoginRateLimitConfig`)에서 한다. `@WebMvcTest` 슬라이스에는 자동으로 들어가지 않아 기존 로그인 흐름 테스트(같은 IP로 여러 번 로그인)가 한도에 걸리지 않는다. 필터 테스트는 이 설정을 직접 `@Import`한다.
- IP는 `request.getRemoteAddr()`만 쓴다. 필터가 `X-Forwarded-For`를 직접 해석하지 않는다(헤더 신뢰 판단은 Caddy와 `ForwardedHeaderFilter` 한 곳에서만).
- **신뢰 경계(Caddy)**: app으로 넘기는 `reverse_proxy`에 `header_up -Forwarded`, `header_up -X-Forwarded-Prefix`, `header_up -X-Forwarded-Port`, `header_up -X-Forwarded-Ssl`을 추가한다(Spring `ForwardedHeaderFilter`가 읽지만 Caddy가 덮어쓰지 않는 전달 헤더 전부). 그러면 app에 도착하는 전달 헤더는 Caddy가 직접 채운 `X-Forwarded-For/Proto/Host`뿐이다.
- 경로 판별은 `UrlPathHelper.getPathWithinApplication(request)`(요청 URI에서 context path를 뺀 경로, 세미콜론 매개변수 제거)로 한다. 전달 헤더의 prefix 처리는 context path와 URI를 함께 바꾸므로 이 값은 영향받지 않는다. (구현 중 변경: `getServletPath()`는 MockMvc에서 빈 값이라 테스트로 검증할 수 없어 교체)

### 2.4 거절 응답

- 상태 `429 Too Many Requests`, `Retry-After: <창 끝까지 남은 초, 올림, 최소 1>`.
- 본문: JSON 요청(Content-Type 또는 Accept에 `application/json`)이면 `{"success":false,"errorCode":"TOO_MANY_REQUESTS","message":"요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."}`, 그 외에는 같은 문구와 돌아갈 링크가 있는 짧은 HTML. 돌아갈 링크는 고정 값: 앱 내부 경로가 `/admin/login`이면 `/admin/login`, 그 외(`/login`, `/auth/demo-login`)는 `/login`.
- 거절된 요청은 다음 필터로 넘기지 않는다(인증·세션 생성 없음).

### 2.5 설정

`application.yml`:

```yaml
rate-limit:
  enabled: ${RATE_LIMIT_ENABLED:true}
  login-per-minute: ${RATE_LIMIT_LOGIN_PER_MINUTE:5}
  demo-login-per-minute: ${RATE_LIMIT_DEMO_LOGIN_PER_MINUTE:10}
```

- 기본값 켜짐(운영에서 빠뜨려도 보호되게). `enabled=false`면 필터를 등록하지 않는다.
- `@ConfigurationProperties` + `@Validated`, 두 한도는 `@Min(1)`. 0이나 음수면 기동 실패(단 `enabled=false`면 설정 클래스 전체가 빠지므로 한도 값도 검증하지 않는다).
- compose app 환경변수와 `.env.example`에는 넣지 않는다(기본값으로 충분, 바꿀 때만 `.env`에 추가). README 환경 변수 절에 세 값을 적는다.

### 2.6 지표·로그

- Micrometer 카운터 `login.rate.limit.rejected`(태그 `group=login|demo`) → Prometheus 노출명 `login_rate_limit_rejected_total`. `MeterRegistry`가 없으면(슬라이스 테스트 등) 지표 없이 동작. Grafana 패널 추가는 범위 밖, 지표만 노출.
- 거절 시 WARN 로그 한 줄: 그룹, IP, 창 안 횟수. 같은 키는 창마다 첫 거절만 기록하고, 다수 IP 공격에 대비해 **전체 WARN은 1분에 20줄까지**만 남긴다(넘은 건 지표로만 셈).

## 3. 위험과 판단

| 위험 | 판단 |
|---|---|
| 회사·학교처럼 여러 사람이 한 공인 IP를 쓰면 함께 한도를 쓴다 | 면접관 여럿이 1분 안에 데모 버튼을 10번 넘게 누를 가능성은 낮다. 걸려도 1분 뒤 풀린다 |
| 클라이언트가 전달 헤더를 위조해 한도를 우회 | `X-Forwarded-For/Proto/Host`는 Caddy가 덮어쓰고, `Forwarded`·`X-Forwarded-Prefix`·`-Port`·`-Ssl`은 Caddy가 제거(§2.3). 서버에서 전달 헤더 위조로 수동 확인(R1) |
| 분산(다수 IP) 공격 | IP별 제한으로는 막지 못한다. 이 설계는 단일 출처의 무한 반복만 막는다. 필요 시 후속으로 계정 단위 잠금·세션 상한 검토 |
| 비밀번호 대입이 느려질 뿐 완전히 막히진 않음 | 분당 5회면 하루 7,200회. 관리자 비밀번호가 무작위 강한 값이면 충분히 비현실적. admin01 비밀번호 재변경은 별도 필수 작업 |

## 4. 테스트

| ID | 내용 | 기대 |
|---|---|---|
| R1 | (수동, 서버) 전달 헤더 7종(`X-Forwarded-For`·`-Proto`·`-Host`·`-Prefix`·`-Port`·`-Ssl`, `Forwarded`)을 매번 다른 값으로 바꿔 가며 `POST /login` 6회 | 6번째 429(위조 헤더가 방문자 IP를 바꾸지 못함). 앱 쪽 로그인 리다이렉트 Location이 위조한 Host·Proto·Port·Prefix를 따르지 않음 |
| T1 | 같은 IP `POST /login` 5회 후 6회째 | 1~5회는 기존 동작(리다이렉트), 6회째 429 + `Retry-After` |
| T2 | `/login` 3회 + `/admin/login` 3회 | 6번째 429(그룹 공유) |
| T3 | `/auth/demo-login` 10회 후 11회째 | 11회째 429, `DemoLoginController` 미호출 |
| T4 | 다른 IP(`remoteAddr` 변경) | 각자 별도 한도 |
| T5 | 시계를 60초 이동 | 한도 초기화 |
| T6 | GET `/login`·`/admin/login` 다수, 다른 POST 경로 | 제한 없음 |
| T7 | JSON/HTML 응답 형식, 돌아갈 링크 | §2.4대로 |
| T8 | `rate-limit.enabled=false` | 필터 미등록, 제한 없음 |
| T9 | 정리: 창 만료 후 1분 주기에 한 번만 정리, 같은 주기 안 두 번째 요청은 순회 안 함 | 정리 횟수 1회 |
| T9b | soft cap: 상한 이상이면 새 키는 통과·미기록, 기존 키 제한은 유지 | 기존 키 429 유지 |
| T11 | 전달 헤더 위조 방어 | 앱은 전달 헤더를 직접 해석하지 않으므로(Caddy 제거 전제), Caddyfile app 프록시 블록에 `header_up` 제거 4줄이 있는지 정적 확인. 실제 위조 차단은 R1 |
| T12 | 필터 순서 | 등록 순서 값 -110 확인, CSRF 토큰 없는 초과 요청이 403이 아니라 429이고 세션을 만들지 않음(보안 필터보다 먼저 실행) |
| T13 | `@Min(1)` 위반 설정 | 컨텍스트 기동 실패 |
| T14 | 거절 지표·로그 | 지표 +1, 같은 키 창 안 두 번째 거절은 로그 없음 |
| T15 | `Retry-After` | 올림·최소 1초 |
| T16 | 경로 변형 `/login;jsessionid=x`, `/login/`, `/LOGIN`, `/%6Cogin` | `;jsessionid`는 같은 카운터로 세고, 나머지는 Spring Security 처리 URL과도 일치하지 않아 로그인 처리가 일어나지 않음(우회 아님) |
| T17 | soft cap 동시성 | 여러 스레드가 동시에 새 키를 넣어도 예외 없이 끝나고, 상한 근처에서 멈춤 |
| T10 | 기존 전체 테스트 | 회귀 없음(`./gradlew check`) |

## 5. 운영 확인 (배포 후)

1. R1 수동 확인.
2. 데모 버튼·정상 로그인이 그대로 되는지 브라우저 확인.
3. `/actuator/prometheus`(관리 포트, 서버 내부)에서 `login_rate_limit_rejected_total` 노출 확인.

## Version History

| Version | Date | Changes | Author |
|---|---|---|---|
| 0.4 | 2026-12-16 | 구현 반영: 경로 판별을 `UrlPathHelper.getPathWithinApplication`으로 변경(MockMvc에서 `getServletPath()`가 비어 검증 불가), Codex 구현 검토 반영(T11·T12 실제 테스트 기준으로 정리, T16 경로 변형·T17 soft cap 동시성 추가, `enabled=false` 시 검증 생략 명시) | Claude |
| 0.3 | 2026-12-16 | Codex 2차 교차검증 반영: Caddy에서 `X-Forwarded-Port`·`X-Forwarded-Ssl`도 제거, R1·T11 보강 | Claude |
| 0.2 | 2026-12-16 | Codex 1차 교차검증 반영: Caddy에서 `Forwarded`·`X-Forwarded-Prefix` 제거, servletPath 기준 경로 판별, 정리 1분 1회·soft cap(새 키 통과, 전체 비움 제거), `@Min(1)`, Retry-After 올림, 고정 돌아갈 링크, 지표 이름, 전역 로그 상한, 테스트 T9b·T11~T15 추가 | Claude |
| 0.1 | 2026-12-16 | 최초 작성 (사용자 결정: 앱 내부 IP별 제한, 1분 10회/5회) | Claude |
