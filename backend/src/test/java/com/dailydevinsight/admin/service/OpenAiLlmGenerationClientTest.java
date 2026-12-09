package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.GeneratedDailyTrendResult;
import com.dailydevinsight.admin.dto.GeneratedKnowledgeResult;
import com.dailydevinsight.admin.dto.GeneratedWeeklyInsightResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.dailydevinsight.fixture.OpenAiFixtures.chatCompletion;
import static com.dailydevinsight.fixture.OpenAiFixtures.chatCompletionWithJson;
import static com.dailydevinsight.fixture.OpenAiFixtures.emptyChoices;
import static com.dailydevinsight.fixture.OpenAiFixtures.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * OpenAI API를 실제로 호출하지 않고 MockWebServer가 Chat Completions 응답을 흉내 냅니다.
 */
class OpenAiLlmGenerationClientTest {

    private static final String API_KEY = "sk-test-key";
    private static final String MODEL = "gpt-test-model";
    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 9);
    private static final Duration SHORT_READ_TIMEOUT = Duration.ofMillis(500);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockWebServer server;
    private OpenAiLlmGenerationClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        client = createClient(API_KEY);
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Nested
    @DisplayName("정상 응답")
    class Success {

        @Test
        @DisplayName("일일 지식 생성: 응답 JSON의 title/summary/detail을 앞뒤 공백 없이 반환한다")
        void generateKnowledge_parsesResult() {
            // given
            enqueueJson(chatCompletionWithJson(Map.of(
                    "title", "  JPA N+1 문제  ",
                    "summary", "fetch join으로 해결한다",
                    "detail", "## 원인\n- 지연 로딩"
            )));

            // when
            GeneratedKnowledgeResult result = client.generateKnowledge("프롬프트", TARGET_DATE, "Backend", "친절", "중급");

            // then
            assertThat(result.getTitle()).isEqualTo("JPA N+1 문제");
            assertThat(result.getSummary()).isEqualTo("fetch join으로 해결한다");
            assertThat(result.getDetail()).isEqualTo("## 원인\n- 지연 로딩");
        }

        @Test
        @DisplayName("일일 지식 생성: Bearer 인증 헤더, 모델명, 생성 조건을 담아 Chat Completions API를 호출한다")
        void generateKnowledge_sendsExpectedRequest() throws Exception {
            // given
            enqueueJson(chatCompletionWithJson(Map.of("title", "t", "summary", "s", "detail", "d")));

            // when
            client.generateKnowledge("사용자 프롬프트 본문", TARGET_DATE, "Backend", "친절", "중급");

            // then
            RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
            assertThat(request.getMethod()).isEqualTo("POST");
            assertThat(request.getPath()).isEqualTo("/v1/chat/completions");
            assertThat(request.getHeader("Authorization")).isEqualTo("Bearer " + API_KEY);

            JsonNode body = objectMapper.readTree(request.getBody().readUtf8());
            assertThat(body.path("model").asText()).isEqualTo(MODEL);
            assertThat(body.path("messages")).hasSize(2);
            assertThat(body.path("messages").path(1).path("content").asText())
                    .contains("사용자 프롬프트 본문", "2026-12-09", "Backend", "친절", "중급");
        }

        @Test
        @DisplayName("주간 인사이트 생성: summary/trendAnalysis/developerView를 반환한다")
        void generateWeeklyInsight_parsesResult() {
            // given
            enqueueJson(chatCompletionWithJson(Map.of(
                    "summary", "요약",
                    "trendAnalysis", "트렌드",
                    "developerView", "개발자 관점"
            )));

            // when
            GeneratedWeeklyInsightResult result = client.generateWeeklyInsight(
                    "뉴스 목록", TARGET_DATE.minusDays(6), TARGET_DATE);

            // then
            assertThat(result.getSummary()).isEqualTo("요약");
            assertThat(result.getTrendAnalysis()).isEqualTo("트렌드");
            assertThat(result.getDeveloperView()).isEqualTo("개발자 관점");
        }

        @Test
        @DisplayName("일간 트렌드 생성: 키워드의 쉼표·공백·중복을 정리하고 최대 5개까지만 반환한다")
        void generateDailyTrend_normalizesKeywords() {
            // given
            enqueueJson(chatCompletionWithJson(Map.of(
                    "keywords", List.of(" Spring, Boot ", "Java", "Java", "", "Kafka", "Redis", "Docker", "K8s"),
                    "summary", "오늘의 트렌드"
            )));

            // when
            GeneratedDailyTrendResult result = client.generateDailyTrend("뉴스 목록", TARGET_DATE);

            // then
            assertThat(result.getKeywords()).containsExactly("Spring Boot", "Java", "Kafka", "Redis", "Docker");
            assertThat(result.getSummary()).isEqualTo("오늘의 트렌드");
        }
    }

    @Nested
    @DisplayName("잘못된 형식·빈 응답")
    class InvalidResponse {

        @Test
        @DisplayName("choices가 비어 있으면 empty_response 예외가 발생한다")
        void emptyChoices_throwsEmptyResponse() {
            // given
            enqueueJson(emptyChoices());

            // when & then
            assertLlmError(() -> client.generateKnowledge("p", TARGET_DATE, "c", "t", "d"), "empty_response", 200);
        }

        @Test
        @DisplayName("message.content가 공백이면 empty_response 예외가 발생한다")
        void blankContent_throwsEmptyResponse() {
            // given
            enqueueJson(chatCompletion("   "));

            // when & then
            assertLlmError(() -> client.generateWeeklyInsight("p", TARGET_DATE, TARGET_DATE), "empty_response", 200);
        }

        @Test
        @DisplayName("모델 출력이 JSON이 아니면 invalid_response_format 예외가 발생한다")
        void nonJsonContent_throwsInvalidFormat() {
            // given
            enqueueJson(chatCompletion("죄송하지만 JSON으로 답할 수 없습니다."));

            // when & then
            assertLlmError(() -> client.generateKnowledge("p", TARGET_DATE, "c", "t", "d"),
                    "invalid_response_format", 200);
        }

        @Test
        @DisplayName("응답 본문 자체가 JSON이 아니면 invalid_response_format 예외가 발생한다")
        void nonJsonBody_throwsInvalidFormat() {
            // given
            server.enqueue(new MockResponse().setHeader("Content-Type", "text/html").setBody("<html>gateway</html>"));

            // when & then
            assertLlmError(() -> client.generateDailyTrend("p", TARGET_DATE), "invalid_response_format", 200);
        }

        @Test
        @DisplayName("필수 필드가 빠져 있으면 missing_required_field 예외가 발생한다")
        void missingRequiredField_throwsMissingField() {
            // given: detail 누락
            enqueueJson(chatCompletionWithJson(Map.of("title", "제목", "summary", "요약")));

            // when & then
            assertThatThrownBy(() -> client.generateKnowledge("p", TARGET_DATE, "c", "t", "d"))
                    .isInstanceOfSatisfying(LlmClientException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo("missing_required_field");
                        assertThat(exception.getMessage()).contains("detail");
                    });
        }

        @Test
        @DisplayName("일간 트렌드의 유효 키워드가 3개 미만이면 invalid_daily_trend_keywords 예외가 발생한다")
        void insufficientKeywords_throwsInvalidKeywords() {
            // given: 중복과 빈 값을 빼면 2개
            enqueueJson(chatCompletionWithJson(Map.of(
                    "keywords", List.of("Java", "Java", " ", "Spring"),
                    "summary", "요약"
            )));

            // when & then
            assertLlmError(() -> client.generateDailyTrend("p", TARGET_DATE), "invalid_daily_trend_keywords", 200);
        }
    }

    @Nested
    @DisplayName("HTTP 오류·네트워크 장애")
    class Failure {

        @ParameterizedTest(name = "[{index}] HTTP {0} / {1} → {2}")
        @CsvSource({
                "401, invalid_api_key, OpenAI API Key가 유효하지 않습니다. 키 값을 다시 확인해주세요.",
                "429, rate_limit_exceeded, 요청이 너무 많습니다. 잠시 후 다시 시도해주세요.",
                "429, insufficient_quota, OpenAI 사용량 한도(Quota)가 부족합니다. 결제/한도 설정을 확인해주세요.",
                "404, model_not_found, 설정된 OpenAI 모델을 찾을 수 없습니다. 모델명을 확인해주세요.",
                "400, context_length_exceeded, 입력 길이가 모델 한도를 초과했습니다. 프롬프트를 줄여주세요."
        })
        @DisplayName("OpenAI 오류 코드를 관리자 화면용 메시지로 변환한다")
        void httpError_mapsKnownErrorCode(int status, String code, String expectedUserMessage) {
            // given
            server.enqueue(jsonResponse(error(code, "invalid_request_error", "원본 메시지")).setResponseCode(status));

            // when & then
            assertThatThrownBy(() -> client.generateKnowledge("p", TARGET_DATE, "c", "t", "d"))
                    .isInstanceOfSatisfying(LlmClientException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo(code);
                        assertThat(exception.getHttpStatus()).isEqualTo(status);
                        assertThat(exception.getUserMessage()).isEqualTo(expectedUserMessage);
                    });
        }

        @Test
        @DisplayName("오류 코드가 없으면 error.type을 코드로 쓰고 원본 메시지를 그대로 보여준다")
        void httpError_fallsBackToErrorType() {
            // given
            server.enqueue(jsonResponse(error("", "server_error", "The server had an error")).setResponseCode(500));

            // when & then
            assertThatThrownBy(() -> client.generateWeeklyInsight("p", TARGET_DATE, TARGET_DATE))
                    .isInstanceOfSatisfying(LlmClientException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo("server_error");
                        assertThat(exception.getUserMessage()).isEqualTo("The server had an error");
                    });
        }

        @Test
        @DisplayName("오류 응답 본문이 JSON이 아니면 http_{상태코드}를 코드로 쓴다")
        void httpError_withNonJsonBody() {
            // given
            server.enqueue(new MockResponse().setResponseCode(502).setBody("Bad Gateway"));

            // when & then
            assertThatThrownBy(() -> client.generateDailyTrend("p", TARGET_DATE))
                    .isInstanceOfSatisfying(LlmClientException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo("http_502");
                        assertThat(exception.getHttpStatus()).isEqualTo(502);
                        assertThat(exception.getUserMessage()).isEqualTo("OpenAI 호출에 실패했습니다.");
                    });
        }

        @Test
        @DisplayName("응답이 읽기 타임아웃보다 늦으면 network_error 예외가 발생한다")
        void slowResponse_throwsNetworkError() {
            // given: 읽기 타임아웃(500ms)보다 긴 2초 뒤에 응답
            server.enqueue(jsonResponse(chatCompletionWithJson(Map.of("title", "t", "summary", "s", "detail", "d")))
                    .setHeadersDelay(2, TimeUnit.SECONDS));

            // when & then
            assertLlmError(() -> client.generateKnowledge("p", TARGET_DATE, "c", "t", "d"), "network_error", 0);
        }

        @Test
        @DisplayName("서버에 연결할 수 없으면 network_error 예외가 발생한다 (주간/일간 생성 공통)")
        void connectionRefused_throwsNetworkError() throws IOException {
            // given
            server.shutdown();

            // when & then
            assertLlmError(() -> client.generateWeeklyInsight("p", TARGET_DATE, TARGET_DATE), "network_error", 0);
            assertLlmError(() -> client.generateDailyTrend("p", TARGET_DATE), "network_error", 0);
        }

        @Test
        @DisplayName("API Key가 설정되지 않았으면 호출하지 않고 missing_api_key 예외가 발생한다")
        void missingApiKey_throwsBeforeRequest() {
            // given: 로컬 환경변수에 키가 있으면 이 케이스를 재현할 수 없으므로 건너뛴다
            assumeTrue(isBlank(System.getenv("OPENAI_API_KEY")) && isBlank(System.getProperty("OPENAI_API_KEY")));
            OpenAiLlmGenerationClient clientWithoutKey = createClient("");

            // when & then
            assertLlmError(() -> clientWithoutKey.generateKnowledge("p", TARGET_DATE, "c", "t", "d"),
                    "missing_api_key", 0);
            assertThat(server.getRequestCount()).isZero();
        }
    }

    @Test
    @DisplayName("타임아웃이 0 이하이면 클라이언트 생성 시점에 거부한다")
    void constructor_rejectsNonPositiveTimeout() {
        // when & then
        assertThatThrownBy(() -> new OpenAiLlmGenerationClient(
                objectMapper, API_KEY, MODEL, "http://localhost", Duration.ZERO, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private OpenAiLlmGenerationClient createClient(String apiKey) {
        String baseUrl = server.url("/").toString().replaceAll("/$", "");
        return new OpenAiLlmGenerationClient(objectMapper, apiKey, MODEL, baseUrl,
                Duration.ofSeconds(1), SHORT_READ_TIMEOUT);
    }

    private void enqueueJson(String body) {
        server.enqueue(jsonResponse(body));
    }

    private static MockResponse jsonResponse(String body) {
        return new MockResponse().setHeader("Content-Type", "application/json").setBody(body);
    }

    private static void assertLlmError(Runnable call, String expectedCode, int expectedStatus) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(LlmClientException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(expectedCode);
                    assertThat(exception.getHttpStatus()).isEqualTo(expectedStatus);
                    assertThat(exception.getProvider()).isEqualTo("OPENAI");
                });
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
