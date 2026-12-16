package com.dailydevinsight.service;

import com.dailydevinsight.entity.DailyKnowledge;
import com.dailydevinsight.repository.DailyKnowledgeRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class DailyKnowledgeServiceTest {

    /**
     * @date 2026-12-07
     * @desc TOP10은 기간 조건 없이 전체 조회수 순으로 조회하는지 검증합니다.
     */
    @Test
    void findHotKnowledgeTop10_ShouldQueryAllPeriodsByViewCount() {
        DailyKnowledgeRepository repository = mock(DailyKnowledgeRepository.class);
        DailyKnowledgeService service = new DailyKnowledgeService(repository);
        List<DailyKnowledge> expected = List.of(DailyKnowledge.builder().id(1L).build());

        when(repository.findTop10ByOrderByViewCountDescIdDesc()).thenReturn(expected);

        assertThat(service.findHotKnowledgeTop10()).isSameAs(expected);
        verify(repository).findTop10ByOrderByViewCountDescIdDesc();
        verifyNoMoreInteractions(repository);
    }

    /**
     * @date 2026-04-22
     * @desc TOP5 조회 시 주간 종료일이 오늘 이후면 오늘 날짜로 보정되는지 검증합니다.
     */
    @Test
    void findWeeklyHotKnowledgeTop5_ShouldClampWeekEndToToday() {
        DailyKnowledgeRepository repository = mock(DailyKnowledgeRepository.class);
        DailyKnowledgeService service = new DailyKnowledgeService(repository);

        LocalDate today = LocalDate.now();
        LocalDate futureReferenceDate = today.plusDays(5);
        LocalDate weekStart = futureReferenceDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));

        when(repository.findTop5ByKnowledgeDateBetweenOrderByViewCountDescIdDesc(weekStart, today))
                .thenReturn(Collections.emptyList());

        service.findWeeklyHotKnowledgeTop5(futureReferenceDate);

        verify(repository).findTop5ByKnowledgeDateBetweenOrderByViewCountDescIdDesc(weekStart, today);
    }
}
