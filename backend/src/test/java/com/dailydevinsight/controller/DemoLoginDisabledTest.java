package com.dailydevinsight.controller;

import com.dailydevinsight.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * demo.enabled 기본값(false)에서 데모 입장이 완전히 닫혀 있는지 검증합니다. (demo-account.md D1·D16)
 */
@WebMvcTest({DemoLoginController.class, LoginController.class})
@Import(SecurityConfig.class)
class DemoLoginDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserDetailsService userDetailsService;

    @Test
    @DisplayName("D1: 데모가 꺼져 있으면 유효한 CSRF 토큰이 있어도 404이고 계정을 조회하지 않는다")
    void disabled_returns404() throws Exception {
        mockMvc.perform(post("/auth/demo-login").with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(unauthenticated());
        verifyNoInteractions(userDetailsService);
    }

    @Test
    @DisplayName("D2: 데모가 꺼져 있어도 CSRF 토큰 없는 요청은 403(CSRF 검사가 먼저)")
    void disabled_withoutCsrf_isForbidden() throws Exception {
        mockMvc.perform(post("/auth/demo-login")).andExpect(status().isForbidden());
        verifyNoInteractions(userDetailsService);
    }

    @Test
    @DisplayName("D16: 데모가 꺼져 있으면 로그인·관리자 로그인 화면에 데모 버튼이 없다")
    void disabled_hidesDemoButtons() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("data-demo-login"))));
        mockMvc.perform(get("/admin/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("data-demo-login"))));
    }
}
