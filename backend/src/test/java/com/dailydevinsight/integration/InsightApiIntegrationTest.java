package com.dailydevinsight.integration;

import com.dailydevinsight.entity.DailyKnowledge;
import com.dailydevinsight.fixture.ContentFixtures;
import com.dailydevinsight.fixture.UserFixtures;
import com.dailydevinsight.repository.DailyKnowledgeRepository;
import com.dailydevinsight.repository.InsightLikeRepository;
import com.dailydevinsight.repository.TechNewsRepository;
import com.dailydevinsight.repository.UserRepository;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 전체 애플리케이션 컨텍스트(보안 필터 → Controller → Service → JPA)를 띄워 계층 간 연결을 확인합니다.
 * 외부 의존성은 모두 대체합니다: Oracle → 내장 H2, Redis 캐시 → 메모리 캐시, OpenAI → Mock LLM 클라이언트.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:integration;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "llm.provider=mock",
        // 관리 포트(Actuator)는 MOCK 환경에서도 실제 서버를 띄우므로, 로컬에서 9091을 쓰는 프로세스와 충돌하지 않게 임의 포트를 쓴다.
        "management.server.port=0"
})
@AutoConfigureMockMvc
@Transactional
class InsightApiIntegrationTest {

    private static final LocalDate TARGET_DATE = LocalDate.of(2026, 12, 8);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DailyKnowledgeRepository dailyKnowledgeRepository;

    @Autowired
    private TechNewsRepository techNewsRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private InsightLikeRepository insightLikeRepository;

    private Long knowledgeId;

    @BeforeEach
    void setUp() {
        knowledgeId = dailyKnowledgeRepository.save(DailyKnowledge.builder()
                .knowledgeDate(TARGET_DATE)
                .category("Backend")
                .title("트랜잭션 격리 수준 정리")
                .summary("요약")
                .detail("본문")
                .viewCount(0L)
                .createdAt(TARGET_DATE.atStartOfDay())
                .build()).getId();
        techNewsRepository.save(ContentFixtures.news(1L, TARGET_DATE, "Spring Boot 3.4 출시", "https://example.com/news/1", 0));
        userRepository.save(UserFixtures.activeUser());
    }

    @Test
    @WithMockUser(username = UserFixtures.LOGIN_ID)
    @DisplayName("DB에 저장된 그날의 지식·뉴스가 /api/insights 응답 JSON까지 그대로 전달된다")
    void getInsights_readsFromDatabase() throws Exception {
        mockMvc.perform(get("/api/insights").param("date", TARGET_DATE.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(TARGET_DATE.toString()))
                .andExpect(jsonPath("$.dailyKnowledgeList[*].title").value(hasItem("트랜잭션 격리 수준 정리")))
                .andExpect(jsonPath("$.techNewsList[*].title").value(hasItem("Spring Boot 3.4 출시")));
    }

    @Test
    @WithMockUser(username = UserFixtures.LOGIN_ID)
    @DisplayName("좋아요를 두 번 토글하면 DB에 저장됐다가 삭제되고, 응답 개수도 1 → 0으로 바뀐다")
    void toggleLike_persistsThroughAllLayers() throws Exception {
        // when: 첫 번째 토글
        mockMvc.perform(post("/api/insights/knowledge/{id}/likes/toggle", knowledgeId).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.count").value(1));

        // then
        assertThat(insightLikeRepository.countByContentTypeAndContentId("KNOWLEDGE", knowledgeId)).isEqualTo(1);

        // when: 두 번째 토글
        mockMvc.perform(post("/api/insights/knowledge/{id}/likes/toggle", knowledgeId).with(csrf()))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.count").value(0));

        // then
        assertThat(insightLikeRepository.countByContentTypeAndContentId("KNOWLEDGE", knowledgeId)).isZero();
    }

    @Test
    @WithMockUser(username = "ghost")
    @DisplayName("인증은 됐지만 DB에 없는 사용자의 좋아요 요청은 401로 거부되고 아무것도 저장하지 않는다")
    void toggleLike_unknownUser() throws Exception {
        mockMvc.perform(post("/api/insights/knowledge/{id}/likes/toggle", knowledgeId).with(csrf()))
                .andExpect(status().isUnauthorized());

        assertThat(insightLikeRepository.count()).isZero();
    }

    @TestConfiguration
    static class InMemoryCacheConfig {

        /**
         * 운영 RedisCacheManager 대신 사용할 메모리 캐시입니다. @Cacheable 동작은 그대로 유지됩니다.
         */
        @Bean
        @Primary
        CacheManager testCacheManager() {
            return new ConcurrentMapCacheManager();
        }
    }
}
