package com.dailydevinsight.integration;

import com.dailydevinsight.admin.repository.CrawlScheduleRepository;
import com.dailydevinsight.admin.repository.GenerationScheduleRepository;
import com.dailydevinsight.admin.repository.PromptTemplateRepository;
import com.dailydevinsight.entity.DailyKnowledge;
import com.dailydevinsight.fixture.UserFixtures;
import com.dailydevinsight.repository.DailyKnowledgeRepository;
import com.dailydevinsight.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 데모 입장부터 관리자·사용자 화면 조회까지 실제 DB(H2)와 두 보안 체인을 거쳐 검증합니다.
 * 설계: docs/02-design/features/demo-account.md D3·D5(체인 간 세션·CSRF 공유), D7(관리자 GET 상태 불변), D7b(조회수)
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:demo-integration;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "llm.provider=mock",
        "management.server.port=0",
        "demo.enabled=true",
        "demo.user-id=demo"
})
@AutoConfigureMockMvc
@Transactional
class DemoAccountIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DailyKnowledgeRepository dailyKnowledgeRepository;

    @Autowired
    private PromptTemplateRepository promptTemplateRepository;

    @Autowired
    private GenerationScheduleRepository generationScheduleRepository;

    @Autowired
    private CrawlScheduleRepository crawlScheduleRepository;

    @Autowired
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        userRepository.save(UserFixtures.user(900L, "demo", "demo@example.invalid", "DEMO", "ACTIVE"));
    }

    @Test
    @DisplayName("관리자 로그인 화면의 데모 버튼으로 입장하면 관리자·사용자 화면을 같은 세션으로 볼 수 있고, 관리자 변경은 막힌다")
    void adminDemoButton_flowsAcrossBothChains() throws Exception {
        MockHttpSession session = enterDemo("/admin/login", "admin", "/admin");

        mockMvc.perform(get("/admin/dashboard").session(session))
                .andExpect(status().isOk())
                .andExpect(authenticated().withUsername("demo").withRoles("DEMO"));
        mockMvc.perform(get("/").session(session)).andExpect(status().isOk());

        // 로그인 후 교체된 CSRF 토큰을 써도 관리자 변경 요청은 권한 부족(403)
        CsrfToken token = csrfTokenOf(mockMvc.perform(get("/admin/dashboard").session(session)).andReturn());
        mockMvc.perform(post("/admin/schedule").session(session)
                        .param(token.getParameterName(), token.getToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/members").session(session)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("D7: 기본값이 이미 있으면 DEMO가 생성·크롤링 관리 화면을 다시 열어도 템플릿·스케줄 행과 내용이 바뀌지 않는다")
    void adminGet_doesNotChangeExistingDefaults() throws Exception {
        MockHttpSession session = enterDemo("/login", "user", "/");
        // 첫 조회: 기본값이 없으면 만든다(설계상 허용된 부수효과)
        mockMvc.perform(get("/admin/generation").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/crawling").session(session)).andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();

        List<String> before = snapshotAdminDefaults();

        mockMvc.perform(get("/admin/generation").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/admin/crawling").session(session)).andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();

        assertThat(snapshotAdminDefaults()).isNotEmpty().isEqualTo(before);
    }

    @Test
    @DisplayName("D7b: DEMO도 상세 조회 시 세션당 한 번 실제 조회수가 1 오른다")
    void detailView_incrementsViewCountOncePerSession() throws Exception {
        Long id = dailyKnowledgeRepository.save(DailyKnowledge.builder()
                .knowledgeDate(LocalDate.of(2026, 12, 15)).category("Backend")
                .title("데모 조회수").summary("요약").detail("본문").viewCount(0L)
                .createdAt(LocalDate.of(2026, 12, 15).atStartOfDay())
                .build()).getId();

        MockHttpSession first = enterDemo("/login", "user", "/");
        mockMvc.perform(get("/insights/knowledge/{id}", id).session(first)).andExpect(status().isOk());
        mockMvc.perform(get("/insights/knowledge/{id}", id).session(first)).andExpect(status().isOk());
        assertThat(viewCountOf(id)).isEqualTo(1L);

        MockHttpSession second = enterDemo("/login", "user", "/");
        mockMvc.perform(get("/insights/knowledge/{id}", id).session(second)).andExpect(status().isOk());
        assertThat(viewCountOf(id)).isEqualTo(2L);
    }

    /**
     * 로그인 화면에서 받은 실제 CSRF 토큰으로 데모 입장 버튼을 누르고, 입장 후 세션을 돌려줍니다.
     */
    private MockHttpSession enterDemo(String loginPage, String target, String expectedRedirect) throws Exception {
        MockHttpSession session = new MockHttpSession();
        CsrfToken token = csrfTokenOf(mockMvc.perform(get(loginPage).session(session))
                .andExpect(status().isOk()).andReturn());

        MvcResult login = mockMvc.perform(post("/auth/demo-login").session(session)
                        .param(token.getParameterName(), token.getToken())
                        .param("target", target))
                .andExpect(redirectedUrl(expectedRedirect))
                .andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }

    private CsrfToken csrfTokenOf(MvcResult result) {
        CsrfToken token = (CsrfToken) result.getRequest().getAttribute(CsrfToken.class.getName());
        assertThat(token).isNotNull();
        return token;
    }

    /**
     * 프롬프트 템플릿과 생성·크롤링 스케줄의 모든 행을 필드 단위 문자열로 만들어, 행 수와 내용 변화를 함께 비교합니다.
     */
    private List<String> snapshotAdminDefaults() {
        List<String> rows = new java.util.ArrayList<>();
        promptTemplateRepository.findAll().forEach(row -> rows.add(describe(row)));
        generationScheduleRepository.findAll().forEach(row -> rows.add(describe(row)));
        crawlScheduleRepository.findAll().forEach(row -> rows.add(describe(row)));
        java.util.Collections.sort(rows);
        return rows;
    }

    private String describe(Object entity) {
        StringBuilder text = new StringBuilder(entity.getClass().getSimpleName());
        for (java.lang.reflect.Field field : entity.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            field.setAccessible(true);
            try {
                text.append('|').append(field.getName()).append('=').append(field.get(entity));
            } catch (IllegalAccessException exception) {
                throw new IllegalStateException(exception);
            }
        }
        return text.toString();
    }

    private Long viewCountOf(Long id) {
        entityManager.flush();
        entityManager.clear();
        return dailyKnowledgeRepository.findById(id).orElseThrow().getViewCount();
    }

    @TestConfiguration
    static class InMemoryCacheConfig {

        @Bean
        @Primary
        CacheManager testCacheManager() {
            return new ConcurrentMapCacheManager();
        }
    }
}
