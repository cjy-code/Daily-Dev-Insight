package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.GenerationExecutionResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledGenerationExecutorTest {

    /**
     * @date 2026-08-13
     * @desc 트렌드 생성 예외가 발생해도 지식 생성과 성공 시각 기록을 계속 수행하는지 검증합니다.
     */
    @Test
    @DisplayName("트렌드 생성 예외가 발생해도 지식 생성과 성공 시각 기록을 계속 수행한다")
    void executeScheduledGeneration_ShouldContinueKnowledgeGenerationWhenTrendFails() {
        GenerationScheduleService scheduleService = mock(GenerationScheduleService.class);
        DailyTrendInsightService trendService = mock(DailyTrendInsightService.class);
        DailyKnowledgeGenerationService knowledgeService = mock(DailyKnowledgeGenerationService.class);
        ScheduledGenerationExecutor executor = new ScheduledGenerationExecutor(
                scheduleService,
                trendService,
                knowledgeService
        );
        when(scheduleService.isExecutionDue(any(LocalDateTime.class))).thenReturn(true);
        when(trendService.generateScheduledDailyTrend(any(LocalDate.class)))
                .thenThrow(new IllegalStateException("트렌드 실패"));
        when(knowledgeService.executeScheduledGeneration(any(LocalDate.class)))
                .thenReturn(createExecutionResult(true));

        executor.executeScheduledGeneration();

        verify(knowledgeService).executeScheduledGeneration(any(LocalDate.class));
        verify(scheduleService).markExecuted(any(LocalDateTime.class));
    }

    /**
     * @date 2026-08-13
     * @desc 트렌드 생성 성공과 무관하게 지식 생성이 실패해도 실행 시각을 기록하는지 검증합니다.
     */
    @Test
    @DisplayName("트렌드 생성 성공과 무관하게 지식 생성이 실패해도 실행 시각을 기록한다")
    void executeScheduledGeneration_ShouldMarkExecutedWhenKnowledgeFailsAfterTrendSuccess() {
        GenerationScheduleService scheduleService = mock(GenerationScheduleService.class);
        DailyTrendInsightService trendService = mock(DailyTrendInsightService.class);
        DailyKnowledgeGenerationService knowledgeService = mock(DailyKnowledgeGenerationService.class);
        ScheduledGenerationExecutor executor = new ScheduledGenerationExecutor(
                scheduleService,
                trendService,
                knowledgeService
        );
        when(scheduleService.isExecutionDue(any(LocalDateTime.class))).thenReturn(true);
        when(knowledgeService.executeScheduledGeneration(any(LocalDate.class)))
                .thenReturn(createExecutionResult(false));

        executor.executeScheduledGeneration();

        verify(trendService).generateScheduledDailyTrend(any(LocalDate.class));
        verify(scheduleService).markExecuted(any(LocalDateTime.class));
    }

    /**
     * @date 2026-08-13
     * @desc 트렌드와 지식 생성 모두 실패해도 실행 시각을 기록해 재시도를 막는지 검증합니다.
     */
    @Test
    @DisplayName("트렌드와 지식 생성 모두 실패해도 실행 시각을 기록해 재시도를 막는다")
    void executeScheduledGeneration_ShouldMarkExecutedWhenTrendAndKnowledgeBothFail() {
        GenerationScheduleService scheduleService = mock(GenerationScheduleService.class);
        DailyTrendInsightService trendService = mock(DailyTrendInsightService.class);
        DailyKnowledgeGenerationService knowledgeService = mock(DailyKnowledgeGenerationService.class);
        ScheduledGenerationExecutor executor = new ScheduledGenerationExecutor(
                scheduleService,
                trendService,
                knowledgeService
        );
        when(scheduleService.isExecutionDue(any(LocalDateTime.class))).thenReturn(true);
        when(trendService.generateScheduledDailyTrend(any(LocalDate.class)))
                .thenThrow(new IllegalStateException("트렌드 실패"));
        when(knowledgeService.executeScheduledGeneration(any(LocalDate.class)))
                .thenReturn(createExecutionResult(false));

        executor.executeScheduledGeneration();

        verify(knowledgeService).executeScheduledGeneration(any(LocalDate.class));
        verify(scheduleService).markExecuted(any(LocalDateTime.class));
    }

    /**
     * @date 2026-12-02
     * @desc 지식 생성이 예외를 던져도 LLM 호출 전에 실행 시각이 기록되는지 검증합니다.
     */
    @Test
    @DisplayName("지식 생성이 예외를 던져도 LLM 호출 전에 실행 시각이 기록된다")
    void executeScheduledGeneration_ShouldMarkExecutedBeforeKnowledgeThrows() {
        GenerationScheduleService scheduleService = mock(GenerationScheduleService.class);
        DailyTrendInsightService trendService = mock(DailyTrendInsightService.class);
        DailyKnowledgeGenerationService knowledgeService = mock(DailyKnowledgeGenerationService.class);
        ScheduledGenerationExecutor executor = new ScheduledGenerationExecutor(scheduleService, trendService, knowledgeService);
        when(scheduleService.isExecutionDue(any(LocalDateTime.class))).thenReturn(true);
        when(knowledgeService.executeScheduledGeneration(any(LocalDate.class))).thenThrow(new IllegalStateException("지식 실패"));

        assertThrows(IllegalStateException.class, executor::executeScheduledGeneration);

        InOrder order = inOrder(scheduleService, trendService, knowledgeService);
        order.verify(scheduleService).markExecuted(any(LocalDateTime.class));
        order.verify(trendService).generateScheduledDailyTrend(any(LocalDate.class));
        order.verify(knowledgeService).executeScheduledGeneration(any(LocalDate.class));
    }

    /**
     * @date 2026-08-13
     * @desc 지정 성공 상태를 가진 예약 지식 생성 결과를 생성합니다.
     */
    private GenerationExecutionResult createExecutionResult(boolean success) {
        return GenerationExecutionResult.builder()
                .success(success)
                .errorCode(success ? null : "failed")
                .message(success ? "성공" : "실패")
                .build();
    }
}
