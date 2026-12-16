package com.dailydevinsight.admin.repository;

import com.dailydevinsight.admin.entity.GenerationHistory;
import com.dailydevinsight.support.RepositoryTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@RepositoryTest
class GenerationHistoryRepositoryTest {

    @Autowired
    private GenerationHistoryRepository generationHistoryRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("[@Query] 지식 게시물을 삭제할 때 그 게시물을 참조하는 이력의 참조만 해제하고 이력은 남긴다")
    void clearCreatedKnowledgeId() {
        // given
        GenerationHistory target = persistHistory("SUCCESS", 10L);
        GenerationHistory other = persistHistory("SUCCESS", 11L);

        // when
        generationHistoryRepository.clearCreatedKnowledgeId(10L);
        entityManager.clear();

        // then
        assertThat(generationHistoryRepository.findById(target.getId()).orElseThrow().getCreatedKnowledgeId()).isNull();
        assertThat(generationHistoryRepository.findById(other.getId()).orElseThrow().getCreatedKnowledgeId()).isEqualTo(11L);
        assertThat(generationHistoryRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("상태별 이력 개수를 센다")
    void countByStatus() {
        // given
        persistHistory("SUCCESS", 1L);
        persistHistory("FAILED", null);
        persistHistory("FAILED", null);

        // when & then
        assertThat(generationHistoryRepository.countByStatus("FAILED")).isEqualTo(2);
        assertThat(generationHistoryRepository.countByStatus("SKIPPED")).isZero();
    }

    private GenerationHistory persistHistory(String status, Long createdKnowledgeId) {
        return entityManager.persistFlushFind(GenerationHistory.builder()
                .triggerType("MANUAL")
                .targetDate(LocalDate.of(2026, 12, 9))
                .status(status)
                .createdKnowledgeId(createdKnowledgeId)
                .title("제목")
                .createdAt(LocalDateTime.of(2026, 12, 9, 9, 0))
                .build());
    }
}
