package com.dailydevinsight.controller;

import com.dailydevinsight.admin.service.DailyTrendInsightService;
import com.dailydevinsight.admin.service.WeeklyAiInsightService;
import com.dailydevinsight.config.SecurityConfig;
import com.dailydevinsight.dto.DailyInsightResponseDTO;
import com.dailydevinsight.dto.InsightCommentDTO;
import com.dailydevinsight.dto.InsightDetailResponseDTO;
import com.dailydevinsight.dto.MyPageActivityDTO;
import com.dailydevinsight.dto.MyPageActivityItemDTO;
import com.dailydevinsight.entity.User;
import com.dailydevinsight.service.DailyInsightService;
import com.dailydevinsight.service.InsightDetailService;
import com.dailydevinsight.service.MyPageService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 데모(DEMO) 계정의 사용자 화면 조회 허용과 변경 차단을 실제 보안 필터로 검증합니다.
 * 설계: docs/02-design/features/demo-account.md §2.3·§2.4, 테스트 D6·D6b·D7b·D8·D10·D11·D17
 */
@WebMvcTest({InsightPageController.class, MyPageController.class,
        InsightDetailRestController.class, DailyInsightRestController.class})
@Import(SecurityConfig.class)
@WithMockUser(username = "demo", roles = "DEMO")
class UserDemoAccessTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DailyInsightService dailyInsightService;

    @MockBean
    private InsightDetailService insightDetailService;

    @MockBean
    private WeeklyAiInsightService weeklyAiInsightService;

    @MockBean
    private DailyTrendInsightService dailyTrendInsightService;

    @MockBean
    private MyPageService myPageService;

    @MockBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUpReadData() {
        DailyInsightResponseDTO response = DailyInsightResponseDTO.builder()
                .date(LocalDate.of(2026, 12, 15))
                .dailyKnowledgeList(Collections.emptyList())
                .techNewsList(Collections.emptyList())
                .top10List(Collections.emptyList())
                .top5List(Collections.emptyList())
                .newsList(List.of())
                .build();
        given(dailyInsightService.getInsightsByRange(any(LocalDate.class), any(LocalDate.class), any(), any())).willReturn(response);
        given(dailyInsightService.getInsightsByDate(any(LocalDate.class))).willReturn(response);

        InsightDetailResponseDTO detail = detail(List.of(comment()));
        given(insightDetailService.getInsightDetail(anyString(), anyLong(), any(), org.mockito.ArgumentMatchers.anyBoolean())).willReturn(detail);
        given(insightDetailService.getEngagementOnly(anyString(), anyLong(), any())).willReturn(detail);

        given(myPageService.getMyProfile(anyString())).willReturn(User.builder()
                .id(1L).userId("demo").email("demo@example.invalid").password("x")
                .name("데모 방문자").role("DEMO").status("ACTIVE").build());
        PageImpl<MyPageActivityItemDTO> emptyPage = new PageImpl<>(Collections.emptyList(), PageRequest.of(0, 20), 0);
        given(myPageService.getMyActivity(anyString(), anyInt(), anyInt()))
                .willReturn(MyPageActivityDTO.builder().bookmarkPage(emptyPage).likePage(emptyPage).build());
    }

    @ParameterizedTest(name = "GET {0}")
    @ValueSource(strings = {
            "/", "/index", "/insights/knowledge/1",
            "/mypage", "/mypage/profile", "/mypage/password", "/mypage/activity", "/mypage/withdraw",
            "/api/insights", "/api/insights/knowledge/1"
    })
    @DisplayName("D6: DEMO는 허용 목록의 사용자 화면·조회 API를 GET으로 볼 수 있다")
    void allowlistedGet_isOk(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "HEAD {0}")
    @ValueSource(strings = {
            "/", "/index", "/insights/knowledge/1",
            "/mypage", "/mypage/profile", "/mypage/password", "/mypage/activity", "/mypage/withdraw",
            "/api/insights", "/api/insights/knowledge/1"
    })
    @DisplayName("D6: 허용 목록은 HEAD 요청도 허용한다")
    void allowlistedHead_isOk(String path) throws Exception {
        mockMvc.perform(head(path)).andExpect(status().isOk());
    }

    @ParameterizedTest(name = "GET {0}")
    @ValueSource(strings = {"/hello", "/mypage/x", "/api/insights/knowledge/1/x", "/insights/knowledge/1/x", "/future-page"})
    @DisplayName("D6b·D10: 허용 목록에 없는 GET은 컨트롤러 존재 여부와 관계없이 403이다")
    void nonAllowlistedGet_isForbidden(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("데모 계정에서는 사용할 수 없는 기능입니다.")));
    }

    @Test
    @DisplayName("D7b: DEMO도 세션당 한 번 조회수를 올린다(허용된 부수효과)")
    void detail_increasesViewCountOncePerSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mockMvc.perform(get("/insights/knowledge/1").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/insights/knowledge/1").session(session)).andExpect(status().isOk());

        verify(insightDetailService).getInsightDetail(eq("knowledge"), eq(1L), any(), eq(true));
        verify(insightDetailService).getInsightDetail(eq("knowledge"), eq(1L), any(), eq(false));
    }

    @ParameterizedTest(name = "POST {0}")
    @ValueSource(strings = {
            "/api/insights/knowledge/1/likes/toggle", "/api/insights/news/1/bookmarks/toggle",
            "/api/insights/knowledge/1/comments",
            "/mypage/profile", "/mypage/password", "/mypage/withdraw"
    })
    @DisplayName("D8: DEMO의 좋아요·북마크·댓글·마이페이지 변경 POST는 403이고 서비스가 호출되지 않는다")
    void mutationPost_isForbidden(String path) throws Exception {
        mockMvc.perform(post(path).with(csrf())
                        .param("name", "x").param("email", "x@example.com")
                        .param("currentPassword", "x").param("newPassword", "x").param("confirmPassword", "x")
                        .param("agreeWithdraw", "true"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(insightDetailService, myPageService);
    }

    @Test
    @DisplayName("D8: DEMO의 댓글 삭제(DELETE)는 403이고 서비스가 호출되지 않는다")
    void commentDelete_isForbidden() throws Exception {
        mockMvc.perform(delete("/api/insights/knowledge/1/comments/10").with(csrf()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(insightDetailService);
    }

    @Test
    @DisplayName("D11: Content-Type이 JSON인 DEMO 요청은 READ_ONLY_ACCOUNT JSON 403을 받는다")
    void jsonContentType_returnsJson403() throws Exception {
        mockMvc.perform(post("/api/insights/knowledge/1/comments").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"hi\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("READ_ONLY_ACCOUNT"))
                .andExpect(jsonPath("$.message").value("데모 계정에서는 사용할 수 없는 기능입니다."));
    }

    @Test
    @DisplayName("D11: Accept만 JSON인 DEMO 요청(fetch 좋아요)도 JSON 403을 받는다")
    void acceptJson_returnsJson403() throws Exception {
        mockMvc.perform(post("/api/insights/knowledge/1/likes/toggle").with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("READ_ONLY_ACCOUNT"));
    }

    @Test
    @DisplayName("D8: CSRF 토큰이 없는 DEMO 요청은 데모 안내가 아니라 기존 CSRF 거부(403)로 처리된다")
    void missingCsrf_usesDefaultDenied() throws Exception {
        mockMvc.perform(post("/api/insights/knowledge/1/likes/toggle"))
                .andExpect(status().isForbidden())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("데모 계정"))));
    }

    @Test
    @DisplayName("D17: DEMO 상세 화면은 읽기 전용 표시, 버튼 비활성화, 댓글 입력·답글·삭제 미노출이다")
    void detailPage_rendersReadOnly() throws Exception {
        String html = mockMvc.perform(get("/insights/knowledge/1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Document doc = Jsoup.parse(html);

        assertThat(doc.selectFirst(".detail-page").attr("data-read-only")).isEqualTo("true");
        assertThat(doc.selectFirst("[data-like-button]").hasAttr("disabled")).isTrue();
        assertThat(doc.selectFirst("[data-bookmark-button]").hasAttr("disabled")).isTrue();
        assertThat(doc.select("[data-comment-form]")).isEmpty();
        assertThat(doc.select("[data-comment-reply]")).isEmpty();
        assertThat(doc.select("[data-comment-delete]")).isEmpty();
        assertThat(doc.select("[data-comment-readonly]")).hasSize(1);
        assertThat(doc.select("[data-demo-banner]")).hasSize(1);
        assertThat(doc.select("[data-demo-banner] a").attr("href")).isEqualTo("/admin");
    }

    @Test
    @DisplayName("D17: DEMO 마이페이지 변경 화면은 폼이 inert이고 안내가 보인다")
    void mypageForms_renderInert() throws Exception {
        for (String path : List.of("/mypage/profile", "/mypage/password", "/mypage/withdraw")) {
            Document doc = Jsoup.parse(mockMvc.perform(get(path)).andReturn().getResponse().getContentAsString());
            assertThat(doc.selectFirst("form.mypage-form").attr("inert")).as(path).isEqualTo("inert");
            assertThat(doc.select("[data-demo-readonly]")).as(path).hasSize(1);
        }
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("D13: 일반 USER 상세 화면은 기존처럼 댓글 입력·답글·삭제가 보이고 읽기 전용 표시가 없다")
    void detailPage_forUser_isUnchanged() throws Exception {
        Document doc = Jsoup.parse(mockMvc.perform(get("/insights/knowledge/1"))
                .andReturn().getResponse().getContentAsString());

        assertThat(doc.selectFirst(".detail-page").hasAttr("data-read-only")).isFalse();
        assertThat(doc.selectFirst("[data-like-button]").hasAttr("disabled")).isFalse();
        assertThat(doc.select("[data-comment-form]")).hasSize(1);
        assertThat(doc.select("[data-comment-reply]")).isNotEmpty();
        assertThat(doc.select("[data-comment-delete]")).isNotEmpty();
        assertThat(doc.select("[data-demo-banner]")).isEmpty();
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("D13: 일반 USER의 /hello 등 기존 경로 접근은 그대로 허용된다")
    void userAccess_isUnchanged() throws Exception {
        mockMvc.perform(get("/hello")).andExpect(status().isOk());
    }

    private InsightDetailResponseDTO detail(List<InsightCommentDTO> comments) {
        return InsightDetailResponseDTO.builder()
                .type("knowledge").id(1L).title("detail title").summary("summary").detail("content")
                .source("category").publishedAt(LocalDate.of(2026, 12, 15))
                .viewCount(1L).likeCount(0L).bookmarkCount(0L)
                .comments(comments)
                .build();
    }

    private InsightCommentDTO comment() {
        return InsightCommentDTO.builder()
                .id(10L).content("hello").authorName("someone").createdAt(java.time.LocalDateTime.of(2026, 12, 15, 9, 0)).mine(true).deleted(false)
                .replies(List.of())
                .build();
    }
}
