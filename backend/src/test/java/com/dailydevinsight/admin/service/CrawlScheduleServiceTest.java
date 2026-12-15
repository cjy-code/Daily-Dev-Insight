package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.CrawlScheduleForm;
import com.dailydevinsight.admin.entity.CrawlSchedule;
import com.dailydevinsight.admin.repository.CrawlScheduleRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class CrawlScheduleServiceTest {

    private static final LocalDateTime TODAY_8AM = LocalDateTime.of(2026, 12, 9, 8, 0);

    @Mock
    private CrawlScheduleRepository crawlScheduleRepository;

    @InjectMocks
    private CrawlScheduleService crawlScheduleService;

    @Nested
    @DisplayName("예약 설정 조회")
    class GetOrCreate {

        @Test
        @DisplayName("저장된 설정이 없으면 비활성 상태의 기본 설정을 만들어 저장한다")
        void createsDefaultSchedule() {
            // given
            given(crawlScheduleRepository.findById(1L)).willReturn(Optional.empty());
            given(crawlScheduleRepository.save(any(CrawlSchedule.class))).willAnswer(returnsFirstArg());

            // when
            CrawlSchedule schedule = crawlScheduleService.getOrCreateSchedule();

            // then
            assertThat(schedule.getEnabled()).isFalse();
            assertThat(schedule.getCronExpression()).isEqualTo("0 0 8 * * *");
            assertThat(schedule.getSourceUrl()).isEqualTo("https://hnrss.org/frontpage");
            assertThat(schedule.getMaxArticles()).isEqualTo(20);
            assertThat(schedule.getLastExecutedAt()).isNull();
        }

        @Test
        @DisplayName("저장된 설정이 있으면 새로 만들지 않고 그대로 반환한다")
        void returnsExistingSchedule() {
            // given
            CrawlSchedule existing = schedule(true, "0 0 8 * * *", null);
            given(crawlScheduleRepository.findById(1L)).willReturn(Optional.of(existing));

            // when & then
            assertThat(crawlScheduleService.getOrCreateSchedule()).isSameAs(existing);
            verify(crawlScheduleRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("실행 시각 판단 (cron: 매일 08:00)")
    class IsExecutionDue {

        @Test
        @DisplayName("예약이 비활성이면 실행하지 않는다")
        void disabledScheduleIsNeverDue() {
            // given
            givenSchedule(schedule(false, "0 0 8 * * *", null));

            // when & then
            assertThat(crawlScheduleService.isExecutionDue(TODAY_8AM)).isFalse();
        }

        @ParameterizedTest(name = "[{index}] 현재 {0} → {1}")
        @CsvSource({
                "2026-12-09T07:59:59, false",
                "2026-12-09T08:00:00, true",
                "2026-12-09T08:00:59, true",
                "2026-12-09T08:01:00, false"
        })
        @DisplayName("한 번도 실행한 적 없으면 직전 1분 안에 실행 시각이 있을 때만 실행한다 (경계값)")
        void firstExecutionWindow(LocalDateTime now, boolean expectedDue) {
            // given
            givenSchedule(schedule(true, "0 0 8 * * *", null));

            // when & then
            assertThat(crawlScheduleService.isExecutionDue(now)).isEqualTo(expectedDue);
        }

        @Test
        @DisplayName("오늘 08:00에 이미 실행했다면 같은 날 다시 실행하지 않는다")
        void doesNotRunTwiceOnSameDay() {
            // given
            givenSchedule(schedule(true, "0 0 8 * * *", TODAY_8AM));

            // when & then
            assertThat(crawlScheduleService.isExecutionDue(TODAY_8AM.plusHours(3))).isFalse();
        }

        @Test
        @DisplayName("마지막 실행이 어제라면 오늘 실행 시각이 지났을 때 실행한다 (서버 재시작 후 따라잡기)")
        void catchesUpMissedExecution() {
            // given
            givenSchedule(schedule(true, "0 0 8 * * *", TODAY_8AM.minusDays(1)));

            // when & then
            assertThat(crawlScheduleService.isExecutionDue(TODAY_8AM.plusHours(2))).isTrue();
        }
    }

    @Nested
    @DisplayName("예약 설정 수정")
    class UpdateSchedule {

        @Test
        @DisplayName("키워드는 공백·중복을 정리해 CSV로 저장하고 마지막 실행 시각은 유지한다")
        void normalizesAndSaves() {
            // given
            givenSchedule(schedule(false, "0 0 8 * * *", TODAY_8AM));
            given(crawlScheduleRepository.save(any(CrawlSchedule.class))).willAnswer(returnsFirstArg());
            CrawlScheduleForm form = validForm(f -> {
                f.setIncludeKeywords(list(" spring ", "java", "spring", " ", null));
                f.setIncludeKeywordOperators(list("and"));
                f.setExcludeKeywords(list("crypto"));
                f.setTargetDomains(list("github.blog"));
                f.setKeywordMatchType("and");
            });

            // when
            CrawlSchedule saved = crawlScheduleService.updateSchedule(form);

            // then
            assertThat(saved.getEnabled()).isTrue();
            assertThat(saved.getSourceName()).isEqualTo("GeekNews");
            assertThat(saved.getIncludeKeywords()).isEqualTo("spring,java");
            // 키워드 2개에 연산자 1개 → 첫 키워드 앞에 OR가 보정됨
            assertThat(saved.getIncludeKeywordOperators()).isEqualTo("OR,AND");
            assertThat(saved.getExcludeKeywords()).isEqualTo("crypto");
            assertThat(saved.getTargetDomains()).isEqualTo("github.blog");
            assertThat(saved.getKeywordMatchType()).isEqualTo("AND");
            assertThat(saved.getLastExecutedAt()).isEqualTo(TODAY_8AM);
        }

        @Test
        @DisplayName("키워드가 없으면 키워드 관련 컬럼은 null로 저장한다")
        void storesNullWhenNoKeywords() {
            // given
            givenSchedule(schedule(false, "0 0 8 * * *", null));
            given(crawlScheduleRepository.save(any(CrawlSchedule.class))).willAnswer(returnsFirstArg());

            // when
            CrawlSchedule saved = crawlScheduleService.updateSchedule(validForm(f -> f.setIncludeKeywordOperators(list("AND"))));

            // then
            assertThat(saved.getIncludeKeywords()).isNull();
            assertThat(saved.getIncludeKeywordOperators()).isNull();
            assertThat(saved.getKeywordMatchType()).isEqualTo("OR");
        }

        @Test
        @DisplayName("연산자가 키워드보다 많으면 키워드 수만큼 자른다")
        void trimsExtraOperators() {
            // given
            givenSchedule(schedule(false, "0 0 8 * * *", null));
            given(crawlScheduleRepository.save(any(CrawlSchedule.class))).willAnswer(returnsFirstArg());

            // when
            CrawlSchedule saved = crawlScheduleService.updateSchedule(validForm(f -> {
                f.setIncludeKeywords(list("a", "b"));
                f.setIncludeKeywordOperators(list("AND", "AND", "OR"));
            }));

            // then
            assertThat(saved.getIncludeKeywordOperators()).isEqualTo("AND,AND");
        }

        @Test
        @DisplayName("[회귀] 같은 연산자가 반복돼도 중복 제거하지 않고 키워드 순서대로 저장한다")
        void keepsRepeatedOperators() {
            // given
            givenSchedule(schedule(false, "0 0 8 * * *", null));
            given(crawlScheduleRepository.save(any(CrawlSchedule.class))).willAnswer(returnsFirstArg());

            // when
            CrawlSchedule saved = crawlScheduleService.updateSchedule(validForm(f -> {
                f.setIncludeKeywords(list("a", "b", "c"));
                f.setIncludeKeywordOperators(list("and", "and"));
            }));

            // then: 기존 버그에서는 "OR,AND,OR"로 저장되어 A AND B OR C로 동작했다
            assertThat(saved.getIncludeKeywordOperators()).isEqualTo("OR,AND,AND");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("Cron 표현식이 비어 있으면 저장하지 않는다")
        void rejectsBlankCron(String cron) {
            assertRejected(validForm(f -> f.setCronExpression(cron)), "Cron expression is required.");
        }

        @Test
        @DisplayName("Cron 표현식 형식이 잘못되면 저장하지 않는다")
        void rejectsInvalidCron() {
            // when & then
            assertThatThrownBy(() -> crawlScheduleService.updateSchedule(validForm(f -> f.setCronExpression("매일 8시"))))
                    .isInstanceOf(IllegalArgumentException.class);
            verify(crawlScheduleRepository, never()).save(any());
        }

        @ParameterizedTest(name = "[{index}] maxArticles={0}")
        @ValueSource(ints = {0, 101})
        @DisplayName("수집 개수가 1~100 범위를 벗어나면 거부한다 (경계값)")
        void rejectsMaxArticlesOutOfRange(int maxArticles) {
            assertRejected(validForm(f -> f.setMaxArticles(maxArticles)), "Max articles must be between 1 and 100.");
        }

        @ParameterizedTest(name = "[{index}] maxArticles={0}")
        @ValueSource(ints = {1, 100})
        @DisplayName("수집 개수 1과 100은 허용한다 (경계값)")
        void acceptsMaxArticlesBoundary(int maxArticles) {
            // given
            givenSchedule(schedule(false, "0 0 8 * * *", null));
            given(crawlScheduleRepository.save(any(CrawlSchedule.class))).willAnswer(returnsFirstArg());

            // when & then
            assertThat(crawlScheduleService.updateSchedule(validForm(f -> f.setMaxArticles(maxArticles))).getMaxArticles())
                    .isEqualTo(maxArticles);
        }

        @Test
        @DisplayName("포함 키워드가 5개를 넘으면 거부한다")
        void rejectsTooManyKeywords() {
            assertRejected(validForm(f -> f.setIncludeKeywords(list("a", "b", "c", "d", "e", "f"))),
                    "Include keywords can contain at most 5 items.");
        }

        @Test
        @DisplayName("키워드 매칭 타입이 AND/OR가 아니면 거부한다")
        void rejectsUnknownMatchType() {
            assertRejected(validForm(f -> f.setKeywordMatchType("XOR")), "Keyword match type only supports AND or OR.");
        }

        @Test
        @DisplayName("키워드 연산자에 AND/OR 외의 값이 있으면 거부한다")
        void rejectsUnknownOperator() {
            assertRejected(validForm(f -> {
                f.setIncludeKeywords(list("a", "b"));
                f.setIncludeKeywordOperators(list("OR", "NOT"));
            }), "Include keyword operators only support AND or OR.");
        }

        @ParameterizedTest(name = "[{index}] connect={0}, read={1}, retry={2}")
        @CsvSource({
                "0, 5, 1, Connect timeout must be between 1 and 60 seconds.",
                "5, 61, 1, Read timeout must be between 1 and 60 seconds.",
                "5, 5, 6, Retry count must be between 0 and 5.",
                "5, 5, -1, Retry count must be between 0 and 5."
        })
        @DisplayName("타임아웃·재시도 횟수가 허용 범위를 벗어나면 거부한다")
        void rejectsTimeoutAndRetryOutOfRange(int connect, int read, int retry, String expectedMessage) {
            assertRejected(validForm(f -> {
                f.setConnectTimeoutSeconds(connect);
                f.setReadTimeoutSeconds(read);
                f.setRetryCount(retry);
            }), expectedMessage);
        }

        @Test
        @DisplayName("소스 URL이 없으면 거부한다")
        void rejectsMissingSourceUrl() {
            assertRejected(validForm(f -> f.setSourceUrl(null)), "Source URL is required.");
        }

        private void assertRejected(CrawlScheduleForm form, String expectedMessage) {
            assertThatThrownBy(() -> crawlScheduleService.updateSchedule(form))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(expectedMessage);
            verify(crawlScheduleRepository, never()).save(any());
        }
    }

    @Test
    @DisplayName("실행 완료를 기록하면 다른 설정은 그대로 두고 마지막 실행 시각만 바꾼다")
    void markExecuted_updatesOnlyLastExecutedAt() {
        // given
        CrawlSchedule existing = schedule(true, "0 30 6 * * *", null);
        givenSchedule(existing);
        ArgumentCaptor<CrawlSchedule> captor = ArgumentCaptor.forClass(CrawlSchedule.class);

        // when
        crawlScheduleService.markExecuted(TODAY_8AM);

        // then
        verify(crawlScheduleRepository).save(captor.capture());
        CrawlSchedule saved = captor.getValue();
        assertThat(saved.getLastExecutedAt()).isEqualTo(TODAY_8AM);
        assertThat(saved).usingRecursiveComparison()
                .ignoringFields("lastExecutedAt", "updatedAt")
                .isEqualTo(existing);
    }

    @Test
    @DisplayName("CSV 문자열은 공백을 제거해 목록으로 나누고, 비어 있으면 빈 목록을 반환한다")
    void splitCsv() {
        assertThat(crawlScheduleService.splitCsv(" spring , ,java,")).containsExactly("spring", "java");
        assertThat(crawlScheduleService.splitCsv(null)).isEmpty();
        assertThat(crawlScheduleService.splitCsv("  ")).isEmpty();
    }

    private void givenSchedule(CrawlSchedule schedule) {
        given(crawlScheduleRepository.findById(1L)).willReturn(Optional.of(schedule));
    }

    private static CrawlSchedule schedule(boolean enabled, String cron, LocalDateTime lastExecutedAt) {
        return CrawlSchedule.builder()
                .id(1L)
                .enabled(enabled)
                .allowDuplicate(false)
                .cronExpression(cron)
                .sourceName("Hacker News")
                .sourceUrl("https://hnrss.org/frontpage")
                .maxArticles(20)
                .keywordMatchType("OR")
                .connectTimeoutSeconds(5)
                .readTimeoutSeconds(5)
                .retryCount(1)
                .lastExecutedAt(lastExecutedAt)
                .updatedAt(TODAY_8AM.minusDays(10))
                .build();
    }

    private static CrawlScheduleForm validForm(Consumer<CrawlScheduleForm> customizer) {
        CrawlScheduleForm form = new CrawlScheduleForm();
        form.setEnabled(true);
        form.setAllowDuplicate(false);
        form.setCronExpression(" 0 0 9 * * * ");
        form.setSourceName(" GeekNews ");
        form.setSourceUrl("https://news.hada.io/rss/news");
        form.setMaxArticles(30);
        form.setConnectTimeoutSeconds(5);
        form.setReadTimeoutSeconds(10);
        form.setRetryCount(2);
        customizer.accept(form);
        return form;
    }

    /** null 원소를 허용하는 가변 목록 */
    private static List<String> list(String... values) {
        return new ArrayList<>(Arrays.asList(values));
    }
}
