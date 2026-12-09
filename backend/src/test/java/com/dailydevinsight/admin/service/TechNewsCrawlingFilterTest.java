package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.CrawlExecutionResult;
import com.dailydevinsight.admin.dto.CrawlPreviewItem;
import com.dailydevinsight.admin.dto.CrawlPreviewResponse;
import com.dailydevinsight.admin.dto.CrawlRunForm;
import com.dailydevinsight.admin.entity.CrawlHistory;
import com.dailydevinsight.admin.entity.CrawlSchedule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 크롤링 결과에 적용되는 포함/제외 키워드, AND/OR 연산자, 대상 도메인 필터를 미리보기 API로 검증합니다.
 * 수집 클라이언트는 모킹하므로 네트워크 호출이 없습니다.
 */
@ExtendWith(MockitoExtension.class)
class TechNewsCrawlingFilterTest {

    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 9);

    @Mock
    private TechNewsPersistenceService techNewsPersistenceService;
    @Mock
    private CrawlHistoryService crawlHistoryService;
    @Mock
    private NewsCrawlerClient newsCrawlerClient;
    @Mock
    private NewsThumbnailStorageService newsThumbnailStorageService;

    @InjectMocks
    private TechNewsCrawlingService techNewsCrawlingService;

    private static final List<NewsArticleData> ARTICLES = List.of(
            article("Spring Boot 3.4 released", "Java framework update", "https://spring.io/blog/boot-34"),
            article("Kotlin coroutines deep dive", "JVM concurrency", "https://www.kotlinlang.org/docs/coroutines"),
            article("Bitcoin price surges", "crypto market news with java mention", "https://coindesk.com/markets/btc"),
            article("React 19 compiler", "frontend performance", "https://react.dev/blog/react-19")
    );

    @Nested
    @DisplayName("포함 키워드")
    class IncludeKeywords {

        @Test
        @DisplayName("키워드 조건이 없으면 수집한 기사를 모두 통과시킨다")
        void noKeywordPassesAll() {
            // when
            CrawlPreviewResponse response = preview(form -> { });

            // then
            assertThat(response.isSuccess()).isTrue();
            assertThat(response.getCollectedCount()).isEqualTo(4);
            assertThat(response.getFilteredCount()).isEqualTo(4);
        }

        @Test
        @DisplayName("OR 조건은 키워드 중 하나라도 제목·요약·본문·URL에 있으면 통과한다 (대소문자 무시)")
        void orMatchesAnyKeyword() {
            // when
            CrawlPreviewResponse response = preview(form -> {
                form.setKeywordMatchType("OR");
                form.setIncludeKeywords(list("SPRING", "kotlin"));
            });

            // then
            assertThat(titles(response)).containsExactly("Spring Boot 3.4 released", "Kotlin coroutines deep dive");
        }

        @Test
        @DisplayName("AND 조건은 모든 키워드가 있어야 통과한다")
        void andRequiresAllKeywords() {
            // when
            CrawlPreviewResponse response = preview(form -> {
                form.setKeywordMatchType("AND");
                form.setIncludeKeywords(list("java", "framework"));
            });

            // then
            assertThat(titles(response)).containsExactly("Spring Boot 3.4 released");
        }

        @Test
        @DisplayName("URL 경로에 포함된 키워드도 매칭 대상이다")
        void matchesUrl() {
            // when
            CrawlPreviewResponse response = preview(form -> form.setIncludeKeywords(list("/markets/")));

            // then
            assertThat(titles(response)).containsExactly("Bitcoin price surges");
        }

        @ParameterizedTest(name = "[{index}] {0} {1} {2} {3} {4} → {5}건")
        @CsvSource({
                // 연산자는 앞에서부터 순서대로 평가한다: (spring OR kotlin) AND jvm
                "spring, OR, kotlin, AND, jvm, 1",
                // (spring AND java) OR react
                "spring, AND, java, OR, react, 2"
        })
        @DisplayName("키워드별 연산자를 지정하면 왼쪽부터 차례로 평가한다 (우선순위 없음)")
        void evaluatesOperatorsLeftToRight(String k1, String op2, String k2, String op3, String k3, int expectedCount) {
            // when
            CrawlPreviewResponse response = preview(form -> {
                form.setIncludeKeywords(list(k1, k2, k3));
                form.setIncludeKeywordOperators(list(op2, op3));
            });

            // then
            assertThat(response.getFilteredCount()).isEqualTo(expectedCount);
        }

        @Test
        @DisplayName("[회귀] 같은 연산자를 반복 지정해도 합쳐지지 않는다: A AND B AND C는 세 키워드를 모두 포함해야 한다")
        void repeatedOperatorsAreNotCollapsed() {
            // when: 버그가 있던 코드에서는 [AND, AND]가 [AND]로 합쳐진 뒤 빈 자리를 OR로 채워 A OR B OR C로 평가됐다
            CrawlPreviewResponse response = preview(form -> {
                form.setIncludeKeywords(list("spring", "java", "framework"));
                form.setIncludeKeywordOperators(list("AND", "AND"));
            });

            // then
            assertThat(titles(response)).containsExactly("Spring Boot 3.4 released");
        }
    }

    @Nested
    @DisplayName("제외 키워드·대상 도메인")
    class ExcludeAndDomain {

        @Test
        @DisplayName("제외 키워드가 하나라도 포함된 기사는 포함 조건을 만족해도 제외한다")
        void excludeWinsOverInclude() {
            // when
            CrawlPreviewResponse response = preview(form -> {
                form.setIncludeKeywords(list("java"));
                form.setExcludeKeywords(list("Crypto"));
            });

            // then
            assertThat(titles(response)).containsExactly("Spring Boot 3.4 released");
        }

        @Test
        @DisplayName("대상 도메인은 www·프로토콜·경로를 무시하고 서브도메인까지 허용한다")
        void matchesTargetDomain() {
            // when
            CrawlPreviewResponse response = preview(form -> form.setTargetDomains(list("https://www.KotlinLang.org/path", "dev")));

            // then: "dev"는 react.dev의 서브도메인 규칙(host.endsWith(".dev"))에 걸린다
            assertThat(titles(response)).containsExactly("Kotlin coroutines deep dive", "React 19 compiler");
        }

        @Test
        @DisplayName("대상 도메인이 지정되면 URL이 없거나 잘못된 기사는 제외한다")
        void excludesArticleWithoutValidUrl() {
            // given
            given(newsCrawlerClient.crawlArticles(anyString(), anyString(), anyInt(), anyInt(), anyInt(), anyInt()))
                    .willReturn(List.of(
                            article("URL 없음", "", null),
                            article("잘못된 URL", "", "::not a url::"),
                            article("정상", "", "https://spring.io/a")
                    ));

            // when
            CrawlPreviewResponse response = techNewsCrawlingService.previewManualCrawling(form(f -> f.setTargetDomains(list("spring.io"))));

            // then
            assertThat(titles(response)).containsExactly("정상");
        }
    }

    @Nested
    @DisplayName("미리보기 실패 응답")
    class PreviewFailure {

        @Test
        @DisplayName("수집 중 예외가 나면 예외를 던지지 않고 실패 응답을 돌려준다")
        void returnsFailureResponseOnCrawlError() {
            // given
            given(newsCrawlerClient.crawlArticles(anyString(), anyString(), anyInt(), anyInt(), anyInt(), anyInt()))
                    .willThrow(new IllegalStateException("RSS 기사 수집에 실패했습니다: timeout"));

            // when
            CrawlPreviewResponse response = techNewsCrawlingService.previewManualCrawling(form(f -> { }));

            // then
            assertThat(response.isSuccess()).isFalse();
            assertThat(response.getErrorCode()).isEqualTo("crawl_preview_failed");
            assertThat(response.getMessage()).contains("timeout");
            assertThat(response.getPreviewItems()).isEmpty();
        }

        @Test
        @DisplayName("입력 검증에 실패하면 수집하지 않고 실패 응답을 돌려준다")
        void returnsFailureResponseOnInvalidForm() {
            // when
            CrawlPreviewResponse response = techNewsCrawlingService.previewManualCrawling(form(f -> f.setMaxArticles(0)));

            // then
            assertThat(response.isSuccess()).isFalse();
            assertThat(response.getMessage()).contains("최대 수집 건수는 1 ~ 100 사이여야 합니다.");
            verify(newsCrawlerClient, never()).crawlArticles(anyString(), anyString(), anyInt(), anyInt(), anyInt(), anyInt());
        }

        @Test
        @DisplayName("제목·URL이 비어 있는 기사는 기본 문구로 표시한다")
        void fillsDefaultTitle() {
            // given
            given(newsCrawlerClient.crawlArticles(anyString(), anyString(), anyInt(), anyInt(), anyInt(), anyInt()))
                    .willReturn(List.of(article(" ", "", null)));

            // when
            CrawlPreviewResponse response = techNewsCrawlingService.previewManualCrawling(form(f -> { }));

            // then
            assertThat(response.getPreviewItems()).singleElement().satisfies(item -> {
                assertThat(item.getTitle()).isEqualTo("제목 없음");
                assertThat(item.getUrl()).isEmpty();
            });
        }
    }

    @Test
    @DisplayName("예약 크롤링은 저장된 CSV 조건과 중복 허용 설정을 그대로 사용한다")
    void executeScheduledCrawling_usesScheduleSettings() {
        // given
        CrawlSchedule schedule = CrawlSchedule.builder()
                .sourceName("Hacker News")
                .sourceUrl("https://hnrss.org/frontpage")
                .maxArticles(500)
                .keywordMatchType("AND")
                .includeKeywords("java,framework")
                .includeKeywordOperators("OR,AND")
                .excludeKeywords("crypto")
                .targetDomains("spring.io")
                .connectTimeoutSeconds(0)
                .readTimeoutSeconds(99)
                .retryCount(9)
                .allowDuplicate(true)
                .build();
        CrawlHistory running = CrawlHistory.builder().id(1L).build();
        given(crawlHistoryService.recordRunning(eq("SCHEDULED"), eq(TARGET_DATE), eq("Hacker News"), anyInt())).willReturn(running);
        given(newsCrawlerClient.crawlArticles(anyString(), anyString(), anyInt(), anyInt(), anyInt(), anyInt())).willReturn(ARTICLES);
        given(techNewsPersistenceService.persistArticles(eq(TARGET_DATE), eq("Hacker News"), any(), eq(true)))
                .willReturn(List.of());

        // when
        CrawlExecutionResult result = techNewsCrawlingService.executeScheduledCrawling(TARGET_DATE, schedule);

        // then: 범위를 벗어난 값은 보정된다 (max 100, timeout 1~60, retry 0~5)
        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getCollectedCount()).isEqualTo(4);
        verify(newsCrawlerClient).crawlArticles("Hacker News", "https://hnrss.org/frontpage", 100, 1, 60, 5);
        verify(newsThumbnailStorageService).downloadAndStoreThumbnail(null, TARGET_DATE); // 필터 통과 1건만 썸네일 처리
        verify(crawlHistoryService).recordSuccess(running, 4, 0);
    }

    private CrawlPreviewResponse preview(Consumer<CrawlRunForm> customizer) {
        given(newsCrawlerClient.crawlArticles(anyString(), anyString(), anyInt(), anyInt(), anyInt(), anyInt()))
                .willReturn(ARTICLES);
        return techNewsCrawlingService.previewManualCrawling(form(customizer));
    }

    private static CrawlRunForm form(Consumer<CrawlRunForm> customizer) {
        CrawlRunForm form = new CrawlRunForm();
        form.setTargetDate(TARGET_DATE);
        form.setSourceName("Test");
        form.setSourceUrl("https://example.com/rss");
        form.setMaxArticles(10);
        form.setKeywordMatchType("OR");
        form.setConnectTimeoutSeconds(5);
        form.setReadTimeoutSeconds(5);
        form.setRetryCount(0);
        customizer.accept(form);
        return form;
    }

    private static NewsArticleData article(String title, String summary, String url) {
        return NewsArticleData.builder()
                .sourceName("Test")
                .title(title)
                .summary(summary)
                .content("")
                .url(url)
                .build();
    }

    private static List<String> titles(CrawlPreviewResponse response) {
        return response.getPreviewItems().stream().map(CrawlPreviewItem::getTitle).toList();
    }

    private static List<String> list(String... values) {
        return new ArrayList<>(Arrays.asList(values));
    }
}
