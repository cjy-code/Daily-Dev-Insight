package com.dailydevinsight.controller;

import com.dailydevinsight.config.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 원클릭 데모 입장(POST /auth/demo-login)을 실제 보안 필터와 함께 검증합니다.
 * 설계: docs/02-design/features/demo-account.md §2.5, 테스트 D2~D5b
 */
@WebMvcTest({DemoLoginController.class, LoginController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"demo.enabled=true", "demo.user-id=demo"})
class DemoLoginControllerTest {

    private static final String PW = "{noop}unused";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUpDemoAccount() {
        givenDemoAccount(User.withUsername("demo").password(PW).roles("DEMO").build());
    }

    private void givenDemoAccount(UserDetails account) {
        given(userDetailsService.loadUserByUsername("demo")).willReturn(account);
    }

    @Test
    @DisplayName("D2: CSRF 토큰 없이 데모 입장을 요청하면 403이고 인증되지 않는다")
    void withoutCsrf_isForbidden() throws Exception {
        mockMvc.perform(post("/auth/demo-login"))
                .andExpect(status().isForbidden())
                .andExpect(unauthenticated());
    }

    @ParameterizedTest(name = "target={0} → {1}")
    @CsvSource(value = {
            "user, /",
            "admin, /admin",
            "NULL, /",
            "'', /",
            "//evil.example, /",
            "https://evil.example, /",
            "'user,admin', /"
    }, nullValues = "NULL")
    @DisplayName("D3: DEMO·활성 계정이면 인증되고, 이동 대상은 user/admin 두 값만 허용한다")
    void validDemoAccount_authenticatesAndRedirectsToWhitelistedTarget(String target, String expectedPath) throws Exception {
        var request = post("/auth/demo-login").with(csrf());
        if (target != null) {
            request = request.param("target", target);
        }

        mockMvc.perform(request)
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(expectedPath))
                .andExpect(authenticated().withUsername("demo").withRoles("DEMO"));
    }

    @Test
    @DisplayName("D3: 같은 이름의 target이 여러 개면 기본 경로(/)로 이동한다")
    void multipleTargets_redirectToRoot() throws Exception {
        mockMvc.perform(post("/auth/demo-login").with(csrf()).param("target", "admin", "user"))
                .andExpect(redirectedUrl("/"))
                .andExpect(authenticated().withRoles("DEMO"));
    }

    @Test
    @DisplayName("D4: 설정된 데모 계정이 없으면 인증하지 않고 안내 화면으로 보낸다")
    void missingAccount_isUnavailable() throws Exception {
        given(userDetailsService.loadUserByUsername("demo")).willThrow(new UsernameNotFoundException("demo"));

        mockMvc.perform(post("/auth/demo-login").with(csrf()))
                .andExpect(redirectedUrl("/login?demoUnavailable"))
                .andExpect(unauthenticated());
    }

    @ParameterizedTest(name = "role={0}")
    @CsvSource({"ADMIN", "USER", "ADMIN_VIEWER"})
    @DisplayName("D4: 설정이 DEMO가 아닌 계정을 가리키면 인증하지 않는다(관리자 로그인 우회 방지)")
    void nonDemoRole_isUnavailable(String role) throws Exception {
        givenDemoAccount(User.withUsername("demo").password(PW).roles(role).build());

        mockMvc.perform(post("/auth/demo-login").with(csrf()).param("target", "admin"))
                .andExpect(redirectedUrl("/login?demoUnavailable"))
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("D4: DEMO와 다른 권한을 함께 가진 계정도 인증하지 않는다")
    void demoWithExtraRole_isUnavailable() throws Exception {
        givenDemoAccount(User.withUsername("demo").password(PW).roles("DEMO", "ADMIN").build());

        mockMvc.perform(post("/auth/demo-login").with(csrf()))
                .andExpect(redirectedUrl("/login?demoUnavailable"))
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("D4: 비활성(INACTIVE) 데모 계정은 인증하지 않는다")
    void disabledDemoAccount_isUnavailable() throws Exception {
        givenDemoAccount(User.withUsername("demo").password(PW).roles("DEMO").disabled(true).build());

        mockMvc.perform(post("/auth/demo-login").with(csrf()))
                .andExpect(redirectedUrl("/login?demoUnavailable"))
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("D5: 입장하면 세션 ID와 CSRF 토큰이 바뀌고, 다음 요청도 DEMO로 인증된다")
    void demoLogin_rotatesSessionAndCsrfToken_andPersistsAuthentication() throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult loginPage = mockMvc.perform(get("/login").session(session)).andReturn();
        CsrfToken tokenBefore = (CsrfToken) loginPage.getRequest().getAttribute(CsrfToken.class.getName());
        String sessionIdBefore = session.getId();

        MvcResult login = mockMvc.perform(post("/auth/demo-login").session(session)
                        .param(tokenBefore.getParameterName(), tokenBefore.getToken())
                        .param("target", "user"))
                .andExpect(redirectedUrl("/"))
                .andReturn();

        MockHttpSession sessionAfter = (MockHttpSession) login.getRequest().getSession(false);
        assertThat(sessionAfter).isNotNull();
        assertThat(sessionAfter.getId()).isNotEqualTo(sessionIdBefore);

        // 다음 요청에서도 세션의 인증이 유지된다
        mockMvc.perform(get("/login").session(sessionAfter))
                .andExpect(authenticated().withUsername("demo").withRoles("DEMO"));

        // 입장 전 CSRF 토큰은 더 이상 쓸 수 없다
        mockMvc.perform(post("/auth/demo-login").session(sessionAfter)
                        .param(tokenBefore.getParameterName(), tokenBefore.getToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("D5b: USER로 로그인한 상태에서 데모 입장을 누르면 DEMO 인증으로 교체된다")
    void loggedInUser_isReplacedByDemo() throws Exception {
        // 실제 세션에 USER 인증을 넣어 둔다(테스트용 user() 처리기는 세션을 거치지 않아 교체 여부를 볼 수 없음)
        MockHttpSession session = new MockHttpSession();
        var userAuth = UsernamePasswordAuthenticationToken.authenticated(
                User.withUsername("user01").password(PW).roles("USER").build(), null,
                java.util.List.of(new SimpleGrantedAuthority("ROLE_USER")));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new SecurityContextImpl(userAuth));
        mockMvc.perform(get("/login").session(session))
                .andExpect(authenticated().withUsername("user01"));

        MvcResult login = mockMvc.perform(post("/auth/demo-login").session(session).with(csrf()))
                .andExpect(redirectedUrl("/"))
                .andReturn();

        MockHttpSession sessionAfter = (MockHttpSession) login.getRequest().getSession(false);
        mockMvc.perform(get("/login").session(sessionAfter))
                .andExpect(authenticated().withUsername("demo").withRoles("DEMO"));
    }

    @Test
    @DisplayName("D12: 데모 계정은 아이디·비밀번호 폼 로그인으로 들어올 수 없다")
    void demoFormLogin_isRejected() throws Exception {
        // 인증 성공 후 자격 증명이 지워지므로(eraseCredentials) 요청마다 새 객체를 돌려준다
        given(userDetailsService.loadUserByUsername("demo")).willAnswer(invocation ->
                User.withUsername("demo").password("{noop}pw").roles("DEMO").build());

        assertFormLoginRejected("/login", "/mypage");
        assertFormLoginRejected("/admin/login", "/admin/dashboard");
    }

    /**
     * 폼 로그인이 거부된 뒤, 같은 브라우저 세션으로 보호 화면을 열어도 인증되지 않은 상태인지 확인합니다.
     */
    private void assertFormLoginRejected(String loginPath, String protectedPath) throws Exception {
        MockHttpSession session = new MockHttpSession();
        MvcResult result = mockMvc.perform(post(loginPath).session(session).with(csrf())
                        .param("username", "demo").param("password", "pw"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl(loginPath + "?error"))
                .andExpect(unauthenticated())
                .andReturn();

        // 거부 처리에서 세션이 무효화되면 브라우저는 새 세션으로 다음 요청을 보낸다
        MockHttpSession next = (MockHttpSession) result.getRequest().getSession(false);
        mockMvc.perform(get(protectedPath).session(next != null ? next : new MockHttpSession()))
                .andExpect(status().is3xxRedirection())
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("D16: 데모가 켜져 있으면 두 로그인 화면에 각자의 target으로 데모 버튼이 보인다")
    void enabled_showsDemoButtons() throws Exception {
        org.jsoup.nodes.Document userPage = org.jsoup.Jsoup.parse(
                mockMvc.perform(get("/login")).andReturn().getResponse().getContentAsString());
        org.jsoup.nodes.Document adminPage = org.jsoup.Jsoup.parse(
                mockMvc.perform(get("/admin/login")).andReturn().getResponse().getContentAsString());

        assertThat(userPage.select("form[data-demo-login] input[name=target]").attr("value")).isEqualTo("user");
        assertThat(userPage.select("form[data-demo-login] input[name=_csrf]")).hasSize(1);
        assertThat(adminPage.select("form[data-demo-login] input[name=target]").attr("value")).isEqualTo("admin");
        assertThat(adminPage.select("form[data-demo-login] input[name=_csrf]")).hasSize(1);
    }

    @Test
    @DisplayName("D16: demoUnavailable로 돌아오면 안내 문구를 한 번 보여준다")
    void demoUnavailable_showsNotice() throws Exception {
        MvcResult redirect = mockMvc.perform(get("/login").param("demoUnavailable", ""))
                .andExpect(redirectedUrl("/login"))
                .andReturn();

        mockMvc.perform(get("/login").flashAttrs(redirect.getFlashMap()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("지금은 데모를 이용할 수 없습니다.")));
    }

    @Test
    @DisplayName("D16: 데모가 켜져 있으면 기본 탭은 데모 체험이고, 로그인 실패로 돌아오면 계정 로그인 탭이 선택된다")
    void loginMode_defaultsToDemo_butAccountAfterLoginError() throws Exception {
        org.jsoup.nodes.Document fresh = org.jsoup.Jsoup.parse(
                mockMvc.perform(get("/login")).andReturn().getResponse().getContentAsString());
        assertThat(fresh.selectFirst("#loginModeDemo").hasAttr("checked")).isTrue();
        assertThat(fresh.selectFirst("#loginModeAccount").hasAttr("checked")).isFalse();

        MvcResult errorRedirect = mockMvc.perform(get("/login").param("error", "")).andReturn();
        org.jsoup.nodes.Document afterError = org.jsoup.Jsoup.parse(
                mockMvc.perform(get("/login").flashAttrs(errorRedirect.getFlashMap()))
                        .andReturn().getResponse().getContentAsString());
        assertThat(afterError.selectFirst("#loginModeAccount").hasAttr("checked")).isTrue();
        assertThat(afterError.selectFirst("#loginModeDemo").hasAttr("checked")).isFalse();

        MvcResult adminErrorRedirect = mockMvc.perform(get("/admin/login").param("error", "")).andReturn();
        org.jsoup.nodes.Document adminAfterError = org.jsoup.Jsoup.parse(
                mockMvc.perform(get("/admin/login").flashAttrs(adminErrorRedirect.getFlashMap()))
                        .andReturn().getResponse().getContentAsString());
        assertThat(adminAfterError.selectFirst("#loginModeAccount").hasAttr("checked")).isTrue();
    }
}
