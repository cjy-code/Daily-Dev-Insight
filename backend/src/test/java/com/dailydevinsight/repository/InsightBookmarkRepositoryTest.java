package com.dailydevinsight.repository;

import com.dailydevinsight.entity.InsightBookmark;
import com.dailydevinsight.repository.InsightBookmarkRepository.BookmarkSummaryProjection;
import com.dailydevinsight.support.RepositoryTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;

import static com.dailydevinsight.fixture.ContentFixtures.bookmark;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@RepositoryTest
class InsightBookmarkRepositoryTest {

    private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 9, 9, 0);

    @Autowired
    private InsightBookmarkRepository insightBookmarkRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("[@Query] 북마크 많은 콘텐츠를 (타입, ID)별로 묶어 개수 내림차순으로 조회하고 Pageable로 개수를 제한한다")
    void findTopBookmarkedContents() {
        // given: KNOWLEDGE 1 = 3명, NEWS 1 = 2명, KNOWLEDGE 2 = 1명 (같은 ID라도 타입이 다르면 다른 콘텐츠)
        persist("KNOWLEDGE", 1L, 1L);
        persist("KNOWLEDGE", 1L, 2L);
        persist("KNOWLEDGE", 1L, 3L);
        persist("NEWS", 1L, 1L);
        persist("NEWS", 1L, 2L);
        persist("KNOWLEDGE", 2L, 1L);

        // when
        List<BookmarkSummaryProjection> top2 = insightBookmarkRepository.findTopBookmarkedContents(PageRequest.of(0, 2));

        // then
        assertThat(top2)
                .extracting(BookmarkSummaryProjection::getContentType, BookmarkSummaryProjection::getContentId,
                        BookmarkSummaryProjection::getBookmarkCount)
                .containsExactly(tuple("KNOWLEDGE", 1L, 3L), tuple("NEWS", 1L, 2L));
    }

    @Test
    @DisplayName("[@Query] 북마크한 사용자 수는 중복 없이 센다")
    void countDistinctUserId() {
        // given
        persist("KNOWLEDGE", 1L, 1L);
        persist("KNOWLEDGE", 2L, 1L);
        persist("NEWS", 3L, 2L);

        // when & then
        assertThat(insightBookmarkRepository.countDistinctUserId()).isEqualTo(2);
    }

    @Test
    @DisplayName("[@Query] 북마크가 없으면 집계 결과는 비어 있고 사용자 수는 0이다")
    void emptyAggregation() {
        assertThat(insightBookmarkRepository.findTopBookmarkedContents(PageRequest.of(0, 5))).isEmpty();
        assertThat(insightBookmarkRepository.countDistinctUserId()).isZero();
    }

    @Test
    @DisplayName("마이페이지 북마크 목록은 해당 사용자 것만 최신순으로 페이징한다")
    void findByUserIdOrderByCreatedAtDesc() {
        // given
        persistAt("KNOWLEDGE", 1L, 7L, BASE_TIME);
        persistAt("NEWS", 2L, 7L, BASE_TIME.plusHours(1));
        persistAt("NEWS", 3L, 8L, BASE_TIME.plusHours(2));

        // when
        Page<InsightBookmark> page = insightBookmarkRepository.findByUserIdOrderByCreatedAtDescIdDesc(7L, PageRequest.of(0, 10));

        // then
        assertThat(page.getContent()).extracting(InsightBookmark::getContentId).containsExactly(2L, 1L);
    }

    @Test
    @DisplayName("회원 탈퇴 시 해당 사용자의 북마크만 삭제한다")
    void deleteByUserId() {
        // given
        persist("KNOWLEDGE", 1L, 7L);
        persist("KNOWLEDGE", 1L, 8L);

        // when
        insightBookmarkRepository.deleteByUserId(7L);
        entityManager.flush();

        // then
        assertThat(insightBookmarkRepository.countByContentTypeAndContentId("KNOWLEDGE", 1L)).isEqualTo(1);
        assertThat(insightBookmarkRepository.findByContentTypeAndContentIdAndUserId("KNOWLEDGE", 1L, 8L)).isPresent();
    }

    private void persist(String contentType, Long contentId, Long userId) {
        persistAt(contentType, contentId, userId, BASE_TIME);
    }

    private void persistAt(String contentType, Long contentId, Long userId, LocalDateTime createdAt) {
        entityManager.persist(bookmark(contentType, contentId, userId, createdAt));
        entityManager.flush();
    }
}
