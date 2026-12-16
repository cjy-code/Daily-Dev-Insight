package com.dailydevinsight.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Actuator 지표가 관리 포트로만 노출되고 앱 포트로는 차단되는지 실제 서버 두 개(앱·관리)를 띄워 확인합니다.
 * 테스트에서는 지표 내보내기가 기본 비활성이므로 @AutoConfigureObservability로 켭니다.
 * 설계: docs/02-design/features/live-demo-monitoring.md §4.3
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "management.server.port=0",
        "spring.datasource.url=jdbc:h2:mem:actuator;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "llm.provider=mock"
})
@AutoConfigureObservability(tracing = false)
class ActuatorSecurityIntegrationTest {

    @LocalServerPort
    private int serverPort;

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    @DisplayName("관리 포트의 Prometheus 엔드포인트는 인증 없이 HTTP 지표를 반환한다")
    void prometheusOnManagementPort_isExposed() {
        // given: 앱 포트로 요청을 한 번 보내 http.server.requests 지표를 만든다
        restTemplate.getForEntity(url(serverPort, "/login"), String.class);

        // when
        ResponseEntity<String> response = restTemplate.getForEntity(url(managementPort, "/actuator/prometheus"), String.class);

        // then
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .contains("http_server_requests_seconds")
                .contains("application=\"daily-dev-insight\"");
    }

    @Test
    @DisplayName("관리 포트의 liveness 헬스 체크는 인증 없이 UP을 반환한다")
    void livenessOnManagementPort_isUp() {
        // when
        ResponseEntity<String> response = restTemplate.getForEntity(url(managementPort, "/actuator/health/liveness"), String.class);

        // then
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    @Test
    @DisplayName("앱 포트로 들어온 Actuator 요청은 로그인 리다이렉트 없이 403으로 거부된다")
    void actuatorOnServerPort_isForbidden() {
        // when
        ResponseEntity<String> prometheus = restTemplate.getForEntity(url(serverPort, "/actuator/prometheus"), String.class);
        ResponseEntity<String> health = restTemplate.getForEntity(url(serverPort, "/actuator/health"), String.class);

        // then
        assertThat(prometheus.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    private String url(int port, String path) {
        return "http://localhost:" + port + path;
    }

    @TestConfiguration
    static class InMemoryCacheConfig {

        /**
         * 운영 RedisCacheManager 대신 사용할 메모리 캐시입니다.
         */
        @Bean
        @Primary
        CacheManager testCacheManager() {
            return new ConcurrentMapCacheManager();
        }
    }
}
