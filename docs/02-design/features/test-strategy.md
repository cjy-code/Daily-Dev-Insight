# 테스트 전략 및 커버리지 측정 설계

> 작성일: 2026-12-09
> 상태: Design → Do

## 1. 목표

- 계층마다 맞는 방식으로 테스트하고, 정상 케이스뿐 아니라 경계값·예외·실패 케이스까지 검증한다.
- 외부 시스템(OpenAI, RSS 사이트, Oracle, Redis) 없이 `./gradlew test` 하나로 모든 테스트가 돈다. (예외: `OPENAI_API_KEY` 환경 변수가 있으면 "키 없음" 테스트 1개는 재현할 수 없어 건너뛴다.)
- JaCoCo로 커버리지를 측정하고 CI에서 PR마다 리포트를 남긴다.
- 커버리지 목표: Service 계층 라인 80% 이상, 전체 라인 70% 이상.
  숫자를 맞추려고 의미 없는 테스트를 늘리지 않는다. 못 채운 부분은 이유를 기록한다.

## 2. 측정 시작 시점 (2026-12-09)

| 구분 | 라인 커버리지 |
|---|---|
| 전체 | 38.1% |
| Service | 34.1% |
| Controller | 68.8% |

테스트가 하나도 없던 클래스: OpenAI LLM·이미지 클라이언트, 크롤링·생성 스케줄 서비스,
크롤링 조건 프리셋, 프롬프트 템플릿, 사용자·마이페이지 서비스, Repository 전체.

## 3. 계층별 테스트 방식

| 계층 | 방식 | 비고 |
|---|---|---|
| 도메인/순수 로직 | JUnit 5 + AssertJ 단위 테스트 | 스케줄 실행 판단, CSV 파싱 등 |
| Service | Mockito(`@ExtendWith(MockitoExtension.class)`)로 Repository·클라이언트를 모킹 | 예외 메시지와 저장 인자(`ArgumentCaptor`)까지 확인 |
| Controller | `@WebMvcTest` + MockMvc + `@MockBean` | 정상 응답, 입력 검증 실패, 서비스 예외 응답, 인증·권한 |
| Repository | `@DataJpaTest` + H2 (`@RepositoryTest` 메타 애너테이션, `ddl-auto=create-drop`) | 직접 작성한 `@Query` 전부 + 정렬·필터가 들어간 파생 쿼리 |
| 외부 연동 | OkHttp `MockWebServer` | 정상, 타임아웃, 잘못된 형식, 빈 응답, HTTP 오류 코드 |
| 통합 | `@SpringBootTest`(H2 + `@Primary` 메모리 `CacheManager` + Mock LLM). 운영 `RedisCacheConfig`가 `cacheManager` 빈을 직접 만들어 `spring.cache.type=simple`만으로는 대체되지 않으므로 테스트 설정에서 `@Primary` 빈으로 덮는다 | 꼭 필요한 흐름 1~2개만 |

공통 규칙(새로 작성하는 테스트): `@DisplayName`(한글), given/when/then 주석, 반복되는 테스트 데이터는 `fixture` 패키지로 분리. 기존 테스트에는 `@DisplayName`만 추가한다 (§8 참고).

## 4. 테스트하기 쉽도록 바꾼 운영 코드 (사용자 승인 2026-12-09)

| 대상 | 변경 | 이유 |
|---|---|---|
| `OpenAiLlmGenerationClient`, `OpenAiImageGenerationClient` | `RestTemplate`에 연결·읽기 타임아웃 설정 추가 (`openai.connect-timeout`, `openai.read-timeout`) | 타임아웃이 없어서 OpenAI가 응답하지 않으면 스레드가 계속 멈춰 있을 수 있었다. 타임아웃 테스트도 할 수 없었다 |
| `RssNewsCrawlerClient` | SSRF URL 검증을 `CrawlUrlValidator` 컴포넌트로 분리해 생성자로 주입 | 운영 동작은 그대로다. 테스트에서만 루프백을 허용하는 검증기를 넣어 MockWebServer로 수집 전체 흐름을 검증한다 |
| `OpenAiRestTemplates`(신규) | 기본 `SimpleClientHttpRequestFactory`(HttpURLConnection) 대신 JDK `HttpClient` 기반 `JdkClientHttpRequestFactory` 사용 (추가 승인) | HttpURLConnection은 401 응답 본문을 읽지 못해 `invalid_api_key` 같은 오류 코드 대신 `http_401`만 남았다. MockWebServer 테스트로 발견 |
| `TechNewsCrawlingService`, `CrawlScheduleService`, `CrawlConditionPresetService` | 키워드별 AND/OR 연산자 정규화를 `CrawlKeywordOperators.normalizeTokens`로 바꿈 (중복 제거 안 함) (추가 승인) | **테스트로 발견한 버그.** 키워드용 정규화(`distinct`)를 연산자에도 써서 `A AND B AND C`가 `A OR B OR C`로 필터링됐다 |

## 5. 커버리지 측정 설정

- Gradle `jacoco` 플러그인. `test`가 끝나면 `jacocoTestReport`가 이어서 실행된다 (HTML/XML/CSV).
- 측정 제외: `DailyDevInsightApplication`, `config/**`, `dto/**`, `admin/service/*Data`(값 객체),
  Lombok 생성 코드(`lombok.config`의 `lombok.addLombokGeneratedAnnotation = true`).
- 리포트 위치: `backend/build/reports/jacoco/test/html/index.html`
- 기준 검증 (`./gradlew check`에 연결, 미달 시 빌드 실패):
  - `jacocoTestCoverageVerification`: 전체 라인 70% 이상
  - `jacocoServiceCoverageVerification`: `service` + `admin.service` 묶음 라인 80% 이상 (JaCoCo PACKAGE 규칙은 패키지별로 따로 판정하므로 별도 태스크로 묶어서 측정)
- 계층별 표 출력: `sh scripts/coverage-summary.sh`

## 6. CI

- `.github/workflows/ci.yml`: `main`·`develop` 브랜치로의 push와 PR마다 `./gradlew build` 실행 → JaCoCo HTML 리포트를 artifact로 업로드하고 PR Job Summary에 커버리지 표시.
- main에 push되면 `cicirello/jacoco-badge-generator`가 `.github/badges/*.svg`를 만들어 커밋한다 (README 배지).

## 7. 범위 밖

- 템플릿(Thymeleaf) 렌더링 결과와 JS 동작 (E2E 테스트 없음)
- Oracle 전용 SQL (`OracleSchemaMigrationRunner`): H2로는 검증할 수 없어 측정에서 제외
- `NewsThumbnailStorageService`에 SSRF 검증이 없는 문제는 보안 이슈로 따로 기록하고, 이번 작업에서는 고치지 않는다

## 8. 결과 (2026-12-09)

| 구분 | 시작 | 결과 |
|---|---|---|
| 테스트 수 | 115 | 440 (로컬에서 1개 skip: `OPENAI_API_KEY` 환경 변수가 있으면 "키 없음" 테스트를 건너뜀) |
| 전체 라인 | 38.1% | 82.4% |
| Service 라인 | 34.1% | 81.1% (`service` 98.6%, `admin.service` 77.6%) |
| Controller 라인 | 68.8% | 95.1% |

- Repository는 인터페이스라 JaCoCo 측정 대상이 없다. `@DataJpaTest` 26개로 직접 검증.
- 남은 Service 미커버 구간: `DailyKnowledgeGenerationService`(미리보기 이미지 재생성 `refreshPreviewImage`, 실패 이력 `saveFailureHistory`), `AdminManagementService`(`getAdminStats` 등 통계 집계, 테크 뉴스 수정·썸네일 교체). 다음 보강 대상.
- 기존 테스트에는 로직을 바꾸지 않고 `@DisplayName`만 추가했다. 사용자가 작업 중이던 `DailyKnowledgeServiceTest`, `InsightCacheInvalidationRiskTest`는 손대지 않았다.
