package com.dailydevinsight.config;

import com.dailydevinsight.controller.DemoLoginController;
import com.dailydevinsight.controller.LoginController;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 로그인·데모 입장 요청 한도 필터를 실제 보안 필터와 함께 검증합니다.
 * 설계: docs/02-design/features/login-rate-limit.md §2, T1~T4·T6·T7·T11·T12·T14
 */
@WebMvcTest({LoginController.class, DemoLoginController.class})
@Import({SecurityConfig.class, LoginRateLimitConfig.class, LoginRateLimitFilterTest.TestBeans.class})
@TestPropertySource(properties = {"demo.enabled=true", "demo.user-id=demo"})
class LoginRateLimitFilterTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private MeterRegistry meterRegistry;

    @MockBean
    private UserDetailsService userDetailsService;

    @TestConfiguration
    static class TestBeans {

        @Bean
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-12-16T00:00:00Z"));
        }

        @Bean
        MeterRegistry testMeterRegistry() {
            return new SimpleMeterRegistry();
        }
    }

    @BeforeEach
    void setUp() {
        // 같은 컨텍스트를 공유하므로 테스트마다 창을 넘겨 카운터를 새로 시작한다
        clock.advance(Duration.ofMinutes(2));
        given(userDetailsService.loadUserByUsername(anyString())).willAnswer(invocation ->
                User.withUsername(invocation.getArgument(0)).password("{noop}pw").roles("DEMO").build());
    }

    private static RequestPostProcessor ip(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private MockHttpServletRequestBuilder loginPost(String path, String address) {
        return post(path).with(csrf()).with(ip(address)).param("username", "nobody").param("password", "wrong");
    }

    @Test
    @DisplayName("T1: 같은 IP의 로그인 POST는 5회까지 기존 처리, 6회째 429와 Retry-After")
    void login_sixthAttemptIsRejected() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.1")).andExpect(status().is3xxRedirection());
        }
        mockMvc.perform(loginPost("/login", "10.0.0.1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(content().string(containsString("요청이 너무 많습니다")))
                .andExpect(content().string(containsString("href=\"/login\"")));
    }

    @Test
    @DisplayName("T2: /login과 /admin/login은 한 카운터를 공유하고, 관리자 화면 거절은 관리자 로그인으로 돌아가는 링크를 준다")
    void loginGroupIsShared() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.2")).andExpect(status().is3xxRedirection());
        }
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(loginPost("/admin/login", "10.0.0.2")).andExpect(status().is3xxRedirection());
        }
        mockMvc.perform(loginPost("/admin/login", "10.0.0.2"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().string(containsString("href=\"/admin/login\"")));
    }

    @Test
    @DisplayName("T3: 데모 입장은 10회까지 처리하고 11회째는 컨트롤러에 도달하지 않는다")
    void demoLogin_eleventhIsRejectedBeforeController() throws Exception {
        clearInvocations(userDetailsService);
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/auth/demo-login").with(csrf()).with(ip("10.0.0.3")))
                    .andExpect(status().is3xxRedirection());
        }
        mockMvc.perform(post("/auth/demo-login").with(csrf()).with(ip("10.0.0.3")))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().string(containsString("href=\"/login\"")));

        verify(userDetailsService, times(10)).loadUserByUsername("demo");
    }

    @Test
    @DisplayName("T4: 다른 IP는 별도 한도를 쓰고, 로그인 한도와 데모 한도도 서로 독립이다")
    void differentIpsAndGroupsAreIndependent() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.4"));
        }
        mockMvc.perform(loginPost("/login", "10.0.0.4")).andExpect(status().isTooManyRequests());

        mockMvc.perform(loginPost("/login", "10.0.0.5")).andExpect(status().is3xxRedirection());
        mockMvc.perform(post("/auth/demo-login").with(csrf()).with(ip("10.0.0.4")))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("T5: 1분이 지나면 다시 로그인을 시도할 수 있다")
    void limitResetsAfterWindow() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.6"));
        }
        mockMvc.perform(loginPost("/login", "10.0.0.6")).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofSeconds(60));

        mockMvc.perform(loginPost("/login", "10.0.0.6")).andExpect(status().is3xxRedirection());
    }

    @Test
    @DisplayName("T6: 로그인 화면 GET은 몇 번이든 제한하지 않는다")
    void getRequestsAreNotLimited() throws Exception {
        for (int i = 0; i < 20; i++) {
            mockMvc.perform(get("/login").with(ip("10.0.0.7"))).andExpect(status().isOk());
            mockMvc.perform(get("/admin/login").with(ip("10.0.0.7"))).andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("T7: JSON을 기대하는 요청은 TOO_MANY_REQUESTS JSON으로 거절한다")
    void jsonRequestGetsJsonBody() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.8"));
        }
        mockMvc.perform(loginPost("/login", "10.0.0.8").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errorCode").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.message").value(LoginRateLimitFilter.MESSAGE));
    }

    @Test
    @DisplayName("T12: 한도 필터는 보안 필터보다 먼저 돈다 — 한도를 넘긴 요청은 CSRF 토큰이 없어도 403이 아니라 429이고 세션도 만들지 않는다")
    void filterRunsBeforeSecurityChain() throws Exception {
        assertThat(LoginRateLimitConfig.FILTER_ORDER).isEqualTo(-110);
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.9"));
        }
        MvcResult rejected = mockMvc.perform(post("/login").with(ip("10.0.0.9")))
                .andExpect(status().isTooManyRequests())
                .andReturn();

        assertThat(rejected.getRequest().getSession(false)).isNull();
    }

    @Test
    @DisplayName("T14: 거절할 때마다 그룹별 거절 지표가 1씩 오른다")
    void rejectionsAreCounted() throws Exception {
        double before = meterRegistry.counter(LoginRateLimitFilter.METRIC_NAME, "group", "login").count();
        for (int i = 0; i < 7; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.10"));
        }
        double after = meterRegistry.counter(LoginRateLimitFilter.METRIC_NAME, "group", "login").count();

        assertThat(after - before).isEqualTo(2.0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/login;jsessionid=abc", "/login/", "/LOGIN", "/%6Cogin"})
    @DisplayName("T16: 한도를 넘긴 뒤 경로를 바꿔 보내도 로그인 처리로 우회하지 못한다(429이거나, 인증 자체가 일어나지 않음)")
    void pathVariantsDoNotBypassLimit(String variant) throws Exception {
        String address = "10.0.1." + Math.abs(variant.hashCode() % 200);
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginPost("/login", address));
        }
        clearInvocations(userDetailsService);

        MvcResult result = mockMvc.perform(post(variant).with(csrf()).with(ip(address))
                        .param("username", "nobody").param("password", "wrong"))
                .andReturn();

        if (result.getResponse().getStatus() != 429) {
            verify(userDetailsService, never()).loadUserByUsername(anyString());
        }
    }

    @Test
    @DisplayName("T16: ;jsessionid가 붙은 로그인 요청도 같은 카운터로 센다")
    void semicolonParameterIsCountedAsSamePath() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(loginPost("/login", "10.0.0.11"));
        }
        mockMvc.perform(loginPost("/login;jsessionid=abc", "10.0.0.11"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("T11:앱은 전달 헤더를 직접 해석하지 않으므로, Caddy가 app 프록시에서 위조 가능한 전달 헤더 4종을 지운다")
    void caddyStripsUntrustedForwardingHeaders() throws Exception {
        String caddyfile = Files.readString(Path.of("../deploy/caddy/Caddyfile"));
        int appProxy = caddyfile.indexOf("reverse_proxy app:9090");
        assertThat(appProxy).isPositive();
        String appBlock = caddyfile.substring(appProxy, caddyfile.indexOf('}', appProxy));

        assertThat(appBlock).contains(
                "header_up -Forwarded",
                "header_up -X-Forwarded-Prefix",
                "header_up -X-Forwarded-Port",
                "header_up -X-Forwarded-Ssl"
        );
    }
}
