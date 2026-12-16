package com.dailydevinsight.repository;

import com.dailydevinsight.entity.TechNews;
import com.dailydevinsight.support.RepositoryTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.time.LocalDate;
import java.util.List;

import static com.dailydevinsight.fixture.ContentFixtures.news;
import static org.assertj.core.api.Assertions.assertThat;

@RepositoryTest
class TechNewsRepositoryTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 9);

    @Autowired
    private TechNewsRepository techNewsRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("[@Query] 뉴스가 없으면 조회수 합계는 0이고, 있으면 전체를 합산한다")
    void sumViewCount() {
        assertThat(techNewsRepository.sumViewCount()).isZero();

        // given
        persist(news(1L, DATE, "a", "https://e.com/1", 3));
        persist(news(2L, DATE, "b", "https://e.com/2", 4));

        // when & then
        assertThat(techNewsRepository.sumViewCount()).isEqualTo(7L);
    }

    @Test
    @DisplayName("[@Query] 조회수 증가는 대상 뉴스만 1 올린다")
    void incrementViewCount() {
        // given
        persist(news(1L, DATE, "a", "https://e.com/1", 3));
        persist(news(2L, DATE, "b", "https://e.com/2", 3));

        // when
        int updatedRows = techNewsRepository.incrementViewCount(1L);
        entityManager.clear();

        // then
        assertThat(updatedRows).isEqualTo(1);
        assertThat(techNewsRepository.findById(1L).orElseThrow().getViewCount()).isEqualTo(4L);
        assertThat(techNewsRepository.findById(2L).orElseThrow().getViewCount()).isEqualTo(3L);
        assertThat(techNewsRepository.incrementViewCount(404L)).isZero();
    }

    @Test
    @DisplayName("중복 수집 방지: URL 존재 여부와 URL 목록으로 이미 저장된 뉴스를 찾는다")
    void findExistingUrls() {
        // given
        persist(news(1L, DATE, "a", "https://e.com/1", 0));
        persist(news(2L, DATE, "b", "https://e.com/2", 0));

        // when & then
        assertThat(techNewsRepository.existsByUrl("https://e.com/1")).isTrue();
        assertThat(techNewsRepository.existsByUrl("https://e.com/404")).isFalse();
        assertThat(techNewsRepository.findByUrlIn(List.of("https://e.com/2", "https://e.com/3")))
                .extracting(TechNews::getId).containsExactly(2L);
    }

    @Test
    @DisplayName("날짜별 뉴스는 ID 역순, 기간 뉴스는 날짜 역순으로 조회한다")
    void findByDate() {
        // given
        persist(news(1L, DATE, "오늘-1", "https://e.com/1", 0));
        persist(news(2L, DATE, "오늘-2", "https://e.com/2", 0));
        persist(news(3L, DATE.minusDays(1), "어제", "https://e.com/3", 0));
        persist(news(4L, DATE.minusDays(5), "범위 밖", "https://e.com/4", 0));

        // when & then
        assertThat(techNewsRepository.findByNewsDateOrderByIdDesc(DATE)).extracting(TechNews::getId).containsExactly(2L, 1L);
        assertThat(techNewsRepository.findByNewsDateBetweenOrderByNewsDateDescIdDesc(DATE.minusDays(1), DATE))
                .extracting(TechNews::getId).containsExactly(2L, 1L, 3L);
        assertThat(techNewsRepository.findTopByOrderByIdDesc()).map(TechNews::getId).contains(4L);
    }

    private void persist(TechNews news) {
        entityManager.persistAndFlush(news);
    }
}
