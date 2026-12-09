package com.dailydevinsight.service;

import com.dailydevinsight.dto.DailyInsightDTO;
import com.dailydevinsight.dto.DailyInsightResponseDTO;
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
import java.util.List;
import java.util.Optional;

import static com.dailydevinsight.fixture.ContentFixtures.knowledge;
import static com.dailydevinsight.fixture.ContentFixtures.news;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

/**
 * TOP10 조회 메서드는 스텁하지 않습니다(Mockito 기본값인 빈 목록 사용).
 * 기준 기간 정책이 바뀌어도 이 테스트는 조회·필터·변환 책임만 검증하도록 범위를 좁혔습니다.
 */
@ExtendWith(MockitoExtension.class)
class DailyInsightServiceTest {

    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 9);

    @Mock
    private DailyKnowledgeService dailyKnowledgeService;

    @Mock
    private TechNewsService techNewsService;

    @InjectMocks
    private DailyInsightService dailyInsightService;

    @Nested
    @DisplayName("단일 날짜 조회")
    class ByDate {

        @Test
        @DisplayName("기준일의 개발 지식·뉴스·주간 TOP5를 응답 DTO로 변환한다")
        void mapsKnowledgeAndNews() {
            // given
            given(dailyKnowledgeService.findTodayKnowledge(TARGET_DATE))
                    .willReturn(Optional.of(knowledge(1L, TARGET_DATE, "오늘의 지식", 5)));
            given(techNewsService.findNewsByDate(TARGET_DATE))
                    .willReturn(List.of(news(10L, TARGET_DATE, "뉴스", "https://example.com/10", 1)));
            given(dailyKnowledgeService.findWeeklyHotKnowledgeTop5(TARGET_DATE))
                    .willReturn(List.of(knowledge(2L, TARGET_DATE.minusDays(1), "인기 지식", 99)));

            // when
            DailyInsightResponseDTO response = dailyInsightService.getInsightsByDate(TARGET_DATE);

            // then
            assertThat(response.getDate()).isEqualTo(TARGET_DATE);
            assertThat(response.getTodayKnowledge().getTitle()).isEqualTo("오늘의 지식");
            assertThat(response.getTodayKnowledge().getUrl()).isNull();
            assertThat(response.getTodayKnowledge().getSource()).isEqualTo("Backend");
            assertThat(response.getDailyKnowledgeList()).extracting(DailyInsightDTO::getId).containsExactly(1L);
            assertThat(response.getNewsList()).singleElement().satisfies(newsDto -> {
                assertThat(newsDto.getUrl()).isEqualTo("https://example.com/10");
                assertThat(newsDto.getSource()).isEqualTo("TestSource");
            });
            assertThat(response.getTechNewsList()).isEqualTo(response.getNewsList());
            assertThat(response.getTop5List()).extracting(DailyInsightDTO::getTitle).containsExactly("인기 지식");
        }

        @Test
        @DisplayName("기준일에 개발 지식과 뉴스가 없으면 빈 목록과 null을 반환한다")
        void returnsEmptyWhenNoContent() {
            // given
            given(dailyKnowledgeService.findTodayKnowledge(TARGET_DATE)).willReturn(Optional.empty());
            given(techNewsService.findNewsByDate(TARGET_DATE)).willReturn(List.of());

            // when
            DailyInsightResponseDTO response = dailyInsightService.getInsightsByDate(TARGET_DATE);

            // then
            assertThat(response.getTodayKnowledge()).isNull();
            assertThat(response.getDailyKnowledgeList()).isEmpty();
            assertThat(response.getNewsList()).isEmpty();
            assertThat(response.getTop5List()).isEmpty();
        }
    }

    @Nested
    @DisplayName("기간·키워드 조회")
    class ByRange {

        @Test
        @DisplayName("시작일이 종료일보다 늦으면 두 값을 바꿔서 조회하고, 뉴스는 종료일 기준으로 조회한다")
        void swapsReversedRange() {
            // given
            LocalDate start = LocalDate.of(2026, 12, 9);
            LocalDate end = LocalDate.of(2026, 12, 1);
            given(dailyKnowledgeService.findKnowledgeByDateRange(end, start)).willReturn(List.of());
            given(dailyKnowledgeService.findTodayKnowledge(any())).willReturn(Optional.empty());

            // when
            DailyInsightResponseDTO response = dailyInsightService.getInsightsByRange(start, end, null, null);

            // then
            verify(dailyKnowledgeService).findKnowledgeByDateRange(end, start);
            verify(techNewsService).findNewsByDate(start);
            verify(dailyKnowledgeService).findWeeklyHotKnowledgeTop5(start);
            assertThat(response.getDate()).isEqualTo(start);
        }

        @ParameterizedTest(name = "[{index}] keyword=\"{0}\", searchType={1} → {2}")
        @CsvSource(value = {
                "jpa, title, JPA 지연 로딩",
                "캐시, content, Redis 활용",
                "REDIS, title_content, Redis 활용",
                "redis, NULL, Redis 활용",
                "redis, '', Redis 활용",
                "없는단어, title_content, ''"
        }, nullValues = "NULL")
        @DisplayName("검색 타입(title/content/title_content)에 따라 대소문자 구분 없이 필터링한다")
        void filtersByKeyword(String keyword, String searchType, String expectedTitle) {
            // given
            given(dailyKnowledgeService.findKnowledgeByDateRange(TARGET_DATE.minusDays(7), TARGET_DATE)).willReturn(List.of(
                    knowledgeWithSummary(1L, "JPA 지연 로딩", "프록시 초기화"),
                    knowledgeWithSummary(2L, "Redis 활용", "캐시 전략 정리")
            ));
            given(dailyKnowledgeService.findTodayKnowledge(any())).willReturn(Optional.empty());

            // when
            DailyInsightResponseDTO response = dailyInsightService.getInsightsByRange(
                    TARGET_DATE.minusDays(7), TARGET_DATE, keyword, searchType);

            // then
            List<String> titles = response.getDailyKnowledgeList().stream().map(DailyInsightDTO::getTitle).toList();
            if (expectedTitle.isEmpty()) {
                assertThat(titles).isEmpty();
            } else {
                assertThat(titles).containsExactly(expectedTitle);
            }
        }

        @Test
        @DisplayName("키워드가 공백뿐이면 필터 없이 기간 내 전체를 반환한다")
        void blankKeywordReturnsAll() {
            // given
            given(dailyKnowledgeService.findKnowledgeByDateRange(TARGET_DATE, TARGET_DATE)).willReturn(List.of(
                    knowledge(1L, TARGET_DATE, "A", 0),
                    knowledge(2L, TARGET_DATE, "B", 0)
            ));
            given(dailyKnowledgeService.findTodayKnowledge(any())).willReturn(Optional.empty());

            // when
            DailyInsightResponseDTO response = dailyInsightService.getInsightsByRange(TARGET_DATE, TARGET_DATE, "   ", "title");

            // then
            assertThat(response.getDailyKnowledgeList()).hasSize(2);
        }

        private com.dailydevinsight.entity.DailyKnowledge knowledgeWithSummary(Long id, String title, String summary) {
            return com.dailydevinsight.entity.DailyKnowledge.builder()
                    .id(id)
                    .knowledgeDate(TARGET_DATE)
                    .category("Backend")
                    .title(title)
                    .summary(summary)
                    .build();
        }
    }
}
