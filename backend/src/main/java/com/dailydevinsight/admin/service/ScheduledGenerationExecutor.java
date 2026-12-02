package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.GenerationExecutionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledGenerationExecutor {

    private final GenerationScheduleService generationScheduleService;
    private final DailyTrendInsightService dailyTrendInsightService;
    private final DailyKnowledgeGenerationService dailyKnowledgeGenerationService;

    /**
     * @date 2026-04-15
     * @desc 매 분마다 예약 조건을 확인하고 일일 개발 지식 생성을 실행합니다.
     */
    @Scheduled(cron = "0 * * * * *")
    public void executeScheduledGeneration() {
        LocalDateTime now = LocalDateTime.now();
        if (!generationScheduleService.isExecutionDue(now)) {
            return;
        }

        // 실패해도 다음 예약까지 대기한다. LLM 호출 전에 기록해 매분 재시도로 비용이 늘지 않게 한다.
        generationScheduleService.markExecuted(now);

        try {
            dailyTrendInsightService.generateScheduledDailyTrend(LocalDate.now());
        } catch (Exception trendException) {
            log.warn("Scheduled daily trend generation failed: {}", trendException.getMessage());
        }

        GenerationExecutionResult executionResult = dailyKnowledgeGenerationService.executeScheduledGeneration(LocalDate.now());
        log.info(
                "Reserved generation executed at {} (success={}, errorCode={})",
                now,
                executionResult.isSuccess(),
                executionResult.getErrorCode()
        );
    }
}
