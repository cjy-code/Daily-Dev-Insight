package com.dailydevinsight.controller;

import com.dailydevinsight.config.SecurityConfig;
import com.dailydevinsight.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuthService authService;

    @MockBean
    private UserDetailsService userDetailsService;

    @Test
    @WithMockUser
    @DisplayName("일반 사용자 로그아웃 후 로그인 페이지로 logout 플래그와 함께 이동한다")
    void logout_ShouldRedirectToLoginWithLogoutFlag() throws Exception {
        mockMvc.perform(post("/auth/logout").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));

        verify(authService).logout(any(), any(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자 로그아웃 후 관리자 로그인 페이지로 logout 플래그와 함께 이동한다")
    void logout_Admin_ShouldRedirectToAdminLoginWithLogoutFlag() throws Exception {
        mockMvc.perform(post("/auth/logout").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/login?logout"));

        verify(authService).logout(any(), any(), any());
    }

    @Test
    @WithMockUser(roles = "ADMIN_VIEWER")
    @DisplayName("ADMIN_VIEWER 로그아웃 후 관리자 로그인 페이지로 이동한다")
    void logout_Viewer_ShouldRedirectToAdminLogin() throws Exception {
        mockMvc.perform(post("/auth/logout").with(csrf()))
                .andExpect(redirectedUrl("/admin/login?logout"));
    }
}
