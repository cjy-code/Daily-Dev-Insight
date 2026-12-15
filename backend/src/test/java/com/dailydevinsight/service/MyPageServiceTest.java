package com.dailydevinsight.service;

import com.dailydevinsight.dto.MyPageActivityDTO;
import com.dailydevinsight.dto.MyPageActivityItemDTO;
import com.dailydevinsight.entity.User;
import com.dailydevinsight.fixture.UserFixtures;
import com.dailydevinsight.repository.DailyKnowledgeRepository;
import com.dailydevinsight.repository.InsightBookmarkRepository;
import com.dailydevinsight.repository.InsightLikeRepository;
import com.dailydevinsight.repository.TechNewsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.dailydevinsight.fixture.ContentFixtures.bookmark;
import static com.dailydevinsight.fixture.ContentFixtures.knowledge;
import static com.dailydevinsight.fixture.ContentFixtures.like;
import static com.dailydevinsight.fixture.ContentFixtures.news;
import static com.dailydevinsight.fixture.UserFixtures.LOGIN_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MyPageServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 1);
    private static final LocalDateTime ACTIVITY_AT = LocalDateTime.of(2026, 12, 2, 10, 0);

    @Mock
    private UserService userService;
    @Mock
    private InsightBookmarkRepository insightBookmarkRepository;
    @Mock
    private InsightLikeRepository insightLikeRepository;
    @Mock
    private DailyKnowledgeRepository dailyKnowledgeRepository;
    @Mock
    private TechNewsRepository techNewsRepository;

    @InjectMocks
    private MyPageService myPageService;

    private final User loginUser = UserFixtures.activeUser();

    @BeforeEach
    void setUp() {
        given(userService.findRequiredByUserId(LOGIN_ID)).willReturn(loginUser);
    }

    @Test
    @DisplayName("북마크·좋아요 활동을 콘텐츠 타입별(지식/뉴스) 화면용 DTO로 변환한다")
    void getMyActivity_mapsContentByType() {
        // given
        given(insightBookmarkRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), any()))
                .willReturn(new PageImpl<>(List.of(bookmark("KNOWLEDGE", 10L, 1L, ACTIVITY_AT)), PageRequest.of(0, 5), 1));
        given(insightLikeRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), any()))
                .willReturn(new PageImpl<>(List.of(like("NEWS", 20L, 1L, ACTIVITY_AT)), PageRequest.of(0, 5), 1));
        given(dailyKnowledgeRepository.findById(10L)).willReturn(Optional.of(knowledge(10L, DATE, "JPA 지연 로딩", 3)));
        given(techNewsRepository.findById(20L))
                .willReturn(Optional.of(news(20L, DATE, "Spring Boot 4 출시", "https://example.com/n/20", 7)));

        // when
        MyPageActivityDTO activity = myPageService.getMyActivity(LOGIN_ID, 0, 0);

        // then
        MyPageActivityItemDTO bookmarkItem = activity.getBookmarkPage().getContent().get(0);
        assertThat(bookmarkItem.getTitle()).isEqualTo("JPA 지연 로딩");
        assertThat(bookmarkItem.getSource()).isEqualTo("Backend");
        assertThat(bookmarkItem.getPublishedAt()).isEqualTo(DATE);
        assertThat(bookmarkItem.getActivityAt()).isEqualTo(ACTIVITY_AT);

        MyPageActivityItemDTO likeItem = activity.getLikePage().getContent().get(0);
        assertThat(likeItem.getTitle()).isEqualTo("Spring Boot 4 출시");
        assertThat(likeItem.getSource()).isEqualTo("TestSource");
        assertThat(likeItem.getThumbnailUrl()).isEqualTo("/uploads/news/20.png");
    }

    @Test
    @DisplayName("원본 콘텐츠가 삭제된 활동은 목록에서 제외한다")
    void getMyActivity_skipsDeletedContent() {
        // given
        given(insightBookmarkRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), any()))
                .willReturn(new PageImpl<>(List.of(
                        bookmark("KNOWLEDGE", 10L, 1L, ACTIVITY_AT),
                        bookmark("KNOWLEDGE", 99L, 1L, ACTIVITY_AT)
                ), PageRequest.of(0, 5), 2));
        given(insightLikeRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), any())).willReturn(Page.empty());
        given(dailyKnowledgeRepository.findById(10L)).willReturn(Optional.of(knowledge(10L, DATE, "남아 있는 글", 0)));
        given(dailyKnowledgeRepository.findById(99L)).willReturn(Optional.empty());

        // when
        MyPageActivityDTO activity = myPageService.getMyActivity(LOGIN_ID, 0, 0);

        // then
        assertThat(activity.getBookmarkPage().getContent()).extracting(MyPageActivityItemDTO::getTitle)
                .containsExactly("남아 있는 글");
        assertThat(activity.getLikePage().getContent()).isEmpty();
    }

    @Test
    @DisplayName("음수 페이지 번호는 0페이지로 보정하고 페이지 크기는 고정값을 쓴다")
    void getMyActivity_normalizesNegativePage() {
        // given
        given(insightBookmarkRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), any())).willReturn(Page.empty());
        given(insightLikeRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), any())).willReturn(Page.empty());
        ArgumentCaptor<Pageable> bookmarkPageable = ArgumentCaptor.forClass(Pageable.class);
        ArgumentCaptor<Pageable> likePageable = ArgumentCaptor.forClass(Pageable.class);

        // when
        myPageService.getMyActivity(LOGIN_ID, -3, 2);

        // then
        verify(insightBookmarkRepository).findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), bookmarkPageable.capture());
        verify(insightLikeRepository).findByUserIdOrderByCreatedAtDescIdDesc(eq(1L), likePageable.capture());
        assertThat(bookmarkPageable.getValue().getPageNumber()).isZero();
        assertThat(likePageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(bookmarkPageable.getValue().getPageSize()).isEqualTo(likePageable.getValue().getPageSize());
    }

    @Test
    @DisplayName("탈퇴 시 북마크·좋아요를 먼저 지운 뒤 사용자 상태를 변경한다")
    void withdraw_deletesActivityThenWithdraws() {
        // when
        myPageService.withdraw(LOGIN_ID, "password");

        // then
        InOrder inOrder = inOrder(insightBookmarkRepository, insightLikeRepository, userService);
        inOrder.verify(insightBookmarkRepository).deleteByUserId(1L);
        inOrder.verify(insightLikeRepository).deleteByUserId(1L);
        inOrder.verify(userService).withdraw(LOGIN_ID, "password");
    }

    @Test
    @DisplayName("탈퇴 중 비밀번호 검증이 실패하면 예외가 그대로 전파된다(트랜잭션 롤백 대상)")
    void withdraw_propagatesPasswordFailure() {
        // given
        willThrow(new IllegalArgumentException("비밀번호가 일치하지 않습니다."))
                .given(userService).withdraw(LOGIN_ID, "wrong");

        // when & then
        assertThatThrownBy(() -> myPageService.withdraw(LOGIN_ID, "wrong"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("비밀번호가 일치하지 않습니다.");
    }

    @Test
    @DisplayName("프로필 조회·수정·비밀번호 변경은 UserService에 위임한다")
    void delegatesToUserService() {
        // when
        User profile = myPageService.getMyProfile(LOGIN_ID);
        myPageService.updateProfile(LOGIN_ID, "이름", "a@example.com");
        myPageService.changePassword(LOGIN_ID, "cur", "newpassword", "newpassword");

        // then
        assertThat(profile).isSameAs(loginUser);
        verify(userService).updateProfile(LOGIN_ID, "이름", "a@example.com");
        verify(userService).changePassword(LOGIN_ID, "cur", "newpassword", "newpassword");
    }
}
