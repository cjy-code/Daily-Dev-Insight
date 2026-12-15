package com.dailydevinsight.repository;

import com.dailydevinsight.entity.DailyKnowledge;
import com.dailydevinsight.support.RepositoryTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@RepositoryTest
class DailyKnowledgeRepositoryTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);

    @Autowired
    private DailyKnowledgeRepository dailyKnowledgeRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("[@Query] 게시물이 없으면 조회수 합계는 null이 아니라 0이다 (coalesce)")
    void sumViewCount_returnsZeroWhenEmpty() {
        assertThat(dailyKnowledgeRepository.sumViewCount()).isZero();
    }

    @Test
    @DisplayName("[@Query] 전체 게시물의 조회수를 합산한다")
    void sumViewCount() {
        // given
        persist(MONDAY, "A", 10L);
        persist(MONDAY, "B", 0L);
        persist(MONDAY, "C", 5L);

        // when & then
        assertThat(dailyKnowledgeRepository.sumViewCount()).isEqualTo(15L);
    }

    @Test
    @DisplayName("[@Query] 조회수 증가는 대상 게시물만 1 올리고, 갱신된 행 수를 반환한다")
    void incrementViewCount() {
        // given
        DailyKnowledge target = persist(MONDAY, "A", 0L);
        DailyKnowledge other = persist(MONDAY, "B", 7L);

        // when
        int updatedRows = dailyKnowledgeRepository.incrementViewCount(target.getId());
        entityManager.clear(); // 벌크 UPDATE는 영속성 컨텍스트를 거치지 않으므로 다시 읽는다

        // then
        assertThat(updatedRows).isEqualTo(1);
        assertThat(dailyKnowledgeRepository.findById(target.getId()).orElseThrow().getViewCount()).isEqualTo(1L);
        assertThat(dailyKnowledgeRepository.findById(other.getId()).orElseThrow().getViewCount()).isEqualTo(7L);
    }

    @Test
    @DisplayName("[@Query] 존재하지 않는 ID의 조회수 증가는 0을 반환한다 (서비스에서 404 판단 근거)")
    void incrementViewCount_missingId() {
        assertThat(dailyKnowledgeRepository.incrementViewCount(999_999L)).isZero();
    }

    @Test
    @DisplayName("주간 TOP5는 기간 양 끝 날짜를 포함하고, 조회수가 같으면 ID가 큰 순서로 정렬한다")
    void findTop5ByKnowledgeDateBetween_ordersAndBounds() {
        // given
        DailyKnowledge first = persist(MONDAY, "월요일", 30L);
        DailyKnowledge tieOld = persist(MONDAY.plusDays(1), "동률-먼저", 20L);
        DailyKnowledge tieNew = persist(MONDAY.plusDays(2), "동률-나중", 20L);
        DailyKnowledge sunday = persist(MONDAY.plusDays(6), "일요일", 1L);
        persist(MONDAY.minusDays(1), "지난주", 999L);
        persist(MONDAY.plusDays(7), "다음주", 999L);

        // when
        List<DailyKnowledge> top5 = dailyKnowledgeRepository
                .findTop5ByKnowledgeDateBetweenOrderByViewCountDescIdDesc(MONDAY, MONDAY.plusDays(6));

        // then
        assertThat(top5).extracting(DailyKnowledge::getId)
                .containsExactly(first.getId(), tieNew.getId(), tieOld.getId(), sunday.getId());
    }

    @Test
    @DisplayName("주간 TOP5는 최대 5건만 반환한다")
    void findTop5_limitsToFive() {
        // given
        for (int i = 0; i < 7; i++) {
            persist(MONDAY, "글" + i, (long) i);
        }

        // when & then
        assertThat(dailyKnowledgeRepository.findTop5ByKnowledgeDateBetweenOrderByViewCountDescIdDesc(MONDAY, MONDAY))
                .hasSize(5)
                .extracting(DailyKnowledge::getViewCount)
                .containsExactly(6L, 5L, 4L, 3L, 2L);
    }

    @Test
    @DisplayName("관리자 목록은 날짜 최신순으로 페이징하고 전체 개수를 함께 돌려준다")
    void findAllByOrderByKnowledgeDateDescIdDesc_pages() {
        // given
        persist(MONDAY, "1", 0L);
        persist(MONDAY.plusDays(1), "2", 0L);
        persist(MONDAY.plusDays(2), "3", 0L);

        // when
        Page<DailyKnowledge> secondPage = dailyKnowledgeRepository.findAllByOrderByKnowledgeDateDescIdDesc(PageRequest.of(1, 2));

        // then
        assertThat(secondPage.getTotalElements()).isEqualTo(3);
        assertThat(secondPage.getContent()).extracting(DailyKnowledge::getTitle).containsExactly("1");
    }

    @Test
    @DisplayName("특정 날짜의 게시물 수와 최신 게시물을 조회한다")
    void countAndFindLatestByDate() {
        // given
        persist(MONDAY, "먼저", 0L);
        DailyKnowledge latest = persist(MONDAY, "나중", 0L);

        // when & then
        assertThat(dailyKnowledgeRepository.countByKnowledgeDate(MONDAY)).isEqualTo(2);
        assertThat(dailyKnowledgeRepository.countByKnowledgeDate(MONDAY.plusDays(1))).isZero();
        assertThat(dailyKnowledgeRepository.findTopByKnowledgeDateOrderByIdDesc(MONDAY)).contains(latest);
    }

    private DailyKnowledge persist(LocalDate date, String title, Long viewCount) {
        return entityManager.persistFlushFind(DailyKnowledge.builder()
                .knowledgeDate(date)
                .category("Backend")
                .title(title)
                .summary(title + " 요약")
                .detail("본문")
                .viewCount(viewCount)
                .createdAt(date.atStartOfDay())
                .build());
    }
}
