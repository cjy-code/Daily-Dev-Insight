package com.dailydevinsight.controller;

import com.dailydevinsight.config.SecurityConfig;
import com.dailydevinsight.dto.InsightCommentRequestDTO;
import com.dailydevinsight.dto.InsightDetailResponseDTO;
import com.dailydevinsight.dto.InsightToggleResponseDTO;
import com.dailydevinsight.service.InsightDetailService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Collections;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InsightDetailRestController.class)
@Import(SecurityConfig.class)
@WithMockUser
public class InsightDetailRestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private InsightDetailService insightDetailService;

    @MockBean
    private UserDetailsService userDetailsService;

    @Test
    @DisplayName("상세 집계 상태(조회수·좋아요·북마크)를 JSON으로 돌려준다")
    void getDetailState_ShouldReturnOk() throws Exception {
        InsightDetailResponseDTO response = InsightDetailResponseDTO.builder()
                .type("knowledge")
                .id(1L)
                .title("?곸꽭 ?쒕ぉ")
                .summary("?붿빟")
                .detail("蹂몃Ц")
                .source("移댄뀒怨좊━")
                .publishedAt(LocalDate.of(2026, 4, 13))
                .viewCount(11L)
                .likeCount(2L)
                .bookmarkCount(1L)
                .comments(Collections.emptyList())
                .build();

        given(insightDetailService.getEngagementOnly(anyString(), anyLong(), anyString())).willReturn(response);

        mockMvc.perform(get("/api/insights/knowledge/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.viewCount").value(11));
    }

    @Test
    @DisplayName("좋아요 토글 결과와 개수를 JSON으로 돌려준다")
    void toggleLike_ShouldReturnCount() throws Exception {
        InsightToggleResponseDTO response = InsightToggleResponseDTO.builder()
                .active(true)
                .count(3L)
                .build();

        given(insightDetailService.toggleLike(anyString(), anyLong(), anyString())).willReturn(response);

        mockMvc.perform(post("/api/insights/knowledge/1/likes/toggle")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test
    @DisplayName("댓글 등록 후 갱신된 상세 상태를 돌려준다")
    void addComment_ShouldReturnUpdatedState() throws Exception {
        InsightDetailResponseDTO response = InsightDetailResponseDTO.builder()
                .type("knowledge")
                .id(1L)
                .comments(Collections.emptyList())
                .build();

        given(insightDetailService.addComment(anyString(), anyLong(), anyString(), anyString(), any())).willReturn(response);

        mockMvc.perform(post("/api/insights/knowledge/1/comments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InsightCommentRequestDTO("댓글", null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("댓글 삭제 후 갱신된 상세 상태를 돌려준다")
    void deleteComment_ShouldReturnUpdatedState() throws Exception {
        InsightDetailResponseDTO response = InsightDetailResponseDTO.builder()
                .type("knowledge")
                .id(1L)
                .comments(Collections.emptyList())
                .build();

        given(insightDetailService.deleteComment(anyString(), anyLong(), anyLong(), anyString())).willReturn(response);

        mockMvc.perform(delete("/api/insights/knowledge/1/comments/10")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("북마크 토글은 로그인 사용자 아이디를 서비스에 넘기고 토글 결과를 JSON으로 돌려준다")
    @WithMockUser(username = "user01")
    void toggleBookmark_passesLoginUserId() throws Exception {
        // given
        given(insightDetailService.toggleBookmark("news", 7L, "user01"))
                .willReturn(InsightToggleResponseDTO.builder().active(false).count(0L).build());

        // when & then
        mockMvc.perform(post("/api/insights/news/7/bookmarks/toggle").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.count").value(0));
        verify(insightDetailService).toggleBookmark("news", 7L, "user01");
    }

    @ParameterizedTest(name = "[{index}] 서비스가 {0}을 던지면 HTTP {0}으로 응답한다")
    @EnumSource(value = HttpStatus.class, names = {"BAD_REQUEST", "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND"})
    @DisplayName("서비스의 ResponseStatusException 상태 코드가 그대로 HTTP 응답 코드가 된다")
    void serviceException_mapsToHttpStatus(HttpStatus httpStatus) throws Exception {
        // given
        given(insightDetailService.deleteComment(anyString(), anyLong(), anyLong(), anyString()))
                .willThrow(new ResponseStatusException(httpStatus, "실패"));

        // when & then
        mockMvc.perform(delete("/api/insights/knowledge/1/comments/10").with(csrf()))
                .andExpect(status().is(httpStatus.value()));
    }

    @Test
    @DisplayName("CSRF 토큰 없이 상태를 바꾸는 요청을 보내면 403으로 막고 서비스는 호출하지 않는다")
    void postWithoutCsrf_isForbidden() throws Exception {
        mockMvc.perform(post("/api/insights/knowledge/1/likes/toggle"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(insightDetailService);
    }

    @Test
    @DisplayName("댓글 요청 본문이 JSON이 아니면 400으로 응답한다")
    void addComment_malformedBody() throws Exception {
        mockMvc.perform(post("/api/insights/knowledge/1/comments")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(insightDetailService);
    }

    @Test
    @DisplayName("경로의 ID가 숫자가 아니면 400으로 응답한다")
    void nonNumericId_isBadRequest() throws Exception {
        mockMvc.perform(get("/api/insights/knowledge/abc"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(insightDetailService);
    }

    @Test
    @WithAnonymousUser
    @DisplayName("비로그인 사용자는 로그인 페이지로 리다이렉트된다")
    void anonymous_redirectsToLogin() throws Exception {
        mockMvc.perform(get("/api/insights/knowledge/1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        verifyNoInteractions(insightDetailService);
    }
}
