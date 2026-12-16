package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.PromptTemplateForm;
import com.dailydevinsight.admin.entity.PromptTemplate;
import com.dailydevinsight.admin.repository.PromptTemplateRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PromptTemplateServiceTest {

    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 10, 1, 9, 0);

    @Mock
    private PromptTemplateRepository promptTemplateRepository;

    @InjectMocks
    private PromptTemplateService promptTemplateService;

    @Nested
    @DisplayName("템플릿 저장")
    class SaveTemplate {

        @Test
        @DisplayName("활성 템플릿이 하나도 없을 때 새로 만든 템플릿은 자동으로 활성화된다")
        void firstTemplateBecomesActive() {
            // given
            given(promptTemplateRepository.findTopByOrderByIdDesc()).willReturn(Optional.of(template(4L, false)));
            given(promptTemplateRepository.findTopByActiveTrueAndDeletedFalseOrderByUpdatedAtDesc()).willReturn(Optional.empty());
            given(promptTemplateRepository.countByDeletedFalse()).willReturn(0L);
            given(promptTemplateRepository.save(any(PromptTemplate.class))).willAnswer(returnsFirstArg());

            // when
            PromptTemplate saved = promptTemplateService.saveTemplate(form(null, "  기본  ", "   ", " 내용 "));

            // then
            assertThat(saved.getId()).isEqualTo(5L); // 가장 큰 ID + 1
            assertThat(saved.getName()).isEqualTo("기본");
            assertThat(saved.getDescription()).isNull();
            assertThat(saved.getTemplateContent()).isEqualTo("내용");
            assertThat(saved.getActive()).isTrue();
            assertThat(saved.getDeleted()).isFalse();
        }

        @Test
        @DisplayName("이미 활성 템플릿이 있으면 새 템플릿은 비활성으로 만들어진다")
        void newTemplateIsInactiveWhenActiveExists() {
            // given
            given(promptTemplateRepository.findTopByOrderByIdDesc()).willReturn(Optional.empty());
            given(promptTemplateRepository.findTopByActiveTrueAndDeletedFalseOrderByUpdatedAtDesc())
                    .willReturn(Optional.of(template(9L, true)));
            given(promptTemplateRepository.countByDeletedFalse()).willReturn(9L);
            given(promptTemplateRepository.findByIdAndDeletedFalse(1L)).willReturn(Optional.empty());
            given(promptTemplateRepository.save(any(PromptTemplate.class))).willAnswer(returnsFirstArg());

            // when
            PromptTemplate saved = promptTemplateService.saveTemplate(form(null, "두 번째", "설명", "내용"));

            // then: 저장된 템플릿이 하나도 없으면 ID는 1부터 시작
            assertThat(saved.getId()).isEqualTo(1L);
            assertThat(saved.getActive()).isFalse();
        }

        @Test
        @DisplayName("삭제되지 않은 템플릿이 이미 10개면 새로 만들 수 없다 (경계값)")
        void rejectsWhenLimitReached() {
            // given
            given(promptTemplateRepository.findTopByOrderByIdDesc()).willReturn(Optional.of(template(10L, false)));
            given(promptTemplateRepository.findTopByActiveTrueAndDeletedFalseOrderByUpdatedAtDesc())
                    .willReturn(Optional.of(template(1L, true)));
            given(promptTemplateRepository.countByDeletedFalse()).willReturn(10L);

            // when & then
            assertThatThrownBy(() -> promptTemplateService.saveTemplate(form(null, "11번째", null, "내용")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Prompt templates are limited to 10.");
            verify(promptTemplateRepository, never()).save(any());
        }

        @Test
        @DisplayName("기존 템플릿을 수정하면 생성 시각과 활성 상태를 유지한다")
        void updateKeepsCreatedAtAndActive() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(3L)).willReturn(Optional.of(template(3L, true)));
            given(promptTemplateRepository.save(any(PromptTemplate.class))).willAnswer(returnsFirstArg());

            // when
            PromptTemplate saved = promptTemplateService.saveTemplate(form(3L, "수정된 이름", "설명", "새 내용"));

            // then
            assertThat(saved.getId()).isEqualTo(3L);
            assertThat(saved.getCreatedAt()).isEqualTo(CREATED_AT);
            assertThat(saved.getActive()).isTrue();
            assertThat(saved.getName()).isEqualTo("수정된 이름");
        }

        @Test
        @DisplayName("삭제됐거나 없는 템플릿 ID로 수정하면 예외가 발생한다")
        void rejectsUnknownTemplateId() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(99L)).willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> promptTemplateService.saveTemplate(form(99L, "이름", null, "내용")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Target prompt template not found.");
        }

        @Test
        @DisplayName("이름이나 내용이 비어 있으면 예외가 발생한다")
        void rejectsBlankFields() {
            assertThatThrownBy(() -> promptTemplateService.saveTemplate(form(null, " ", null, "내용")))
                    .hasMessage("Template name is required.");
            assertThatThrownBy(() -> promptTemplateService.saveTemplate(form(null, "이름", null, null)))
                    .hasMessage("Template content is required.");
        }
    }

    @Nested
    @DisplayName("활성화·비활성화")
    class Activation {

        @Test
        @DisplayName("템플릿을 활성화하면 대상만 활성이고 나머지는 모두 비활성이 된다")
        void activateOnlyTarget() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(2L)).willReturn(Optional.of(template(2L, false)));
            given(promptTemplateRepository.findAllByDeletedFalseOrderByUpdatedAtDesc())
                    .willReturn(List.of(template(1L, true), template(2L, false), template(3L, false)));
            ArgumentCaptor<PromptTemplate> captor = ArgumentCaptor.forClass(PromptTemplate.class);

            // when
            promptTemplateService.activateTemplate(2L);

            // then
            verify(promptTemplateRepository, times(3)).save(captor.capture());
            assertThat(captor.getAllValues())
                    .extracting(PromptTemplate::getId, PromptTemplate::getActive)
                    .containsExactly(tuple(1L, false), tuple(2L, true), tuple(3L, false));
        }

        @Test
        @DisplayName("활성 템플릿을 토글하면 비활성으로 바뀐다")
        void toggleActiveToInactive() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(1L)).willReturn(Optional.of(template(1L, true)));
            ArgumentCaptor<PromptTemplate> captor = ArgumentCaptor.forClass(PromptTemplate.class);

            // when
            promptTemplateService.toggleTemplateActive(1L);

            // then
            verify(promptTemplateRepository).save(captor.capture());
            assertThat(captor.getValue().getActive()).isFalse();
            assertThat(captor.getValue().getDeleted()).isFalse();
        }

        @Test
        @DisplayName("비활성 템플릿을 토글하면 단독 활성화된다")
        void toggleInactiveToActive() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(2L)).willReturn(Optional.of(template(2L, false)));
            given(promptTemplateRepository.findAllByDeletedFalseOrderByUpdatedAtDesc())
                    .willReturn(List.of(template(1L, true), template(2L, false)));
            ArgumentCaptor<PromptTemplate> captor = ArgumentCaptor.forClass(PromptTemplate.class);

            // when
            promptTemplateService.toggleTemplateActive(2L);

            // then
            verify(promptTemplateRepository, times(2)).save(captor.capture());
            assertThat(captor.getAllValues()).filteredOn(PromptTemplate::getActive)
                    .extracting(PromptTemplate::getId).containsExactly(2L);
        }

        @Test
        @DisplayName("활성 템플릿이 없으면 생성 작업을 시작할 수 없다는 예외가 발생한다")
        void getActiveTemplate_throwsWhenNone() {
            // given
            given(promptTemplateRepository.findTopByActiveTrueAndDeletedFalseOrderByUpdatedAtDesc()).willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> promptTemplateService.getActiveTemplate())
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Nested
    @DisplayName("삭제")
    class Delete {

        @Test
        @DisplayName("비활성 템플릿은 소프트 삭제(deleted=true)된다")
        void softDeletesInactiveTemplate() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(2L)).willReturn(Optional.of(template(2L, false)));
            given(promptTemplateRepository.findAllByDeletedFalseOrderByUpdatedAtDesc())
                    .willReturn(List.of(template(1L, true), template(2L, false)));
            ArgumentCaptor<PromptTemplate> captor = ArgumentCaptor.forClass(PromptTemplate.class);

            // when
            promptTemplateService.deleteTemplate(2L);

            // then
            verify(promptTemplateRepository).save(captor.capture());
            assertThat(captor.getValue().getId()).isEqualTo(2L);
            assertThat(captor.getValue().getDeleted()).isTrue();
        }

        @Test
        @DisplayName("활성 템플릿은 삭제할 수 없다")
        void rejectsActiveTemplate() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(1L)).willReturn(Optional.of(template(1L, true)));

            // when & then
            assertThatThrownBy(() -> promptTemplateService.deleteTemplate(1L))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Active template cannot be deleted. Deactivate it first.");
            verify(promptTemplateRepository, never()).save(any());
        }

        @Test
        @DisplayName("마지막 남은 템플릿은 삭제할 수 없다")
        void rejectsLastTemplate() {
            // given
            given(promptTemplateRepository.findByIdAndDeletedFalse(1L)).willReturn(Optional.of(template(1L, false)));
            given(promptTemplateRepository.findAllByDeletedFalseOrderByUpdatedAtDesc()).willReturn(List.of(template(1L, false)));

            // when & then
            assertThatThrownBy(() -> promptTemplateService.deleteTemplate(1L))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("At least one prompt template must remain.");
        }
    }

    @Nested
    @DisplayName("기본 템플릿 보장")
    class EnsureDefault {

        @Test
        @DisplayName("남은 템플릿이 없으면 활성 기본 템플릿을 만든다")
        void createsDefaultWhenEmpty() {
            // given
            given(promptTemplateRepository.countByDeletedFalse()).willReturn(0L);
            given(promptTemplateRepository.findTopByOrderByIdDesc()).willReturn(Optional.of(template(7L, false)));
            ArgumentCaptor<PromptTemplate> captor = ArgumentCaptor.forClass(PromptTemplate.class);

            // when
            promptTemplateService.ensureDefaultTemplateExists();

            // then
            verify(promptTemplateRepository).save(captor.capture());
            assertThat(captor.getValue().getId()).isEqualTo(8L);
            assertThat(captor.getValue().getActive()).isTrue();
            assertThat(captor.getValue().getTemplateContent()).contains("${date}", "${category}", "${tone}", "${difficulty}");
        }

        @Test
        @DisplayName("템플릿이 하나라도 있으면 아무것도 하지 않는다")
        void doesNothingWhenTemplateExists() {
            // given
            given(promptTemplateRepository.countByDeletedFalse()).willReturn(1L);

            // when
            promptTemplateService.ensureDefaultTemplateExists();

            // then
            verify(promptTemplateRepository, never()).save(any());
        }
    }

    @Test
    @DisplayName("목록 조회는 저장소의 정렬 결과를 그대로 반환한다")
    void listQueriesDelegate() {
        // given
        List<PromptTemplate> templates = List.of(template(1L, true));
        given(promptTemplateRepository.findAllByDeletedFalseOrderByUpdatedAtDesc()).willReturn(templates);
        given(promptTemplateRepository.findAllByDeletedFalseOrderByActiveDescUpdatedAtDesc()).willReturn(templates);

        // when & then
        assertThat(promptTemplateService.findAllTemplates()).isEqualTo(templates);
        assertThat(promptTemplateService.findAllTemplatesForDisplay()).isEqualTo(templates);
    }

    private static PromptTemplate template(Long id, boolean active) {
        return PromptTemplate.builder()
                .id(id)
                .name("템플릿 " + id)
                .description("설명")
                .templateContent("내용 ${date}")
                .active(active)
                .deleted(false)
                .createdAt(CREATED_AT)
                .updatedAt(CREATED_AT)
                .build();
    }

    private static PromptTemplateForm form(Long id, String name, String description, String content) {
        PromptTemplateForm form = new PromptTemplateForm();
        form.setId(id);
        form.setName(name);
        form.setDescription(description);
        form.setTemplateContent(content);
        return form;
    }
}
