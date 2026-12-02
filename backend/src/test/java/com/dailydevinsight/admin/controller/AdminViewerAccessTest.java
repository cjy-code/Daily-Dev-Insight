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
    void dashboard_ShouldRenderReadonlyWithoutMembersMenu() throws Exception {
        given(adminManagementService.getAdminStats()).willReturn(AdminStatsData.builder().build());

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-admin-readonly")))
                .andExpect(content().string(not(containsString("/admin/members"))));
    }

    @Test
    void generationAndCrawlingPages_ShouldRender() throws Exception {
        given(generationScheduleService.getOrCreateSchedule()).willReturn(GenerationSchedule.builder().build());
        given(crawlScheduleService.getOrCreateSchedule()).willReturn(CrawlSchedule.builder().build());

        mockMvc.perform(get("/admin/generation")).andExpect(status().isOk());
        mockMvc.perform(get("/admin/crawling")).andExpect(status().isOk());
    }

    @Test
    void composePage_ShouldBeInert() throws Exception {
        mockMvc.perform(get("/admin/generation/compose")
                        .param("targetDate", "2026-12-02").param("category", "Backend")
                        .param("tone", "t").param("difficulty", "d"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("inert=\"inert\"")));
    }

    @Test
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
    void post_ShouldBeForbidden(String path) throws Exception {
        mockMvc.perform(post(path).with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(adminManagementService, dailyKnowledgeGenerationService, weeklyAiInsightService,
                dailyTrendInsightService, generationScheduleService, crawlScheduleService,
                techNewsCrawlingService, crawlConditionPresetService, promptTemplateService);
    }

    @Test
    void jsonPost_ShouldReturnJson403() throws Exception {
        mockMvc.perform(post("/admin/generate/preview").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("READ_ONLY_ACCOUNT"));
    }
}
