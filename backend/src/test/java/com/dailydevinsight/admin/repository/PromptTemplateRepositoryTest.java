package com.dailydevinsight.admin.repository;

import com.dailydevinsight.admin.entity.PromptTemplate;
import com.dailydevinsight.support.RepositoryTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@RepositoryTest
class PromptTemplateRepositoryTest {

    private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 9, 9, 0);

    @Autowired
    private PromptTemplateRepository promptTemplateRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("관리자 목록은 삭제된 템플릿을 빼고, 활성 템플릿을 맨 위에 둔 뒤 최근 수정순으로 정렬한다")
    void findAllForDisplay() {
        // given
        persistTemplate(1L, "오래된 비활성", false, false, BASE_TIME);
        persistTemplate(2L, "활성", true, false, BASE_TIME.minusDays(10));
        persistTemplate(3L, "최근 비활성", false, false, BASE_TIME.plusDays(1));
        persistTemplate(4L, "삭제됨", false, true, BASE_TIME.plusDays(2));

        // when & then
        assertThat(promptTemplateRepository.findAllByDeletedFalseOrderByActiveDescUpdatedAtDesc())
                .extracting(PromptTemplate::getName)
                .containsExactly("활성", "최근 비활성", "오래된 비활성");
        assertThat(promptTemplateRepository.countByDeletedFalse()).isEqualTo(3);
    }

    @Test
    @DisplayName("삭제된 템플릿은 활성 상태여도 활성 템플릿으로 조회되지 않는다")
    void activeTemplateExcludesDeleted() {
        // given
        persistTemplate(1L, "삭제된 활성", true, true, BASE_TIME.plusDays(1));
        persistTemplate(2L, "정상 활성", true, false, BASE_TIME);

        // when & then
        assertThat(promptTemplateRepository.findTopByActiveTrueAndDeletedFalseOrderByUpdatedAtDesc())
                .map(PromptTemplate::getName).contains("정상 활성");
        assertThat(promptTemplateRepository.findByIdAndDeletedFalse(1L)).isEmpty();
    }

    private void persistTemplate(Long id, String name, boolean active, boolean deleted, LocalDateTime updatedAt) {
        entityManager.persistAndFlush(PromptTemplate.builder()
                .id(id)
                .name(name)
                .templateContent("내용")
                .active(active)
                .deleted(deleted)
                .createdAt(BASE_TIME.minusDays(30))
                .updatedAt(updatedAt)
                .build());
    }
}
