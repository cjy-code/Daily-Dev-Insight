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
 * 데모(DEMO) 계정의 관리자 화면 조회 허용과 변경 차단을 실제 보안 필터로 검증합니다. (demo-account.md D6·D7·D9·D11)
 */
@WebMvcTest(AdminPageController.class)
@Import(SecurityConfig.class)
@WithMockUser(username = "demo", roles = "DEMO")
class AdminDemoAccessTest {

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
    @DisplayName("DEMO 대시보드는 읽기 전용 표시를 하고 회원 관리 메뉴를 숨긴다")
    void dashboard_ShouldRenderReadonlyWithoutMembersMenu() throws Exception {
        given(adminManagementService.getAdminStats()).willReturn(AdminStatsData.builder().build());

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-admin-readonly")))
                .andExpect(content().string(not(containsString("/admin/members"))));
    }

    @Test
    @DisplayName("DEMO도 생성·크롤링 관리 화면은 조회할 수 있다")
    void generationAndCrawlingPages_ShouldRender() throws Exception {
        given(generationScheduleService.getOrCreateSchedule()).willReturn(GenerationSchedule.builder().build());
        given(crawlScheduleService.getOrCreateSchedule()).willReturn(CrawlSchedule.builder().build());

        mockMvc.perform(get("/admin/generation")).andExpect(status().isOk());
        mockMvc.perform(get("/admin/crawling")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("DEMO의 생성 작성 화면은 입력이 비활성화(inert)된다")
    void composePage_ShouldBeInert() throws Exception {
        mockMvc.perform(get("/admin/generation/compose")
                        .param("targetDate", "2026-12-02").param("category", "Backend")
                        .param("tone", "t").param("difficulty", "d"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("inert=\"inert\"")));
    }

    @Test
    @DisplayName("DEMO는 회원 관리 화면에 접근할 수 없다")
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
            "/admin/posts/news/1/update", "/admin/posts/knowledge/1/update", "/admin/posts/news/1/delete",
            "/admin/posts/knowledge/1/thumbnail", "/admin/posts/knowledge/1/thumbnail/delete",
            "/admin/posts/news/1/thumbnail", "/admin/posts/news/1/thumbnail/delete",
            "/admin/prompts/1/activate", "/admin/prompts/1/toggle-active", "/admin/prompts/1/delete",
            "/admin/weekly-insight/1/toggle-visible", "/admin/daily-trend/1/toggle-visible",
            "/admin/future-mutation"
    })
    @DisplayName("DEMO의 모든 관리자 POST 요청은 403으로 막히고 서비스가 호출되지 않는다")
    void post_ShouldBeForbidden(String path) throws Exception {
        mockMvc.perform(post(path).with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(adminManagementService, dailyKnowledgeGenerationService, weeklyAiInsightService,
                dailyTrendInsightService, generationScheduleService, crawlScheduleService,
                techNewsCrawlingService, crawlConditionPresetService, promptTemplateService);
    }

    @Test
    @DisplayName("DEMO의 JSON POST 요청은 READ_ONLY_ACCOUNT 오류 JSON으로 403 응답한다")
    void jsonPost_ShouldReturnJson403() throws Exception {
        mockMvc.perform(post("/admin/generate/preview").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("READ_ONLY_ACCOUNT"));
    }

    @Test
    @DisplayName("D7: DEMO가 관리자 화면을 조회해도 기존 기본값이 있으면 새로 저장하지 않는다(조회 전용 서비스만 호출)")
    void adminGet_DoesNotCallMutationServices() throws Exception {
        given(adminManagementService.getAdminStats()).willReturn(AdminStatsData.builder().build());
        given(generationScheduleService.getOrCreateSchedule()).willReturn(GenerationSchedule.builder().build());
        given(crawlScheduleService.getOrCreateSchedule()).willReturn(CrawlSchedule.builder().build());

        mockMvc.perform(get("/admin/dashboard")).andExpect(status().isOk());
        mockMvc.perform(get("/admin/generation")).andExpect(status().isOk());
        mockMvc.perform(get("/admin/crawling")).andExpect(status().isOk());

        org.mockito.Mockito.verify(generationScheduleService, org.mockito.Mockito.never()).updateSchedule(org.mockito.ArgumentMatchers.any());
        // 대시보드는 주간·트렌드 서비스의 조회 메서드를 쓰므로, 생성·크롤링 실행 서비스만 호출되지 않았는지 본다
        org.mockito.Mockito.verifyNoInteractions(dailyKnowledgeGenerationService, techNewsCrawlingService);
    }

    @Test
    @DisplayName("D9: DEMO 대시보드는 데모 배너와 사용자 화면 링크를 보여준다")
    void dashboard_ShouldShowDemoBanner() throws Exception {
        given(adminManagementService.getAdminStats()).willReturn(AdminStatsData.builder().build());

        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-demo-banner")))
                .andExpect(content().string(containsString("데모 모드")))
                .andExpect(content().string(containsString("<a href=\"/\">사용자 화면으로</a>")));
    }

    @Test
    @DisplayName("D11: Accept만 JSON인 DEMO 관리자 POST도 JSON 403과 데모 안내 메시지를 받는다")
    void acceptJsonPost_ShouldReturnJson403WithDemoMessage() throws Exception {
        mockMvc.perform(post("/admin/schedule").with(csrf()).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("READ_ONLY_ACCOUNT"))
                .andExpect(jsonPath("$.message").value("데모 계정에서는 사용할 수 없는 기능입니다."));
    }

    @Test
    @DisplayName("D9: DEMO의 화면(HTML) POST 거부는 대시보드로 돌아가는 안내 HTML이다")
    void htmlPost_ShouldReturnHtml403() throws Exception {
        mockMvc.perform(post("/admin/schedule").with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(content().string(containsString("데모 계정에서는 사용할 수 없는 기능입니다.")))
                .andExpect(content().string(containsString("/admin/dashboard")));
    }
}
