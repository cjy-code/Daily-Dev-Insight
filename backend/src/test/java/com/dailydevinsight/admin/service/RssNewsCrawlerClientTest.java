package com.dailydevinsight.admin.service;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static com.dailydevinsight.fixture.RssFixtures.articleHtml;
import static com.dailydevinsight.fixture.RssFixtures.item;
import static com.dailydevinsight.fixture.RssFixtures.itemWithMediaImage;
import static com.dailydevinsight.fixture.RssFixtures.rss;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 실제 네트워크 대신 MockWebServer(127.0.0.1)로 RSS 피드와 기사 상세 페이지를 흉내 냅니다.
 * 운영용 SSRF 검증기는 루프백을 차단하므로, 테스트에서는 루프백만 허용하는 검증기를 주입합니다.
 */
class RssNewsCrawlerClientTest {

    private static final String USER_AGENT = "DailyDevInsightTestBot/1.0";
    private static final int CONNECT_TIMEOUT_SECONDS = 1;
    private static final int READ_TIMEOUT_SECONDS = 1;
    private static final int NO_RETRY = 0;

    private MockWebServer server;
    private RssNewsCrawlerClient client;
    private final Map<String, MockResponse> responsesByPath = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() throws IOException {
        server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return responsesByPath.getOrDefault(request.getPath(), new MockResponse().setResponseCode(404));
            }
        });
        server.start(InetAddress.getByName("127.0.0.1"), 0);
        client = new RssNewsCrawlerClient(USER_AGENT, new LoopbackAllowingCrawlUrlValidator());
    }

    @AfterEach
    void tearDown() throws IOException {
        server.shutdown();
    }

    @Nested
    @DisplayName("정상 응답")
    class Success {

        @Test
        @DisplayName("RSS 아이템마다 상세 페이지를 다시 읽어 제목·요약·본문·대표 이미지를 보강한다")
        void crawlArticles_enrichesWithDetailPage() throws InterruptedException {
            // given
            givenXml("/rss", rss(
                    item("RSS 제목 1", url("/articles/1"), "<p>RSS 요약 1</p>"),
                    item("RSS 제목 2", url("/articles/2"), "<p>RSS 요약 2</p>")
            ));
            givenHtml("/articles/1", articleHtml("상세 제목 1", "상세 요약 1", "https://cdn.example.com/1.png", "본문   1"));
            givenHtml("/articles/2", articleHtml("상세 제목 2", "상세 요약 2", "https://cdn.example.com/2.png", "본문 2"));

            // when
            List<NewsArticleData> articles = crawl("/rss", 10, NO_RETRY);

            // then
            assertThat(articles).hasSize(2);
            assertThat(articles.get(0))
                    .extracting(NewsArticleData::getSourceName, NewsArticleData::getTitle, NewsArticleData::getUrl,
                            NewsArticleData::getSummary, NewsArticleData::getContent, NewsArticleData::getImageUrl)
                    .containsExactly("TestSource", "상세 제목 1", url("/articles/1"),
                            "상세 요약 1", "본문 1", "https://cdn.example.com/1.png");
            assertThat(server.takeRequest().getHeader("User-Agent")).isEqualTo(USER_AGENT);
        }

        @Test
        @DisplayName("maxArticles 개수에 도달하면 나머지 아이템은 상세 페이지도 요청하지 않는다")
        void crawlArticles_stopsAtMaxArticles() {
            // given
            givenXml("/rss", rss(
                    item("제목 1", url("/articles/1"), "요약 1"),
                    item("제목 2", url("/articles/2"), "요약 2"),
                    item("제목 3", url("/articles/3"), "요약 3")
            ));
            givenHtml("/articles/1", articleHtml("상세 1", "요약", "", "본문"));

            // when
            List<NewsArticleData> articles = crawl("/rss", 1, NO_RETRY);

            // then
            assertThat(articles).extracting(NewsArticleData::getTitle).containsExactly("상세 1");
            assertThat(server.getRequestCount()).isEqualTo(2); // RSS 1회 + 상세 1회
        }

        @Test
        @DisplayName("maxArticles가 0 이하이면 최소 1건으로 보정한다")
        void crawlArticles_normalizesNonPositiveMaxArticles() {
            // given
            givenXml("/rss", rss(
                    item("제목 1", url("/articles/1"), "요약 1"),
                    item("제목 2", url("/articles/2"), "요약 2")
            ));

            // when
            List<NewsArticleData> articles = crawl("/rss", 0, NO_RETRY);

            // then
            assertThat(articles).hasSize(1);
        }

        @Test
        @DisplayName("제목이나 링크가 비어 있는 아이템은 건너뛴다")
        void crawlArticles_skipsItemWithoutTitleOrLink() {
            // given
            givenXml("/rss", rss(
                    item("", url("/articles/1"), "제목 없음"),
                    item("링크 없음", "", "링크 없음"),
                    item("정상 아이템", url("/articles/3"), "요약")
            ));

            // when
            List<NewsArticleData> articles = crawl("/rss", 10, NO_RETRY);

            // then
            assertThat(articles).extracting(NewsArticleData::getTitle).containsExactly("정상 아이템");
        }

        @Test
        @DisplayName("RSS 응답이 실패해도 재시도 횟수 안에서 성공하면 결과를 반환한다")
        void crawlArticles_retriesRssFetch() {
            // given: 첫 요청은 500, 두 번째 요청부터 정상 RSS
            String rssXml = rss(item("재시도 성공", url("/articles/1"), "요약"));
            server.setDispatcher(new Dispatcher() {
                private int rssCallCount = 0;

                @Override
                public synchronized MockResponse dispatch(RecordedRequest request) {
                    if ("/rss".equals(request.getPath()) && rssCallCount++ == 0) {
                        return new MockResponse().setResponseCode(500);
                    }
                    if ("/rss".equals(request.getPath())) {
                        return xmlResponse(rssXml);
                    }
                    return new MockResponse().setResponseCode(404);
                }
            });

            // when
            List<NewsArticleData> articles = crawl("/rss", 10, 1);

            // then
            assertThat(articles).extracting(NewsArticleData::getTitle).containsExactly("재시도 성공");
        }

        @Test
        @DisplayName("상세 페이지 조회가 실패하면 RSS의 제목·요약·이미지로 대체한다")
        void crawlArticles_fallsBackToRssWhenDetailFails() {
            // given
            givenXml("/rss", rss(itemWithMediaImage(
                    "RSS 제목", url("/articles/broken"), "<b>RSS</b> 요약", "https://cdn.example.com/rss.png")));
            responsesByPath.put("/articles/broken", new MockResponse().setResponseCode(500));

            // when
            List<NewsArticleData> articles = crawl("/rss", 10, NO_RETRY);

            // then
            assertThat(articles).singleElement().satisfies(article -> {
                assertThat(article.getTitle()).isEqualTo("RSS 제목");
                assertThat(article.getSummary()).isEqualTo("RSS  요약");
                assertThat(article.getContent()).isEmpty();
                assertThat(article.getImageUrl()).isEqualTo("https://cdn.example.com/rss.png");
            });
        }

        @Test
        @DisplayName("상세 페이지의 리다이렉트를 따라가 최종 페이지 내용을 사용한다")
        void crawlArticles_followsRedirectOfDetailPage() {
            // given
            givenXml("/rss", rss(item("RSS 제목", url("/old"), "요약")));
            responsesByPath.put("/old", new MockResponse().setResponseCode(301).setHeader("Location", "/new"));
            givenHtml("/new", articleHtml("이동한 페이지", "요약", "", "본문"));

            // when
            List<NewsArticleData> articles = crawl("/rss", 10, NO_RETRY);

            // then
            assertThat(articles).extracting(NewsArticleData::getTitle).containsExactly("이동한 페이지");
        }
    }

    @Nested
    @DisplayName("빈 응답")
    class EmptyResponse {

        @Test
        @DisplayName("RSS 피드에 아이템이 없으면 빈 목록을 반환한다")
        void crawlArticles_returnsEmptyListForEmptyFeed() {
            // given
            givenXml("/rss", rss());

            // when
            List<NewsArticleData> articles = crawl("/rss", 10, NO_RETRY);

            // then
            assertThat(articles).isEmpty();
        }

        @Test
        @DisplayName("RSS 응답 본문이 비어 있으면 수집 실패 예외가 발생한다")
        void crawlArticles_failsOnEmptyBody() {
            // given
            responsesByPath.put("/rss", new MockResponse().setResponseCode(200).setBody(""));

            // when & then
            assertThatThrownBy(() -> crawl("/rss", 10, NO_RETRY))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("RSS 기사 수집에 실패했습니다");
        }
    }

    @Nested
    @DisplayName("실패 응답")
    class Failure {

        @Test
        @DisplayName("XML 형식이 잘못되면 수집 실패 예외가 발생한다")
        void crawlArticles_failsOnMalformedXml() {
            // given
            givenXml("/rss", "<rss><channel><item><title>닫히지 않은 태그</channel></rss>");

            // when & then
            assertThatThrownBy(() -> crawl("/rss", 10, NO_RETRY))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("RSS 기사 수집에 실패했습니다");
        }

        @Test
        @DisplayName("응답이 읽기 타임아웃보다 늦으면 타임아웃 예외로 실패한다")
        void crawlArticles_failsOnReadTimeout() {
            // given
            responsesByPath.put("/rss", xmlResponse(rss()).setHeadersDelay(3, TimeUnit.SECONDS));

            // when & then
            assertThatThrownBy(() -> crawl("/rss", 10, NO_RETRY))
                    .isInstanceOf(IllegalStateException.class)
                    .hasRootCauseInstanceOf(SocketTimeoutException.class);
        }

        @Test
        @DisplayName("재시도 횟수를 모두 써도 실패하면 마지막 오류로 실패한다")
        void crawlArticles_failsAfterAllRetries() {
            // given
            responsesByPath.put("/rss", new MockResponse().setResponseCode(503));

            // when & then
            assertThatThrownBy(() -> crawl("/rss", 10, 2))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("503");
            assertThat(server.getRequestCount()).isEqualTo(3); // 최초 1회 + 재시도 2회
        }

        @Test
        @DisplayName("DOCTYPE이 포함된 XML은 XXE 방지를 위해 파싱을 거부한다")
        void crawlArticles_rejectsDoctype() {
            // given
            givenXml("/rss", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE rss [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                    <rss version="2.0"><channel><title>&xxe;</title></channel></rss>
                    """);

            // when & then
            assertThatThrownBy(() -> crawl("/rss", 10, NO_RETRY))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("DOCTYPE");
        }

        @Test
        @DisplayName("RSS 리다이렉트 대상이 내부망 주소이면 요청하지 않고 차단한다")
        void crawlArticles_blocksRedirectToInternalAddress() {
            // given
            responsesByPath.put("/rss", new MockResponse().setResponseCode(302)
                    .setHeader("Location", "http://169.254.169.254/latest/meta-data"));

            // when & then
            assertThatThrownBy(() -> crawl("/rss", 10, NO_RETRY))
                    .isInstanceOf(IllegalStateException.class)
                    .hasCauseInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("내부망 또는 예약된 주소");
        }

        @Test
        @DisplayName("리다이렉트가 허용 횟수(3회)를 넘으면 실패한다")
        void crawlArticles_failsOnTooManyRedirects() {
            // given
            responsesByPath.put("/rss", new MockResponse().setResponseCode(302).setHeader("Location", "/rss"));

            // when & then
            assertThatThrownBy(() -> crawl("/rss", 10, NO_RETRY))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("리다이렉트 허용 횟수");
        }

        @Test
        @DisplayName("소스 URL 스킴이 http/https가 아니면 요청 전에 거부한다")
        void crawlArticles_rejectsInvalidSourceUrl() {
            // when & then
            assertThatThrownBy(() -> client.crawlArticles("TestSource", "ftp://example.com/rss", 10, 1, 1, 0))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(server.getRequestCount()).isZero();
        }
    }

    private List<NewsArticleData> crawl(String path, int maxArticles, int retryCount) {
        return client.crawlArticles("TestSource", url(path), maxArticles,
                CONNECT_TIMEOUT_SECONDS, READ_TIMEOUT_SECONDS, retryCount);
    }

    private String url(String path) {
        return server.url(path).toString();
    }

    private void givenXml(String path, String xml) {
        responsesByPath.put(path, xmlResponse(xml));
    }

    private void givenHtml(String path, String html) {
        responsesByPath.put(path, new MockResponse()
                .setHeader("Content-Type", "text/html; charset=UTF-8")
                .setBody(html));
    }

    private static MockResponse xmlResponse(String xml) {
        return new MockResponse()
                .setHeader("Content-Type", "application/xml; charset=UTF-8")
                .setBody(xml);
    }

    /**
     * MockWebServer(127.0.0.1)만 허용하고, 나머지 내부망 차단 규칙은 운영과 동일하게 유지합니다.
     */
    private static class LoopbackAllowingCrawlUrlValidator extends CrawlUrlValidator {
        @Override
        protected boolean isBlockedAddress(InetAddress address) {
            return !address.isLoopbackAddress() && super.isBlockedAddress(address);
        }
    }
}
