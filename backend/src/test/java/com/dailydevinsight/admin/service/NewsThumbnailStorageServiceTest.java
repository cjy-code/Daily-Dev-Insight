package com.dailydevinsight.admin.service;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okio.Buffer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 뉴스 대표 이미지 다운로드를 MockWebServer로 검증합니다. 실패해도 null을 반환해 뉴스 저장은 계속되는 것이 계약입니다.
 */
class NewsThumbnailStorageServiceTest {

    private static final LocalDate NEWS_DATE = LocalDate.of(2026, 12, 9);
    private static final byte[] IMAGE_BYTES = "image-bytes".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path uploadRoot;

    private MockWebServer server;
    private NewsThumbnailStorageService service;

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
        service = new NewsThumbnailStorageService("DailyDevInsightTestBot/1.0", uploadRoot.toString());
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Test
    @DisplayName("이미지를 uploads/news/{yyyyMMdd}/ 아래에 저장하고 공개 경로를 반환한다")
    void storesImage() throws Exception {
        // given
        server.enqueue(imageResponse("image/png"));

        // when
        String publicPath = service.downloadAndStoreThumbnail(server.url("/thumb").toString(), NEWS_DATE);

        // then
        assertThat(publicPath).startsWith("/uploads/news/20261209/").endsWith(".png");
        assertThat(Files.readAllBytes(uploadRoot.resolve(publicPath.substring("/uploads/".length()))))
                .isEqualTo(IMAGE_BYTES);
        assertThat(server.takeRequest().getHeader("User-Agent")).isEqualTo("DailyDevInsightTestBot/1.0");
    }

    @ParameterizedTest(name = "[{index}] path={0}, Content-Type={1} → {2}")
    @CsvSource(value = {
            "/a.jpg, image/webp, .webp",
            "/a.png, image/gif, .gif",
            "/a.png, image/jpeg; charset=binary, .jpg",
            "/a.webp, NULL, .webp",
            "/a.GIF, text/plain, .gif",
            "/no-extension, NULL, .jpg"
    }, nullValues = "NULL")
    @DisplayName("확장자는 Content-Type을 우선하고, 없으면 URL 확장자, 그래도 없으면 .jpg로 정한다")
    void resolvesExtension(String path, String contentType, String expectedExtension) {
        // given
        server.enqueue(imageResponse(contentType));

        // when
        String publicPath = service.downloadAndStoreThumbnail(server.url(path).toString(), NEWS_DATE);

        // then
        assertThat(publicPath).endsWith(expectedExtension);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("이미지 URL이 비어 있으면 요청하지 않고 null을 반환한다")
    void returnsNullForBlankUrl(String blankUrl) {
        // when & then
        assertThat(service.downloadAndStoreThumbnail(blankUrl, NEWS_DATE)).isNull();
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    @DisplayName("이미지 서버가 404를 응답하면 null을 반환한다")
    void returnsNullOnHttpError() {
        // given
        server.enqueue(new MockResponse().setResponseCode(404));

        // when & then
        assertThat(service.downloadAndStoreThumbnail(server.url("/missing.png").toString(), NEWS_DATE)).isNull();
    }

    @Test
    @DisplayName("이미지가 5MB를 넘으면 다운로드를 중단하고 null을 반환한다")
    void returnsNullWhenTooLarge() {
        // given
        byte[] oversized = new byte[5 * 1024 * 1024 + 1];
        server.enqueue(new MockResponse().setHeader("Content-Type", "image/png").setBody(new Buffer().write(oversized)));

        // when & then
        assertThat(service.downloadAndStoreThumbnail(server.url("/huge.png").toString(), NEWS_DATE)).isNull();
    }

    @Test
    @DisplayName("URL 형식이 잘못되면 null을 반환한다")
    void returnsNullForMalformedUrl() {
        // when & then
        assertThat(service.downloadAndStoreThumbnail("not a url", NEWS_DATE)).isNull();
    }

    private static MockResponse imageResponse(String contentType) {
        MockResponse response = new MockResponse().setBody(new Buffer().write(IMAGE_BYTES));
        if (contentType != null) {
            response.setHeader("Content-Type", contentType);
        }
        return response;
    }
}
