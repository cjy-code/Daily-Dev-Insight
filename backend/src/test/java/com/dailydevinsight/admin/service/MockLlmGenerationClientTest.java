package com.dailydevinsight.admin.service;

import com.dailydevinsight.admin.dto.GeneratedDailyTrendResult;
import com.dailydevinsight.admin.dto.GeneratedKnowledgeResult;
import com.dailydevinsight.admin.dto.GeneratedWeeklyInsightResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 로컬 개발·통합 테스트에서 OpenAI 대신 쓰는 Mock 클라이언트가 실제 클라이언트와 같은 응답 계약을 지키는지 확인합니다.
 */
class MockLlmGenerationClientTest {

    private final MockLlmGenerationClient client = new MockLlmGenerationClient();

    @Test
    @DisplayName("일일 지식 Mock 결과는 제목·요약·본문이 모두 채워지고 요청 조건이 반영된다")
    void generateKnowledge_fillsRequiredFields() {
        // when
        GeneratedKnowledgeResult result = client.generateKnowledge(
                "프롬프트", LocalDate.of(2026, 12, 9), "Backend", "실무형", "중급");

        // then
        assertThat(result.getTitle()).isEqualTo("2026-12-09 Backend 핵심 인사이트");
        assertThat(result.getSummary()).contains("실무형", "중급");
        assertThat(result.getDetail()).contains("카테고리: Backend", "[프롬프트 스냅샷]\n프롬프트");
    }

    @Test
    @DisplayName("프롬프트 스냅샷은 앞 500자까지만 본문에 넣고, null 프롬프트도 처리한다")
    void generateKnowledge_truncatesPrompt() {
        // given
        String longPrompt = "가".repeat(600);

        // when
        String detail = client.generateKnowledge(longPrompt, LocalDate.now(), "c", "t", "d").getDetail();
        String detailWithoutPrompt = client.generateKnowledge(null, LocalDate.now(), "c", "t", "d").getDetail();

        // then
        assertThat(detail).endsWith("가".repeat(500)).doesNotContain("가".repeat(501));
        assertThat(detailWithoutPrompt).endsWith("[프롬프트 스냅샷]\n");
    }

    @Test
    @DisplayName("주간·일간 Mock 결과도 필수 필드를 채우고, 트렌드 키워드는 3개 이상이다")
    void weeklyAndDailyResultsSatisfyContract() {
        // when
        GeneratedWeeklyInsightResult weekly = client.generateWeeklyInsight("p", LocalDate.now().minusDays(6), LocalDate.now());
        GeneratedDailyTrendResult daily = client.generateDailyTrend("p", LocalDate.now());

        // then
        assertThat(weekly.getSummary()).isNotBlank();
        assertThat(weekly.getTrendAnalysis()).isNotBlank();
        assertThat(weekly.getDeveloperView()).isNotBlank();
        assertThat(daily.getKeywords()).hasSizeBetween(3, 5);
        assertThat(daily.getSummary()).isNotBlank();
    }
}
