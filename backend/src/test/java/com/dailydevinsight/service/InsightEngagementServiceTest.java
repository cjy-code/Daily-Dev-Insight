package com.dailydevinsight.service;

import com.dailydevinsight.dto.InsightDetailResponseDTO;
import com.dailydevinsight.dto.InsightToggleResponseDTO;
import com.dailydevinsight.entity.InsightBookmark;
import com.dailydevinsight.entity.InsightComment;
import com.dailydevinsight.entity.InsightLike;
import com.dailydevinsight.fixture.UserFixtures;
import com.dailydevinsight.repository.DailyKnowledgeRepository;
import com.dailydevinsight.repository.InsightBookmarkRepository;
import com.dailydevinsight.repository.InsightCommentRepository;
import com.dailydevinsight.repository.InsightLikeRepository;
import com.dailydevinsight.repository.TechNewsRepository;
import com.dailydevinsight.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Optional;

import static com.dailydevinsight.fixture.ContentFixtures.knowledge;
import static com.dailydevinsight.fixture.ContentFixtures.news;
import static com.dailydevinsight.fixture.UserFixtures.LOGIN_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 인사이트 상세의 좋아요·북마크 토글, 댓글 삭제 권한, 조회수 증가를 검증합니다.
 * (댓글 계층 구성은 기존 InsightDetailServiceTest에서 다룹니다)
 */
@ExtendWith(MockitoExtension.class)
class InsightEngagementServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long KNOWLEDGE_ID = 10L;
    private static final Long NEWS_ID = 20L;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 9);

    @Mock
    private DailyKnowledgeRepository dailyKnowledgeRepository;
    @Mock
    private TechNewsRepository techNewsRepository;
    @Mock
    private InsightLikeRepository insightLikeRepository;
    @Mock
    private InsightBookmarkRepository insightBookmarkRepository;
    @Mock
    private InsightCommentRepository insightCommentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CacheManager cacheManager;
    @Mock
    private MarkdownRenderService markdownRenderService;

    @InjectMocks
    private InsightDetailService insightDetailService;

    @Nested
    @DisplayName("좋아요 토글")
    class ToggleLike {

        @Test
        @DisplayName("좋아요하지 않은 콘텐츠면 좋아요를 저장하고 active=true와 최신 개수를 반환한다")
        void addsLike() {
            // given
            givenLoginUser();
            givenKnowledgeExists();
            given(insightLikeRepository.findByContentTypeAndContentIdAndUserId("KNOWLEDGE", KNOWLEDGE_ID, USER_ID))
                    .willReturn(Optional.empty());
            given(insightLikeRepository.countByContentTypeAndContentId("KNOWLEDGE", KNOWLEDGE_ID)).willReturn(4L);
            ArgumentCaptor<InsightLike> captor = ArgumentCaptor.forClass(InsightLike.class);

            // when
            InsightToggleResponseDTO response = insightDetailService.toggleLike("knowledge", KNOWLEDGE_ID, LOGIN_ID);

            // then
            assertThat(response.isActive()).isTrue();
            assertThat(response.getCount()).isEqualTo(4L);
            verify(insightLikeRepository).save(captor.capture());
            assertThat(captor.getValue().getContentType()).isEqualTo("KNOWLEDGE");
            assertThat(captor.getValue().getUserId()).isEqualTo(USER_ID);
        }

        @Test
        @DisplayName("이미 좋아요한 콘텐츠면 좋아요를 취소하고 active=false를 반환한다")
        void removesLike() {
            // given
            InsightLike existing = InsightLike.builder().id(5L).contentType("NEWS").contentId(NEWS_ID).userId(USER_ID).build();
            givenLoginUser();
            given(techNewsRepository.findById(NEWS_ID)).willReturn(Optional.of(news(NEWS_ID, DATE, "뉴스", "https://e.com", 0)));
            given(insightLikeRepository.findByContentTypeAndContentIdAndUserId("NEWS", NEWS_ID, USER_ID))
                    .willReturn(Optional.of(existing));
            given(insightLikeRepository.countByContentTypeAndContentId("NEWS", NEWS_ID)).willReturn(0L);

            // when
            InsightToggleResponseDTO response = insightDetailService.toggleLike("news", NEWS_ID, LOGIN_ID);

            // then
            assertThat(response.isActive()).isFalse();
            assertThat(response.getCount()).isZero();
            verify(insightLikeRepository).delete(existing);
            verify(insightLikeRepository, never()).save(any());
        }

        @Test
        @DisplayName("존재하지 않는 콘텐츠에는 좋아요할 수 없다 (404)")
        void rejectsMissingContent() {
            // given
            givenLoginUser();
            given(dailyKnowledgeRepository.findById(404L)).willReturn(Optional.empty());

            // when & then
            assertStatus(() -> insightDetailService.toggleLike("knowledge", 404L, LOGIN_ID), HttpStatus.NOT_FOUND);
            verify(insightLikeRepository, never()).save(any());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"  "})
        @DisplayName("로그인하지 않았으면 401로 거부한다")
        void rejectsAnonymous(String loginUserId) {
            assertStatus(() -> insightDetailService.toggleLike("knowledge", KNOWLEDGE_ID, loginUserId), HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("로그인 아이디에 해당하는 사용자가 없으면 401로 거부한다")
        void rejectsUnknownUser() {
            // given
            given(userRepository.findByUserId("ghost")).willReturn(Optional.empty());

            // when & then
            assertStatus(() -> insightDetailService.toggleLike("knowledge", KNOWLEDGE_ID, "ghost"), HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("지원하지 않는 콘텐츠 타입이면 400으로 거부한다")
        void rejectsUnknownType() {
            assertStatus(() -> insightDetailService.toggleLike("video", KNOWLEDGE_ID, LOGIN_ID), HttpStatus.BAD_REQUEST);
        }
    }

    @Nested
    @DisplayName("북마크 토글")
    class ToggleBookmark {

        @Test
        @DisplayName("북마크가 없으면 추가하고, 있으면 삭제한다")
        void togglesBookmark() {
            // given
            InsightBookmark existing = InsightBookmark.builder().id(3L).build();
            givenLoginUser();
            givenKnowledgeExists();
            given(insightBookmarkRepository.findByContentTypeAndContentIdAndUserId("KNOWLEDGE", KNOWLEDGE_ID, USER_ID))
                    .willReturn(Optional.empty(), Optional.of(existing));
            given(insightBookmarkRepository.countByContentTypeAndContentId("KNOWLEDGE", KNOWLEDGE_ID)).willReturn(1L, 0L);

            // when
            InsightToggleResponseDTO added = insightDetailService.toggleBookmark("knowledge", KNOWLEDGE_ID, LOGIN_ID);
            InsightToggleResponseDTO removed = insightDetailService.toggleBookmark("knowledge", KNOWLEDGE_ID, LOGIN_ID);

            // then
            assertThat(added.isActive()).isTrue();
            assertThat(added.getCount()).isEqualTo(1L);
            assertThat(removed.isActive()).isFalse();
            assertThat(removed.getCount()).isZero();
            verify(insightBookmarkRepository).save(any(InsightBookmark.class));
            verify(insightBookmarkRepository).delete(existing);
        }
    }

    @Nested
    @DisplayName("댓글 삭제")
    class DeleteComment {

        @Test
        @DisplayName("본인 댓글이면 소프트 삭제(isDeleted=1)한다")
        void softDeletesOwnComment() {
            // given
            InsightComment comment = comment(USER_ID);
            givenLoginUser();
            givenKnowledgeExists();
            given(insightCommentRepository.findByIdAndContentTypeAndContentIdAndIsDeleted(100L, "KNOWLEDGE", KNOWLEDGE_ID, 0))
                    .willReturn(Optional.of(comment));

            // when
            InsightDetailResponseDTO response = insightDetailService.deleteComment("knowledge", KNOWLEDGE_ID, 100L, LOGIN_ID);

            // then
            assertThat(comment.getIsDeleted()).isEqualTo(1);
            verify(insightCommentRepository).save(comment);
            assertThat(response).isNotNull();
        }

        @Test
        @DisplayName("다른 사람의 댓글은 삭제할 수 없다 (403)")
        void rejectsOthersComment() {
            // given
            InsightComment othersComment = comment(2L);
            givenLoginUser();
            givenKnowledgeExists();
            given(insightCommentRepository.findByIdAndContentTypeAndContentIdAndIsDeleted(100L, "KNOWLEDGE", KNOWLEDGE_ID, 0))
                    .willReturn(Optional.of(othersComment));

            // when & then
            assertStatus(() -> insightDetailService.deleteComment("knowledge", KNOWLEDGE_ID, 100L, LOGIN_ID), HttpStatus.FORBIDDEN);
            assertThat(othersComment.getIsDeleted()).isZero();
            verify(insightCommentRepository, never()).save(any());
        }

        @Test
        @DisplayName("이미 삭제됐거나 없는 댓글이면 400으로 거부한다")
        void rejectsMissingComment() {
            // given
            givenLoginUser();
            givenKnowledgeExists();
            given(insightCommentRepository.findByIdAndContentTypeAndContentIdAndIsDeleted(100L, "KNOWLEDGE", KNOWLEDGE_ID, 0))
                    .willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> insightDetailService.deleteComment("knowledge", KNOWLEDGE_ID, 100L, LOGIN_ID))
                    .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(exception.getReason()).isEqualTo("이미 삭제되었거나 존재하지 않는 댓글입니다.");
                    });
        }

        private InsightComment comment(Long writerId) {
            return InsightComment.builder()
                    .id(100L)
                    .contentType("KNOWLEDGE")
                    .contentId(KNOWLEDGE_ID)
                    .userId(writerId)
                    .content("댓글")
                    .isDeleted(0)
                    .build();
        }
    }

    @Nested
    @DisplayName("상세 조회와 조회수")
    class ViewCount {

        @Test
        @DisplayName("조회수 증가를 요청하면 DB 조회수를 1 올리고 참여 지표 캐시를 비운다")
        void incrementsViewCountAndClearsCache() {
            // given
            Cache engagementCache = org.mockito.Mockito.mock(Cache.class);
            givenLoginUser();
            given(techNewsRepository.incrementViewCount(NEWS_ID)).willReturn(1);
            given(cacheManager.getCache(any())).willReturn(engagementCache);
            given(techNewsRepository.findById(NEWS_ID))
                    .willReturn(Optional.of(news(NEWS_ID, DATE, "뉴스 제목", "https://example.com/n", 41)));

            // when
            InsightDetailResponseDTO response = insightDetailService.getInsightDetail("news", NEWS_ID, LOGIN_ID, true);

            // then
            verify(techNewsRepository).incrementViewCount(NEWS_ID);
            verify(engagementCache).clear();
            assertThat(response.getTitle()).isEqualTo("뉴스 제목");
        }

        @Test
        @DisplayName("조회수 증가 없이 조회하면 UPDATE 쿼리를 실행하지 않는다")
        void skipsIncrement() {
            // given
            givenLoginUser();
            givenKnowledgeExists();

            // when
            insightDetailService.getInsightDetail("knowledge", KNOWLEDGE_ID, LOGIN_ID, false);

            // then
            verify(dailyKnowledgeRepository, never()).incrementViewCount(anyLong());
        }

        @Test
        @DisplayName("조회수를 올릴 대상 행이 없으면 404로 거부한다")
        void rejectsWhenNoRowUpdated() {
            // given
            givenLoginUser();
            given(dailyKnowledgeRepository.incrementViewCount(404L)).willReturn(0);

            // when & then
            assertStatus(() -> insightDetailService.getInsightDetail("knowledge", 404L, LOGIN_ID, true), HttpStatus.NOT_FOUND);
        }
    }

    private void givenLoginUser() {
        given(userRepository.findByUserId(LOGIN_ID)).willReturn(Optional.of(UserFixtures.activeUser()));
    }

    private void givenKnowledgeExists() {
        given(dailyKnowledgeRepository.findById(KNOWLEDGE_ID)).willReturn(Optional.of(knowledge(KNOWLEDGE_ID, DATE, "지식", 0)));
    }

    private static void assertStatus(Runnable call, HttpStatus expectedStatus) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(expectedStatus));
    }
}
