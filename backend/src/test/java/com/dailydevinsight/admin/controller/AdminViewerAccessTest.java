package com.dailydevinsight.admin.controller;

import com.dailydevinsight.admin.service.AdminManagementService;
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
import com.dailydevinsight.admin.service.AdminStatsData;
import com.dailydevinsight.admin.entity.CrawlSchedule;
import com.dailydevinsight.admin.entity.GenerationSchedule;
import com.dailydevinsight.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 열람 전용(ADMIN_VIEWER) 계정의 조회 허용과 변경 차단을 실제 보안 필터로 검증합니다.
 */
@WebMvcTest(AdminPageController.class)
@Import(SecurityConfig.class)
@WithMockUser(roles = "ADMIN_VIEWER")
class AdminViewerAccessTest {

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
    @DisplayName("ADMIN_VIEWER 대시보드는 읽기 전용 표시를 하고 회원 관리 메뉴를 숨긴다")
    void dashboard_ShouldRenderReadonlyWithoutMembersMenu() throws Exception {
        given(adminManagementService.getAdminStats()).willReturn(AdminStatsData.builder().build());

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-admin-readonly")))
                .andExpect(content().string(not(containsString("/admin/members"))));
    }

    @Test
    @DisplayName("ADMIN_VIEWER도 생성·크롤링 관리 화면은 조회할 수 있다")
    void generationAndCrawlingPages_ShouldRender() throws Exception {
        given(generationScheduleService.getOrCreateSchedule()).willReturn(GenerationSchedule.builder().build());
        given(crawlScheduleService.getOrCreateSchedule()).willReturn(CrawlSchedule.builder().build());

        mockMvc.perform(get("/admin/generation")).andExpect(status().isOk());
        mockMvc.perform(get("/admin/crawling")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("ADMIN_VIEWER의 생성 작성 화면은 입력이 비활성화(inert)된다")
    void composePage_ShouldBeInert() throws Exception {
        mockMvc.perform(get("/admin/generation/compose")
                        .param("targetDate", "2026-12-02").param("category", "Backend")
                        .param("tone", "t").param("difficulty", "d"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("inert=\"inert\"")));
    }

    @Test
    @DisplayName("ADMIN_VIEWER는 회원 관리 화면에 접근할 수 없다")
    void members_ShouldBeForbidden() throws Exception {
        mockMvc.perform(get("/admin/members")).andExpect(status().isForbidden());
        verifyNoInteractions(adminManagementService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/admin/generate/preview", "/admin/generate/preview/image-refresh", "/admin/generate/save",
            "/admin/weekly-insight/generate", "/admin/daily-trend/generate", "/admin/members/1/update",
            "/admin/schedule", "/admin/crawling/run", "/admin/crawling/schedule", "/admin/crawling/preview",
            "/admin/crawling/presets", "/admin/prompts", "/admin/posts/knowledge/1/delete",
            "/admin/posts/news/1/update", "/admin/future-mutation"
    })
    @DisplayName("ADMIN_VIEWER의 모든 관리자 POST 요청은 403으로 막히고 서비스가 호출되지 않는다")
    void post_ShouldBeForbidden(String path) throws Exception {
        mockMvc.perform(post(path).with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(adminManagementService, dailyKnowledgeGenerationService, weeklyAiInsightService,
                dailyTrendInsightService, generationScheduleService, crawlScheduleService,
                techNewsCrawlingService, crawlConditionPresetService, promptTemplateService);
    }

    @Test
    @DisplayName("ADMIN_VIEWER의 JSON POST 요청은 READ_ONLY_ACCOUNT 오류 JSON으로 403 응답한다")
    void jsonPost_ShouldReturnJson403() throws Exception {
        mockMvc.perform(post("/admin/generate/preview").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("READ_ONLY_ACCOUNT"));
    }

    @Test
    @DisplayName("ADMIN_VIEWER의 Accept만 JSON인 POST 요청도 JSON 403으로 응답한다")
    void acceptJsonPost_ShouldReturnJson403() throws Exception {
        mockMvc.perform(post("/admin/schedule").with(csrf()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("READ_ONLY_ACCOUNT"))
                .andExpect(jsonPath("$.message").value("열람 전용 계정은 사용할 수 없는 기능입니다."));
    }
}
