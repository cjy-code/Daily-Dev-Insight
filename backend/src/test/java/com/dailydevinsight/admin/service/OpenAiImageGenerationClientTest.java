package com.dailydevinsight.admin.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.dailydevinsight.fixture.OpenAiFixtures.error;
import static com.dailydevinsight.fixture.OpenAiFixtures.imageB64;
import static com.dailydevinsight.fixture.OpenAiFixtures.imageUrl;
import static com.dailydevinsight.fixture.OpenAiFixtures.toJson;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * OpenAI 이미지 API는 MockWebServer로 흉내 내고, 생성된 파일은 JUnit 임시 디렉터리에 저장합니다.
 * 이 클라이언트는 실패해도 예외 대신 빈 문자열을 반환해 콘텐츠 생성 흐름을 끊지 않는 것이 계약입니다.
 */
class OpenAiImageGenerationClientTest {

    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 9);
    private static final byte[] PNG_BYTES = "fake-png-bytes".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path uploadRoot;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MockWebServer server;
    private OpenAiImageGenerationClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        client = createClient("sk-test-key");
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Nested
    @DisplayName("정상 응답")
    class Success {

        @Test
        @DisplayName("base64 이미지 응답을 uploads/knowledge/{yyyyMMdd}/ 아래 PNG로 저장하고 공개 경로를 반환한다")
        void savesBase64Image() throws IOException {
            // given
            enqueueJson(imageB64(Base64.getEncoder().encodeToString(PNG_BYTES)));

            // when
            String publicPath = client.generateAndStoreImage("썸네일 프롬프트", TARGET_DATE, "high", null);

            // then
            assertThat(publicPath).matches("/uploads/knowledge/20261209/[0-9a-f\\-]{36}\\.png");
            Path savedFile = uploadRoot.resolve(publicPath.substring("/uploads/".length()));
            assertThat(Files.readAllBytes(savedFile)).isEqualTo(PNG_BYTES);
        }

        @Test
        @DisplayName("URL 이미지 응답이면 해당 URL에서 이미지를 내려받아 저장한다")
        void downloadsImageFromUrl() throws IOException {
            // given
            enqueueJson(imageUrl(server.url("/generated/image.png").toString()));
            server.enqueue(new MockResponse().setBody(new Buffer().write(PNG_BYTES)));

            // when
            String publicPath = client.generateAndStoreImage("프롬프트", TARGET_DATE, "medium", null);

            // then
            assertThat(publicPath).startsWith("/uploads/knowledge/20261209/");
            Path savedFile = uploadRoot.resolve(publicPath.substring("/uploads/".length()));
            assertThat(Files.readAllBytes(savedFile)).isEqualTo(PNG_BYTES);
        }

        @ParameterizedTest(name = "[{index}] 입력 \"{0}\" → {1}")
        @CsvSource(value = {"HIGH, high", " low , low", "medium, medium", "ultra, medium", "NULL, medium"},
                nullValues = "NULL")
        @DisplayName("품질 값은 low/medium/high로 정규화해서 요청한다")
        void normalizesQuality(String inputQuality, String expectedQuality) throws Exception {
            // given
            enqueueJson(imageB64(Base64.getEncoder().encodeToString(PNG_BYTES)));

            // when
            client.generateAndStoreImage("프롬프트", TARGET_DATE, inputQuality, null);

            // then
            RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
            assertThat(request.getPath()).isEqualTo("/v1/images/generations");
            assertThat(request.getHeader("Authorization")).isEqualTo("Bearer sk-test-key");
            JsonNode body = objectMapper.readTree(request.getBody().readUtf8());
            assertThat(body.path("model").asText()).isEqualTo("gpt-image-test");
            assertThat(body.path("size").asText()).isEqualTo("1024x1024");
            assertThat(body.path("quality").asText()).isEqualTo(expectedQuality);
        }
    }

    @Nested
    @DisplayName("요청하지 않는 경우")
    class Skipped {

        @Test
        @DisplayName("API Key가 없으면 호출하지 않고 빈 문자열을 반환한다")
        void returnsEmptyWithoutApiKey() {
            // given
            OpenAiImageGenerationClient clientWithoutKey = createClient(" ");

            // when
            String publicPath = clientWithoutKey.generateAndStoreImage("프롬프트", TARGET_DATE, "high", null);

            // then
            assertThat(publicPath).isEmpty();
            assertThat(server.getRequestCount()).isZero();
        }

        @Test
        @DisplayName("프롬프트가 비었거나 기준일이 없으면 호출하지 않는다")
        void returnsEmptyForInvalidInput() {
            // when & then
            assertThat(client.generateAndStoreImage("  ", TARGET_DATE, "high", null)).isEmpty();
            assertThat(client.generateAndStoreImage(null, TARGET_DATE, "high", null)).isEmpty();
            assertThat(client.generateAndStoreImage("프롬프트", null, "high", null)).isEmpty();
            assertThat(server.getRequestCount()).isZero();
        }
    }

    @Nested
    @DisplayName("실패해도 빈 문자열을 반환한다")
    class Failure {

        @Test
        @DisplayName("data 배열이 비어 있는 응답")
        void emptyData() {
            // given
            enqueueJson(toJson(Map.of("data", List.of())));

            // when & then
            assertThat(client.generateAndStoreImage("프롬프트", TARGET_DATE, "high", null)).isEmpty();
        }

        @Test
        @DisplayName("b64_json과 url이 모두 없는 응답")
        void noImagePayload() {
            // given
            enqueueJson(toJson(Map.of("data", List.of(Map.of("revised_prompt", "x")))));

            // when & then
            assertThat(client.generateAndStoreImage("프롬프트", TARGET_DATE, "high", null)).isEmpty();
        }

        @Test
        @DisplayName("JSON이 아닌 응답")
        void malformedJson() {
            // given
            enqueueJson("not-json");

            // when & then
            assertThat(client.generateAndStoreImage("프롬프트", TARGET_DATE, "high", null)).isEmpty();
        }

        @Test
        @DisplayName("HTTP 오류 응답(400 content_policy_violation)")
        void httpError() {
            // given
            server.enqueue(new MockResponse().setResponseCode(400)
                    .setHeader("Content-Type", "application/json")
                    .setBody(error("content_policy_violation", "invalid_request_error", "blocked")));

            // when & then
            assertThat(client.generateAndStoreImage("프롬프트", TARGET_DATE, "high", null)).isEmpty();
        }

        @Test
        @DisplayName("읽기 타임아웃")
        void timeout() {
            // given
            server.enqueue(new MockResponse().setBody(imageB64("AAAA")).setHeadersDelay(2, TimeUnit.SECONDS));

            // when & then
            assertThat(client.generateAndStoreImage("프롬프트", TARGET_DATE, "high", null)).isEmpty();
        }
    }

    private OpenAiImageGenerationClient createClient(String apiKey) {
        String baseUrl = server.url("/").toString().replaceAll("/$", "");
        return new OpenAiImageGenerationClient(objectMapper, apiKey, baseUrl, "gpt-image-test",
                uploadRoot.toString(), Duration.ofSeconds(1), Duration.ofMillis(500));
    }

    private void enqueueJson(String body) {
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/json").setBody(body));
    }
}
