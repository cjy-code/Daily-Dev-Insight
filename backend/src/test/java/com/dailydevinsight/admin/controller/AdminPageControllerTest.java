package com.dailydevinsight.admin.controller;

import com.dailydevinsight.admin.dto.CrawlExecutionResult;
import com.dailydevinsight.admin.dto.CrawlPreviewResponse;
import com.dailydevinsight.admin.dto.GenerationExecutionResult;
import com.dailydevinsight.admin.entity.CrawlSchedule;
import com.dailydevinsight.admin.entity.GenerationSchedule;
import com.dailydevinsight.admin.entity.PromptTemplate;
import com.dailydevinsight.admin.service.AdminManagementService;
import com.dailydevinsight.admin.service.AdminBookmarkStatsData;
import com.dailydevinsight.admin.service.AdminContentViewStatsData;
import com.dailydevinsight.admin.service.AdminStatsData;
import com.dailydevinsight.admin.service.CrawlHistoryService;
import com.dailydevinsight.admin.service.CrawlConditionPresetService;
import com.dailydevinsight.admin.service.CrawlScheduleService;
import com.dailydevinsight.admin.service.DailyKnowledgeGenerationService;
import com.dailydevinsight.admin.service.DailyTrendInsightService;
import com.dailydevinsight.admin.service.GenerationHistoryService;
import com.dailydevinsight.admin.service.GenerationScheduleService;
import com.dailydevinsight.admin.service.PromptTemplateService;
import com.dailydevinsight.admin.service.TechNewsCrawlingService;
import com.dailydevinsight.admin.service.WeeklyAiInsightService;
import com.dailydevinsight.config.SecurityConfig;
import com.dailydevinsight.dto.DailyTrendInsightViewDTO;
import com.dailydevinsight.dto.WeeklyAiInsightViewDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.stream.Stream;
import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willDoNothing;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(AdminPageController.class)
@Import(SecurityConfig.class)
class AdminPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PromptTemplateService promptTemplateService;

    @MockBean
    private GenerationScheduleService generationScheduleService;

    @MockBean
    private DailyKnowledgeGenerationService dailyKnowledgeGenerationService;

    @MockBean
    private GenerationHistoryService generationHistoryService;

    @MockBean
    private AdminManagementService adminManagementService;

    @MockBean
    private CrawlScheduleService crawlScheduleService;

    @MockBean
    private CrawlHistoryService crawlHistoryService;

    @MockBean
    private CrawlConditionPresetService crawlConditionPresetService;

    @MockBean
    private TechNewsCrawlingService techNewsCrawlingService;

    @MockBean
    private WeeklyAiInsightService weeklyAiInsightService;

    @MockBean
    private DailyTrendInsightService dailyTrendInsightService;

    @MockBean
    private UserDetailsService userDetailsService;

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("/admin 루트 요청은 대시보드로 리다이렉트한다")
    void adminRoot_ShouldRedirectToDashboard() throws Exception {
        mockMvc.perform(get("/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("대시보드는 관리자 통계를 담아 렌더링한다")
    void dashboard_ShouldRenderView() throws Exception {
        given(adminManagementService.getAdminStats()).willReturn(AdminStatsData.builder().build());

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("/admin/stats 루트 요청은 조회수 통계 화면으로 리다이렉트한다")
    void statsRoot_ShouldRedirectToViewsPage() throws Exception {
        mockMvc.perform(get("/admin/stats"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/stats/views"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("조회수 통계 화면을 렌더링한다")
    void statsViewsPage_ShouldRenderView() throws Exception {
        given(adminManagementService.getContentViewStats()).willReturn(AdminContentViewStatsData.builder().build());

        mockMvc.perform(get("/admin/stats/views"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/stats-views"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("북마크 통계 화면을 렌더링한다")
    void statsBookmarksPage_ShouldRenderView() throws Exception {
        given(adminManagementService.getBookmarkStats()).willReturn(AdminBookmarkStatsData.builder().build());

        mockMvc.perform(get("/admin/stats/bookmarks"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/stats-bookmarks"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("/admin/posts 루트 요청은 일일 지식 게시물 화면으로 리다이렉트한다")
    void postsRoot_ShouldRedirectToKnowledgePage() throws Exception {
        mockMvc.perform(get("/admin/posts"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/knowledge"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("일일 지식 게시물 관리 화면을 렌더링한다")
    void postsKnowledgePage_ShouldRenderView() throws Exception {
        Page<com.dailydevinsight.entity.DailyKnowledge> emptyPage =
                new PageImpl<>(Collections.emptyList(), PageRequest.of(0, 20), 0);
        given(adminManagementService.findKnowledgePosts(0)).willReturn(emptyPage);

        mockMvc.perform(get("/admin/posts/knowledge"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/posts-knowledge"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("테크 뉴스 게시물 관리 화면을 렌더링한다")
    void postsNewsPage_ShouldRenderView() throws Exception {
        Page<com.dailydevinsight.entity.TechNews> emptyPage =
                new PageImpl<>(Collections.emptyList(), PageRequest.of(0, 20), 0);
        given(adminManagementService.findTechNewsPosts(0)).willReturn(emptyPage);

        mockMvc.perform(get("/admin/posts/news"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/posts-news"));
    }

    /**
     * @date 2026-08-07
     * @desc 관리자 작업의 검증 예외 메시지가 기존처럼 사용자에게 전달되는지 검증합니다.
     */
    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자 작업의 검증 예외 메시지가 기존처럼 사용자에게 전달된다")
    void deleteKnowledgePost_WithIllegalArgumentException_ShouldExposeValidationMessage() throws Exception {
        willThrow(new IllegalArgumentException("삭제할 게시물이 없습니다."))
                .given(adminManagementService).deleteKnowledgePost(1L);

        mockMvc.perform(post("/admin/posts/knowledge/1/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/knowledge"))
                .andExpect(flash().attribute("adminError", "삭제할 게시물이 없습니다."));
    }

    /**
     * @date 2026-08-07
     * @desc 관리자 작업의 예기치 못한 예외 원문이 고정 오류 문구로 은폐되는지 검증합니다.
     */
    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자 작업의 예기치 못한 예외 원문이 고정 오류 문구로 은폐된다")
    void deleteKnowledgePost_WithRuntimeException_ShouldHideOriginalMessage() throws Exception {
        willThrow(new RuntimeException("내부 데이터베이스 연결 정보"))
                .given(adminManagementService).deleteKnowledgePost(1L);

        mockMvc.perform(post("/admin/posts/knowledge/1/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/knowledge"))
                .andExpect(flash().attribute("adminError", "작업 처리 중 오류가 발생했습니다."));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("일일 지식 썸네일 업로드 후 지식 게시물 화면으로 리다이렉트한다")
    void uploadKnowledgeThumbnail_ShouldRedirectToKnowledgePage() throws Exception {
        MockMultipartFile thumbnailFile = new MockMultipartFile(
                "thumbnailFile",
                "thumb.jpg",
                "image/jpeg",
                "thumbnail".getBytes()
        );

        willDoNothing().given(adminManagementService).updateKnowledgeThumbnail(org.mockito.ArgumentMatchers.eq(1L), any());

        mockMvc.perform(multipart("/admin/posts/knowledge/1/thumbnail")
                        .file(thumbnailFile)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/knowledge"));

        verify(adminManagementService).updateKnowledgeThumbnail(org.mockito.ArgumentMatchers.eq(1L), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("일일 지식 썸네일 삭제 후 지식 게시물 화면으로 리다이렉트한다")
    void deleteKnowledgeThumbnail_ShouldRedirectToKnowledgePage() throws Exception {
        willDoNothing().given(adminManagementService).deleteKnowledgeThumbnail(1L);

        mockMvc.perform(post("/admin/posts/knowledge/1/thumbnail/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/knowledge"));

        verify(adminManagementService).deleteKnowledgeThumbnail(1L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("테크 뉴스 썸네일 업로드 후 뉴스 게시물 화면으로 리다이렉트한다")
    void uploadTechNewsThumbnail_ShouldRedirectToNewsPage() throws Exception {
        MockMultipartFile thumbnailFile = new MockMultipartFile(
                "thumbnailFile",
                "thumb.jpg",
                "image/jpeg",
                "thumbnail".getBytes()
        );

        willDoNothing().given(adminManagementService).updateTechNewsThumbnail(org.mockito.ArgumentMatchers.eq(1L), any());

        mockMvc.perform(multipart("/admin/posts/news/1/thumbnail")
                        .file(thumbnailFile)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/news"));

        verify(adminManagementService).updateTechNewsThumbnail(org.mockito.ArgumentMatchers.eq(1L), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("테크 뉴스 썸네일 삭제 후 뉴스 게시물 화면으로 리다이렉트한다")
    void deleteTechNewsThumbnail_ShouldRedirectToNewsPage() throws Exception {
        willDoNothing().given(adminManagementService).deleteTechNewsThumbnail(1L);

        mockMvc.perform(post("/admin/posts/news/1/thumbnail/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/news"));

        verify(adminManagementService).deleteTechNewsThumbnail(1L);
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 USER 권한으로는 썸네일을 업로드할 수 없다")
    void uploadKnowledgeThumbnail_ShouldRejectForUserRole() throws Exception {
        MockMultipartFile thumbnailFile = new MockMultipartFile(
                "thumbnailFile",
                "thumb.jpg",
                "image/jpeg",
                "thumbnail".getBytes()
        );

        mockMvc.perform(multipart("/admin/posts/knowledge/1/thumbnail")
                        .file(thumbnailFile)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login?adminDenied=true"));

        verifyNoInteractions(adminManagementService);
    }

    /**
     * @date 2026-04-22
     * @desc CSRF 토큰 없이 썸네일 업로드 요청 시 기존 관리자 페이지로 csrfError 쿼리와 함께 리다이렉트하는지 검증합니다.
     */
    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("CSRF 토큰 없이 썸네일 업로드 요청 시 기존 관리자 페이지로 csrfError 쿼리와 함께 리다이렉트한다")
    void uploadKnowledgeThumbnail_WithoutCsrf_ShouldRedirectToKnowledgePageWithCsrfError() throws Exception {
        MockMultipartFile thumbnailFile = new MockMultipartFile(
                "thumbnailFile",
                "thumb.jpg",
                "image/jpeg",
                "thumbnail".getBytes()
        );

        mockMvc.perform(multipart("/admin/posts/knowledge/1/thumbnail")
                        .file(thumbnailFile)
                        .header("Referer", "http://localhost/admin/posts/knowledge"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/posts/knowledge?csrfError=true"));

        verifyNoInteractions(adminManagementService);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "https://evil.example/admin/posts/knowledge",
            "https://evil.example/x?next=/admin/posts/knowledge",
            "//evil.example/admin/posts/knowledge"
    })
    @WithMockUser(roles = "ADMIN")
    @DisplayName("CSRF 실패 시 외부 호스트 Referer로는 리다이렉트하지 않고 CSRF 안내 화면으로 보낸다(오픈 리다이렉트 방지)")
    void csrfFailure_WithExternalReferer_ShouldNotRedirectOutside(String referer) throws Exception {
        mockMvc.perform(post("/admin/posts/knowledge/1/delete").header("Referer", referer))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login?csrfError=true"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("생성 관리 화면은 기본 템플릿을 보장한 뒤 렌더링한다")
    void generationPage_ShouldRenderView() throws Exception {
        PromptTemplate activeTemplate = PromptTemplate.builder()
                .id(1L)
                .name("default")
                .description("desc")
                .templateContent("content")
                .active(true)
                .deleted(false)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        willDoNothing().given(promptTemplateService).ensureDefaultTemplateExists();
        given(promptTemplateService.findAllTemplatesForDisplay()).willReturn(Collections.singletonList(activeTemplate));
        given(promptTemplateService.findActiveTemplate()).willReturn(java.util.Optional.of(activeTemplate));
        given(generationScheduleService.getOrCreateSchedule()).willReturn(
                GenerationSchedule.builder()
                        .id(1L)
                        .enabled(false)
                        .allowDuplicate(false)
                        .cronExpression("0 0 9 * * *")
                        .category("Backend")
                        .tone("Practical")
                        .difficulty("Intermediate")
                        .updatedAt(LocalDateTime.now())
                        .build()
        );
        given(generationHistoryService.findRecentHistory()).willReturn(Collections.emptyList());

        mockMvc.perform(get("/admin/generation"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/generation"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("크롤링 관리 화면을 렌더링한다")
    void crawlingPage_ShouldRenderView() throws Exception {
        given(crawlScheduleService.getOrCreateSchedule()).willReturn(
                CrawlSchedule.builder()
                        .id(1L)
                        .enabled(false)
                        .allowDuplicate(false)
                        .cronExpression("0 0 8 * * *")
                        .sourceName("Hacker News")
                        .sourceUrl("https://hnrss.org/frontpage")
                        .maxArticles(20)
                        .keywordMatchType("OR")
                        .includeKeywords(null)
                        .targetDomains(null)
                        .connectTimeoutSeconds(5)
                        .readTimeoutSeconds(5)
                        .retryCount(1)
                        .updatedAt(LocalDateTime.now())
                        .build()
        );
        given(crawlConditionPresetService.findActivePresets()).willReturn(Collections.emptyList());
        given(crawlHistoryService.findRecentHistory()).willReturn(Collections.emptyList());

        mockMvc.perform(get("/admin/crawling"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/crawling"));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 USER가 관리자 화면에 접근하면 관리자 거부 페이지로 리다이렉트한다")
    void dashboard_ShouldReturnForbiddenForUserRole() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login?adminDenied=true"));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("프롬프트 템플릿 삭제 후 생성 관리 화면으로 리다이렉트한다")
    void deletePromptTemplate_ShouldRedirectToGenerationPage() throws Exception {
        willDoNothing().given(promptTemplateService).deleteTemplate(1L);

        mockMvc.perform(post("/admin/prompts/1/delete").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/generation"));

        verify(promptTemplateService).deleteTemplate(1L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("프롬프트 활성 상태 토글 후 생성 관리 화면으로 리다이렉트한다")
    void togglePromptTemplateActive_ShouldRedirectToGenerationPage() throws Exception {
        willDoNothing().given(promptTemplateService).toggleTemplateActive(1L);

        mockMvc.perform(post("/admin/prompts/1/toggle-active").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/generation"));

        verify(promptTemplateService).toggleTemplateActive(1L);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("수동 크롤링 미리보기 결과를 JSON으로 돌려준다")
    void previewManualCrawling_ShouldReturnPreviewResponse() throws Exception {
        given(techNewsCrawlingService.previewManualCrawling(any())).willReturn(
                CrawlPreviewResponse.builder()
                        .success(true)
                        .message("ok")
                        .collectedCount(3)
                        .filteredCount(2)
                        .previewItems(Collections.emptyList())
                        .build()
        );

        mockMvc.perform(post("/admin/crawling/preview")
                        .with(csrf())
                        .contentType("application/json")
                        .content("""
                                {
                                  "targetDate":"2026-04-17",
                                  "sourceName":"Hacker News",
                                  "sourceUrl":"https://hnrss.org/frontpage",
                                  "maxArticles":20,
                                  "keywordMatchType":"OR",
                                  "includeKeywords":["spring"],
                                  "includeKeywordOperators":[],
                                  "excludeKeywords":[],
                                  "targetDomains":[],
                                  "connectTimeoutSeconds":5,
                                  "readTimeoutSeconds":5,
                                  "retryCount":1
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.filteredCount").value(2));
    }

    @Nested
    @DisplayName("관리자 POST 작업 (PRG 패턴)")
    @WithMockUser(roles = "ADMIN")
    class AdminActions {

        static Stream<Arguments> successfulActions() {
            return Stream.of(
                    Arguments.of(post("/admin/posts/knowledge/1/update").param("category", "Backend").param("title", "t"),
                            "/admin/posts/knowledge", "게시물 정보가 수정되었습니다."),
                    Arguments.of(post("/admin/posts/news/1/update").param("source", "s").param("title", "t"),
                            "/admin/posts/news", "테크 뉴스 정보가 수정되었습니다."),
                    Arguments.of(post("/admin/posts/news/1/delete"),
                            "/admin/posts/news", "테크 뉴스 게시물이 삭제되었습니다."),
                    Arguments.of(post("/admin/members/1/update").param("role", "USER").param("status", "ACTIVE"),
                            "/admin/members", "회원 정보가 수정되었습니다."),
                    Arguments.of(post("/admin/prompts").param("name", "기본"),
                            "/admin/generation", "프롬프트 템플릿이 저장되었습니다."),
                    Arguments.of(post("/admin/prompts/1/activate"),
                            "/admin/generation", "활성 프롬프트가 변경되었습니다."),
                    Arguments.of(post("/admin/schedule"),
                            "/admin/generation", "예약 생성 설정이 저장되었습니다."),
                    Arguments.of(post("/admin/crawling/schedule"),
                            "/admin/crawling", "크롤링 예약 설정이 저장되었습니다."),
                    Arguments.of(post("/admin/crawling/presets"),
                            "/admin/crawling", "크롤링 조건 프리셋이 저장되었습니다.")
            );
        }

        @ParameterizedTest(name = "[{index}] → {1}")
        @MethodSource("successfulActions")
        @DisplayName("작업이 성공하면 목록 화면으로 리다이렉트하고 성공 메시지를 플래시로 남긴다")
        void successRedirectsWithMessage(MockHttpServletRequestBuilder request, String redirect, String message) throws Exception {
            mockMvc.perform(request.with(csrf()))
                    .andExpect(redirectedUrl(redirect))
                    .andExpect(flash().attribute("adminMessage", message))
                    .andExpect(flash().attributeCount(1));
        }

        @Test
        @DisplayName("요청 파라미터를 서비스 인자로 그대로 전달한다")
        void passesParametersToService() throws Exception {
            mockMvc.perform(post("/admin/members/7/update").with(csrf())
                            .param("role", "ADMIN_VIEWER")
                            .param("status", "SUSPENDED"))
                    .andExpect(redirectedUrl("/admin/members"));

            verify(adminManagementService).updateUser(7L, "ADMIN_VIEWER", "SUSPENDED");
        }

        @Test
        @DisplayName("검증 실패(IllegalArgumentException)는 서비스 메시지를 그대로 adminError에 담는다")
        void illegalArgument_showsServiceMessage() throws Exception {
            // given
            willThrow(new IllegalArgumentException("허용되지 않는 권한입니다."))
                    .given(adminManagementService).updateUser(any(), any(), any());

            // when & then
            mockMvc.perform(post("/admin/members/7/update").with(csrf()).param("role", "ROOT").param("status", "ACTIVE"))
                    .andExpect(redirectedUrl("/admin/members"))
                    .andExpect(flash().attribute("adminError", "허용되지 않는 권한입니다."))
                    .andExpect(flash().attributeCount(1));
        }

        @Test
        @DisplayName("상태 오류(IllegalStateException)도 서비스 메시지를 그대로 보여준다")
        void illegalState_showsServiceMessage() throws Exception {
            // given
            willThrow(new IllegalStateException("활성 템플릿은 비활성화할 수 없습니다."))
                    .given(promptTemplateService).activateTemplate(3L);

            // when & then
            mockMvc.perform(post("/admin/prompts/3/activate").with(csrf()))
                    .andExpect(flash().attribute("adminError", "활성 템플릿은 비활성화할 수 없습니다."));
        }

        @Test
        @DisplayName("예상하지 못한 예외는 내부 메시지를 숨기고 일반 오류 문구로 바꾼다")
        void unexpectedException_hidesInternalMessage() throws Exception {
            // given
            willThrow(new RuntimeException("ORA-00942: table or view does not exist"))
                    .given(adminManagementService).deleteTechNewsPost(1L);

            // when & then
            mockMvc.perform(post("/admin/posts/news/1/delete").with(csrf()))
                    .andExpect(redirectedUrl("/admin/posts/news"))
                    .andExpect(flash().attribute("adminError", "작업 처리 중 오류가 발생했습니다."));
        }

        @Test
        @DisplayName("ADMIN_VIEWER는 조회만 가능해 POST 작업을 할 수 없다")
        @WithMockUser(roles = "ADMIN_VIEWER")
        void viewerCannotPost() throws Exception {
            mockMvc.perform(post("/admin/posts/news/1/delete").with(csrf()));

            verifyNoInteractions(adminManagementService);
        }
    }

    @Nested
    @DisplayName("수동 크롤링 / 인사이트 생성 결과 메시지")
    @WithMockUser(roles = "ADMIN")
    class ResultMessages {

        @Test
        @DisplayName("수동 크롤링 성공 시 수집·신규 저장 건수를 메시지에 담는다")
        void manualCrawling_success() throws Exception {
            // given
            given(techNewsCrawlingService.executeManualCrawling(any())).willReturn(
                    CrawlExecutionResult.builder().success(true).collectedCount(12).insertedCount(3).build());

            // when & then
            mockMvc.perform(post("/admin/crawling/run").with(csrf()))
                    .andExpect(redirectedUrl("/admin/crawling"))
                    .andExpect(flash().attribute("adminMessage", "크롤링 완료 (수집: 12건, 신규 저장: 3건)"));
        }

        @Test
        @DisplayName("수동 크롤링 실패 시 오류 코드와 메시지를 함께 남긴다")
        void manualCrawling_failureWithErrorCode() throws Exception {
            // given
            given(techNewsCrawlingService.executeManualCrawling(any())).willReturn(
                    CrawlExecutionResult.builder().success(false).errorCode("RSS_TIMEOUT").message("응답 시간 초과").build());

            // when & then
            mockMvc.perform(post("/admin/crawling/run").with(csrf()))
                    .andExpect(flash().attribute("adminErrorCode", "RSS_TIMEOUT"))
                    .andExpect(flash().attribute("adminError", "응답 시간 초과"))
                    .andExpect(flash().attributeCount(2));
        }

        @Test
        @DisplayName("오류 코드가 비어 있으면 adminErrorCode는 남기지 않는다")
        void manualCrawling_failureWithoutErrorCode() throws Exception {
            // given
            given(techNewsCrawlingService.executeManualCrawling(any())).willReturn(
                    CrawlExecutionResult.builder().success(false).errorCode(" ").message("실패").build());

            // when & then
            mockMvc.perform(post("/admin/crawling/run").with(csrf()))
                    .andExpect(flash().attribute("adminError", "실패"))
                    .andExpect(flash().attributeCount(1));
        }

        @Test
        @DisplayName("주간 인사이트를 생성하면 분석 기간을 메시지로 보여준다")
        void generateWeeklyInsight() throws Exception {
            // given
            given(weeklyAiInsightService.generateWeeklyInsight(LocalDate.of(2026, 12, 9))).willReturn(WeeklyAiInsightViewDTO.builder()
                    .weekStartDate(LocalDate.of(2026, 12, 7))
                    .weekEndDate(LocalDate.of(2026, 12, 13))
                    .build());

            // when & then
            mockMvc.perform(post("/admin/weekly-insight/generate").with(csrf()).param("referenceDate", "2026-12-09"))
                    .andExpect(flash().attribute("adminMessage", "주간 AI 인사이트가 생성되었습니다. 분석 기간: 2026-12-07 ~ 2026-12-13"));
        }

        @ParameterizedTest(name = "[{index}] visible={0}")
        @CsvSource({
                "true, 주간 AI 인사이트가 사용자 화면에 노출됩니다.",
                "false, 주간 AI 인사이트가 사용자 화면에서 숨김 처리되었습니다."
        })
        @DisplayName("주간 인사이트 노출 토글 결과에 따라 다른 메시지를 보여준다")
        void toggleWeeklyVisible(boolean visible, String message) throws Exception {
            // given
            given(weeklyAiInsightService.toggleVisible(5L)).willReturn(WeeklyAiInsightViewDTO.builder().visible(visible).build());

            // when & then
            mockMvc.perform(post("/admin/weekly-insight/5/toggle-visible").with(csrf()))
                    .andExpect(flash().attribute("adminMessage", message));
        }

        @ParameterizedTest(name = "[{index}] visible={0}")
        @CsvSource({
                "true, 오늘의 개발 트렌드가 사용자 화면에 노출됩니다.",
                "false, 오늘의 개발 트렌드가 숨겨졌습니다."
        })
        @DisplayName("데일리 트렌드 노출 토글 결과에 따라 다른 메시지를 보여준다")
        void toggleDailyTrendVisible(boolean visible, String message) throws Exception {
            // given
            given(dailyTrendInsightService.toggleVisible(5L)).willReturn(DailyTrendInsightViewDTO.builder().visible(visible).build());

            // when & then
            mockMvc.perform(post("/admin/daily-trend/5/toggle-visible").with(csrf()))
                    .andExpect(flash().attribute("adminMessage", message));
        }

        @Test
        @DisplayName("데일리 트렌드 생성 시 기준일 없이 요청하면 서비스에 null을 넘긴다 (서비스가 오늘로 보정)")
        void generateDailyTrend_withoutReferenceDate() throws Exception {
            // given
            given(dailyTrendInsightService.generateDailyTrend(null))
                    .willReturn(DailyTrendInsightViewDTO.builder().trendDate(LocalDate.of(2026, 12, 9)).build());

            // when & then
            mockMvc.perform(post("/admin/daily-trend/generate").with(csrf()))
                    .andExpect(flash().attribute("adminMessage", "오늘의 개발 트렌드가 생성되었습니다. 기준일: 2026-12-09"));
        }

        @Test
        @DisplayName("기준일 형식이 잘못되면 400으로 응답하고 생성하지 않는다")
        void generateDailyTrend_invalidDate() throws Exception {
            mockMvc.perform(post("/admin/daily-trend/generate").with(csrf()).param("referenceDate", "12/09"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(dailyTrendInsightService);
        }
    }

    @Nested
    @DisplayName("생성 미리보기 / 저장 JSON API")
    @WithMockUser(roles = "ADMIN")
    class GenerationApi {

        @Test
        @DisplayName("미리보기 저장 결과를 JSON으로 돌려준다")
        void saveManualGeneration() throws Exception {
            // given
            given(dailyKnowledgeGenerationService.saveManualGenerationFromPreview(any())).willReturn(
                    GenerationExecutionResult.builder().success(true).createdKnowledgeId(42L).message("저장 완료").build());

            // when & then
            mockMvc.perform(post("/admin/generate/save").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"targetDate\":\"2026-12-09\",\"generatedTitle\":\"제목\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.createdKnowledgeId").value(42));
        }

        @Test
        @DisplayName("요청 본문이 JSON이 아니면 400으로 응답한다")
        void saveManualGeneration_malformedJson() throws Exception {
            mockMvc.perform(post("/admin/generate/save").with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("not-json"))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(dailyKnowledgeGenerationService);
        }

        @Test
        @DisplayName("회원 관리 화면은 요청한 페이지 번호로 회원 목록을 조회한다")
        void membersPage() throws Exception {
            // given
            given(adminManagementService.findUsers(2)).willReturn(Page.empty(PageRequest.of(2, 20)));

            // when & then
            mockMvc.perform(get("/admin/members").param("page", "2"))
                    .andExpect(status().isOk())
                    .andExpect(view().name("admin/members"));
            verify(adminManagementService).findUsers(2);
        }
    }
}
