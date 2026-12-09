package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.ScheduleForm;
import com.dailydevinsight.admin.entity.GenerationSchedule;
import com.dailydevinsight.admin.repository.GenerationScheduleRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class GenerationScheduleServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 9, 7, 0);

    @Mock
    private GenerationScheduleRepository generationScheduleRepository;

    @InjectMocks
    private GenerationScheduleService generationScheduleService;

    @Test
    @DisplayName("저장된 설정이 없으면 비활성 기본 설정(Backend/실무형/중급)을 만든다")
    void createsDefaultSchedule() {
        // given
        given(generationScheduleRepository.findById(1L)).willReturn(Optional.empty());
        given(generationScheduleRepository.save(any(GenerationSchedule.class))).willAnswer(returnsFirstArg());

        // when
        GenerationSchedule schedule = generationScheduleService.getOrCreateSchedule();

        // then
        assertThat(schedule.getEnabled()).isFalse();
        assertThat(schedule.getCategory()).isEqualTo("Backend");
        assertThat(schedule.getTone()).isEqualTo("실무형");
        assertThat(schedule.getDifficulty()).isEqualTo("중급");
    }

    @Test
    @DisplayName("입력값의 앞뒤 공백을 제거해 저장하고 마지막 실행 시각은 유지한다")
    void updateSchedule_trimsAndKeepsLastExecution() {
        // given
        givenSchedule(schedule(false, "0 0 7 * * *", NOW.minusDays(1)));
        given(generationScheduleRepository.save(any(GenerationSchedule.class))).willAnswer(returnsFirstArg());

        // when
        GenerationSchedule saved = generationScheduleService.updateSchedule(
                form(true, " 0 0 6 * * * ", " Frontend ", " 친절 ", " 초급 "));

        // then
        assertThat(saved.getEnabled()).isTrue();
        assertThat(saved.getCronExpression()).isEqualTo("0 0 6 * * *");
        assertThat(saved.getCategory()).isEqualTo("Frontend");
        assertThat(saved.getTone()).isEqualTo("친절");
        assertThat(saved.getDifficulty()).isEqualTo("초급");
        assertThat(saved.getLastExecutedAt()).isEqualTo(NOW.minusDays(1));
    }

    @ParameterizedTest(name = "[{index}] {4}")
    @CsvSource(value = {
            "NULL, Backend, 실무형, 중급, Cron 표현식은 필수입니다.",
            "0 0 7 * * *, ' ', 실무형, 중급, 카테고리는 필수입니다.",
            "0 0 7 * * *, Backend, NULL, 중급, 톤은 필수입니다.",
            "0 0 7 * * *, Backend, 실무형, '', 난이도는 필수입니다."
    }, nullValues = "NULL")
    @DisplayName("필수값이 비어 있으면 저장하지 않는다")
    void updateSchedule_rejectsMissingField(String cron, String category, String tone, String difficulty, String message) {
        // when & then
        assertThatThrownBy(() -> generationScheduleService.updateSchedule(form(true, cron, category, tone, difficulty)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
        verify(generationScheduleRepository, never()).save(any());
    }

    @Test
    @DisplayName("Cron 표현식 형식이 잘못되면 저장하지 않는다")
    void updateSchedule_rejectsInvalidCron() {
        // when & then
        assertThatThrownBy(() -> generationScheduleService.updateSchedule(form(true, "* * *", "Backend", "실무형", "중급")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(generationScheduleRepository, never()).save(any());
    }

    @ParameterizedTest(name = "[{index}] enabled={0}, lastExecutedAt={1}, now={2} → {3}")
    @CsvSource(value = {
            "false, NULL, 2026-12-09T07:00:00, false",
            "true, NULL, 2026-12-09T06:59:59, false",
            "true, NULL, 2026-12-09T07:00:00, true",
            "true, 2026-12-09T07:00:00, 2026-12-09T12:00:00, false",
            "true, 2026-12-08T07:00:00, 2026-12-09T12:00:00, true"
    }, nullValues = "NULL")
    @DisplayName("활성 여부·마지막 실행 시각·현재 시각으로 실행 여부를 판단한다 (cron: 매일 07:00)")
    void isExecutionDue(boolean enabled, LocalDateTime lastExecutedAt, LocalDateTime now, boolean expected) {
        // given
        givenSchedule(schedule(enabled, "0 0 7 * * *", lastExecutedAt));

        // when & then
        assertThat(generationScheduleService.isExecutionDue(now)).isEqualTo(expected);
    }

    @Test
    @DisplayName("실행 완료를 기록하면 마지막 실행 시각만 바뀐다")
    void markExecuted() {
        // given
        GenerationSchedule existing = schedule(true, "0 0 7 * * *", null);
        givenSchedule(existing);
        ArgumentCaptor<GenerationSchedule> captor = ArgumentCaptor.forClass(GenerationSchedule.class);

        // when
        generationScheduleService.markExecuted(NOW);

        // then
        verify(generationScheduleRepository).save(captor.capture());
        assertThat(captor.getValue().getLastExecutedAt()).isEqualTo(NOW);
        assertThat(captor.getValue()).usingRecursiveComparison()
                .ignoringFields("lastExecutedAt", "updatedAt")
                .isEqualTo(existing);
    }

    private void givenSchedule(GenerationSchedule schedule) {
        given(generationScheduleRepository.findById(1L)).willReturn(Optional.of(schedule));
    }

    private static GenerationSchedule schedule(boolean enabled, String cron, LocalDateTime lastExecutedAt) {
        return GenerationSchedule.builder()
                .id(1L)
                .enabled(enabled)
                .allowDuplicate(false)
                .cronExpression(cron)
                .category("Backend")
                .tone("실무형")
                .difficulty("중급")
                .lastExecutedAt(lastExecutedAt)
                .updatedAt(NOW.minusDays(3))
                .build();
    }

    private static ScheduleForm form(boolean enabled, String cron, String category, String tone, String difficulty) {
        ScheduleForm form = new ScheduleForm();
        form.setEnabled(enabled);
        form.setAllowDuplicate(false);
        form.setCronExpression(cron);
        form.setCategory(category);
        form.setTone(tone);
        form.setDifficulty(difficulty);
        return form;
    }
}
