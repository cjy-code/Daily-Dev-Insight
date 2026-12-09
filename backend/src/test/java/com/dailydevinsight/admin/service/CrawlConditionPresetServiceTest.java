package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.CrawlPresetForm;
import com.dailydevinsight.admin.entity.CrawlConditionPreset;
import com.dailydevinsight.admin.repository.CrawlConditionPresetRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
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
class CrawlConditionPresetServiceTest {

    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 11, 1, 10, 0);

    @Mock
    private CrawlConditionPresetRepository crawlConditionPresetRepository;

    @InjectMocks
    private CrawlConditionPresetService crawlConditionPresetService;

    @Nested
    @DisplayName("프리셋 저장")
    class SavePreset {

        @Test
        @DisplayName("ID 없이 저장하면 활성 상태의 새 프리셋을 만든다")
        void createsNewPreset() {
            // given
            given(crawlConditionPresetRepository.save(any(CrawlConditionPreset.class))).willAnswer(returnsFirstArg());

            // when
            CrawlConditionPreset saved = crawlConditionPresetService.savePreset(validForm(f -> {
                f.setIncludeKeywords(List.of("AI", "LLM", "AI"));
                f.setIncludeKeywordOperators(List.of("and"));
                f.setKeywordMatchType(null);
            }));

            // then
            assertThat(saved.getId()).isNull();
            assertThat(saved.getActive()).isTrue();
            assertThat(saved.getPresetName()).isEqualTo("AI 뉴스");
            assertThat(saved.getIncludeKeywords()).isEqualTo("AI,LLM");
            assertThat(saved.getIncludeKeywordOperators()).isEqualTo("OR,AND");
            assertThat(saved.getKeywordMatchType()).isEqualTo("OR");
            assertThat(saved.getCreatedAt()).isEqualTo(saved.getUpdatedAt());
        }

        @Test
        @DisplayName("[회귀] 키워드별 연산자가 반복돼도 중복 제거하지 않는다")
        void keepsRepeatedOperators() {
            // given
            given(crawlConditionPresetRepository.save(any(CrawlConditionPreset.class))).willAnswer(returnsFirstArg());

            // when
            CrawlConditionPreset saved = crawlConditionPresetService.savePreset(validForm(f -> {
                f.setIncludeKeywords(List.of("a", "b", "c", "d"));
                f.setIncludeKeywordOperators(List.of("OR", "AND", "AND", "AND"));
            }));

            // then: 기존 버그에서는 "OR,AND,OR,OR"로 저장됐다
            assertThat(saved.getIncludeKeywordOperators()).isEqualTo("OR,AND,AND,AND");
        }

        @Test
        @DisplayName("기존 ID로 저장하면 같은 ID를 유지하고 최초 생성 시각을 보존한다")
        void updatesExistingPreset() {
            // given
            CrawlConditionPreset original = CrawlConditionPreset.builder().id(7L).createdAt(CREATED_AT).build();
            given(crawlConditionPresetRepository.findById(7L)).willReturn(Optional.of(original));
            given(crawlConditionPresetRepository.save(any(CrawlConditionPreset.class))).willAnswer(returnsFirstArg());

            // when
            CrawlConditionPreset saved = crawlConditionPresetService.savePreset(validForm(f -> f.setPresetId(7L)));

            // then
            assertThat(saved.getId()).isEqualTo(7L);
            assertThat(saved.getCreatedAt()).isEqualTo(CREATED_AT);
            assertThat(saved.getUpdatedAt()).isAfter(CREATED_AT);
        }

        @Test
        @DisplayName("수정 대상 ID가 존재하지 않으면 예외가 발생한다")
        void rejectsUnknownPresetId() {
            // given
            given(crawlConditionPresetRepository.findById(404L)).willReturn(Optional.empty());

            // when & then
            assertRejected(validForm(f -> f.setPresetId(404L)), "수정 대상 프리셋을 찾을 수 없습니다.");
        }

        @Test
        @DisplayName("요청 값이 없으면 예외가 발생한다")
        void rejectsNullForm() {
            assertRejected(null, "프리셋 요청 값이 없습니다.");
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @CsvSource({
                "presetName, 프리셋 이름은 필수입니다.",
                "sourceName, 소스 이름은 필수입니다.",
                "sourceUrl, 소스 URL은 필수입니다."
        })
        @DisplayName("필수 문자열이 비어 있으면 예외가 발생한다")
        void rejectsBlankRequiredField(String field, String expectedMessage) {
            CrawlPresetForm form = validForm(f -> {
                switch (field) {
                    case "presetName" -> f.setPresetName(" ");
                    case "sourceName" -> f.setSourceName(null);
                    default -> f.setSourceUrl("");
                }
            });
            assertRejected(form, expectedMessage);
        }

        @ParameterizedTest(name = "[{index}] maxArticles={0}")
        @ValueSource(ints = {0, 101})
        @DisplayName("최대 수집 건수가 1~100을 벗어나면 예외가 발생한다")
        void rejectsMaxArticlesOutOfRange(int maxArticles) {
            assertRejected(validForm(f -> f.setMaxArticles(maxArticles)), "최대 수집 건수는 1~100 사이여야 합니다.");
        }

        @Test
        @DisplayName("제외 키워드가 5개를 넘으면 예외가 발생한다")
        void rejectsTooManyExcludeKeywords() {
            assertRejected(validForm(f -> f.setExcludeKeywords(List.of("a", "b", "c", "d", "e", "f"))),
                    "제외 키워드는 최대 5개까지만 입력할 수 있습니다.");
        }

        @Test
        @DisplayName("응답 타임아웃이 범위를 벗어나면 예외가 발생한다")
        void rejectsReadTimeoutOutOfRange() {
            assertRejected(validForm(f -> f.setReadTimeoutSeconds(0)), "응답 타임아웃은 1~60초 사이여야 합니다.");
        }

        @Test
        @DisplayName("키워드 연산자가 AND/OR가 아니면 예외가 발생한다")
        void rejectsInvalidOperator() {
            assertRejected(validForm(f -> {
                f.setIncludeKeywords(List.of("a"));
                f.setIncludeKeywordOperators(List.of("XOR"));
            }), "포함 키워드 연산자는 AND 또는 OR만 허용됩니다.");
        }

        private void assertRejected(CrawlPresetForm form, String expectedMessage) {
            assertThatThrownBy(() -> crawlConditionPresetService.savePreset(form))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(expectedMessage);
            verify(crawlConditionPresetRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("프리셋 조회")
    class FindPreset {

        @Test
        @DisplayName("ID가 없으면 예외가 발생한다")
        void rejectsNullId() {
            assertThatThrownBy(() -> crawlConditionPresetService.findPreset(null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("프리셋 ID는 필수입니다.");
        }

        @Test
        @DisplayName("존재하지 않는 ID면 예외가 발생한다")
        void rejectsUnknownId() {
            // given
            given(crawlConditionPresetRepository.findById(1L)).willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> crawlConditionPresetService.findPreset(1L))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("선택한 프리셋을 찾을 수 없습니다.");
        }

        @Test
        @DisplayName("활성 프리셋 목록은 저장소의 정렬 결과를 그대로 반환한다")
        void findActivePresets() {
            // given
            List<CrawlConditionPreset> presets = List.of(CrawlConditionPreset.builder().id(1L).build());
            given(crawlConditionPresetRepository.findByActiveTrueOrderByUpdatedAtDescIdDesc()).willReturn(presets);

            // when & then
            assertThat(crawlConditionPresetService.findActivePresets()).isEqualTo(presets);
        }
    }

    @Test
    @DisplayName("CSV 문자열을 목록으로 나눈다")
    void splitCsv() {
        assertThat(crawlConditionPresetService.splitCsv("a, b,,c ")).containsExactly("a", "b", "c");
        assertThat(crawlConditionPresetService.splitCsv("")).isEmpty();
    }

    private static CrawlPresetForm validForm(Consumer<CrawlPresetForm> customizer) {
        CrawlPresetForm form = new CrawlPresetForm();
        form.setPresetName(" AI 뉴스 ");
        form.setSourceName("Hacker News");
        form.setSourceUrl("https://hnrss.org/frontpage");
        form.setMaxArticles(10);
        form.setKeywordMatchType("or");
        form.setConnectTimeoutSeconds(5);
        form.setReadTimeoutSeconds(5);
        form.setRetryCount(1);
        customizer.accept(form);
        return form;
    }
}
