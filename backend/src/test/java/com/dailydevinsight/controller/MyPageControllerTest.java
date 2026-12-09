package com.dailydevinsight.controller;

import com.dailydevinsight.config.SecurityConfig;
import com.dailydevinsight.dto.MyPageActivityDTO;
import com.dailydevinsight.entity.User;
import com.dailydevinsight.service.MyPageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(MyPageController.class)
@Import(SecurityConfig.class)
class MyPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private MyPageService myPageService;

    @MockBean
    private UserDetailsService userDetailsService;

    /**
     * @date 2026-04-20
     * @desc 인증 사용자 요청 시 마이페이지 메인 화면이 렌더링되는지 검증합니다.
     */
    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("인증 사용자 요청 시 마이페이지 메인 화면이 렌더링된다")
    void myPageMain_WithAuthenticatedUser_ShouldRenderMainView() throws Exception {
        given(myPageService.getMyProfile(anyString())).willReturn(createUser());
        given(myPageService.getMyActivity(anyString(), anyInt(), anyInt())).willReturn(createActivity());

        mockMvc.perform(get("/mypage"))
                .andExpect(status().isOk())
                .andExpect(view().name("mypage/main"));
    }

    /**
     * @date 2026-04-20
     * @desc 비인증 사용자 접근 시 로그인 페이지로 리다이렉트되는지 검증합니다.
     */
    @Test
    @DisplayName("비인증 사용자 접근 시 로그인 페이지로 리다이렉트된다")
    void myPageMain_WithoutAuthentication_ShouldRedirectToLogin() throws Exception {
        mockMvc.perform(get("/mypage"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("http://localhost/login"));
    }

    /**
     * @date 2026-08-07
     * @desc 마이페이지 GET 흐름에서 로그인 사용자 정보가 없으면 오류 메시지와 함께 로그인 화면으로 이동하는지 검증합니다.
     */
    @Test
    @WithMockUser(username = " ", roles = "USER")
    @DisplayName("마이페이지 GET 흐름에서 로그인 사용자 정보가 없으면 오류 메시지와 함께 로그인 화면으로 이동한다")
    void myPageMain_WithBlankAuthenticationName_ShouldRedirectToLoginWithErrorMessage() throws Exception {
        mockMvc.perform(get("/mypage"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"))
                .andExpect(flash().attribute("errorMessage", "로그인 사용자 정보가 없습니다."));
    }

    /**
     * @date 2026-04-20
     * @desc 비밀번호 변경 요청이 성공하면 비밀번호 페이지로 리다이렉트되는지 검증합니다.
     */
    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("비밀번호 변경 요청이 성공하면 비밀번호 페이지로 리다이렉트된다")
    void changePassword_WithValidRequest_ShouldRedirectPasswordPage() throws Exception {
        doNothing().when(myPageService).changePassword(anyString(), anyString(), anyString(), anyString());

        mockMvc.perform(post("/mypage/password")
                        .with(csrf())
                        .param("currentPassword", "oldpass123")
                        .param("newPassword", "newpass123")
                        .param("newPasswordConfirm", "newpass123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/mypage/password"));
    }

    /**
     * @date 2026-04-20
     * @desc 회원탈퇴 요청이 성공하면 로그인 페이지로 리다이렉트되는지 검증합니다.
     */
    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("회원탈퇴 요청이 성공하면 로그인 페이지로 리다이렉트된다")
    void withdraw_WithValidRequest_ShouldRedirectLoginPage() throws Exception {
        doNothing().when(myPageService).withdraw(anyString(), anyString());

        mockMvc.perform(post("/mypage/withdraw")
                        .with(csrf())
                        .param("currentPassword", "oldpass123")
                        .param("agreeWithdraw", "Y"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?withdraw"));
    }

    @ParameterizedTest(name = "[{index}] GET {0} → {1}")
    @CsvSource({
            "/mypage/profile, mypage/profile",
            "/mypage/password, mypage/password",
            "/mypage/withdraw, mypage/withdraw",
            "/mypage/activity, mypage/activity"
    })
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("마이페이지 하위 메뉴는 로그인 사용자 프로필과 현재 메뉴를 모델에 담아 렌더링한다")
    void subPages_renderWithProfile(String path, String viewName) throws Exception {
        // given
        given(myPageService.getMyProfile("user01")).willReturn(createUser());
        given(myPageService.getMyActivity(anyString(), anyInt(), anyInt())).willReturn(createActivity());

        // when & then
        mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(view().name(viewName))
                .andExpect(model().attributeExists("profile", "currentMenu"));
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("활동 내역의 페이지 번호 파라미터를 서비스에 그대로 전달한다")
    void activity_passesPageParams() throws Exception {
        // given
        given(myPageService.getMyProfile("user01")).willReturn(createUser());
        given(myPageService.getMyActivity("user01", 2, 3)).willReturn(createActivity());

        // when & then
        mockMvc.perform(get("/mypage/activity").param("bookmarkPage", "2").param("likePage", "3"))
                .andExpect(status().isOk());
        verify(myPageService).getMyActivity("user01", 2, 3);
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("회원정보 수정 성공 시 성공 메시지와 함께 프로필 화면으로 리다이렉트한다")
    void updateProfile_success() throws Exception {
        mockMvc.perform(post("/mypage/profile").with(csrf())
                        .param("name", "새이름")
                        .param("email", "new@example.com"))
                .andExpect(redirectedUrl("/mypage/profile"))
                .andExpect(flash().attribute("successMessage", "회원정보가 수정되었습니다."));

        verify(myPageService).updateProfile("user01", "새이름", "new@example.com");
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("회원정보 검증에 실패하면 서비스 메시지를 errorMessage로 담아 프로필 화면으로 돌아간다")
    void updateProfile_validationFailure() throws Exception {
        // given
        doThrow(new IllegalArgumentException("이미 사용 중인 이메일입니다."))
                .when(myPageService).updateProfile(anyString(), anyString(), anyString());

        // when & then
        mockMvc.perform(post("/mypage/profile").with(csrf())
                        .param("name", "새이름")
                        .param("email", "dup@example.com"))
                .andExpect(redirectedUrl("/mypage/profile"))
                .andExpect(flash().attribute("errorMessage", "이미 사용 중인 이메일입니다."));
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("필수 파라미터(email)가 빠지면 400으로 응답하고 서비스를 호출하지 않는다")
    void updateProfile_missingParam() throws Exception {
        mockMvc.perform(post("/mypage/profile").with(csrf()).param("name", "새이름"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(myPageService);
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("비밀번호 변경 검증에 실패하면 errorMessage를 담아 비밀번호 화면으로 돌아간다")
    void changePassword_validationFailure() throws Exception {
        // given
        doThrow(new IllegalArgumentException("현재 비밀번호가 일치하지 않습니다."))
                .when(myPageService).changePassword(anyString(), anyString(), anyString(), anyString());

        // when & then
        mockMvc.perform(post("/mypage/password").with(csrf())
                        .param("currentPassword", "wrong")
                        .param("newPassword", "newpass123")
                        .param("newPasswordConfirm", "newpass123"))
                .andExpect(redirectedUrl("/mypage/password"))
                .andExpect(flash().attribute("errorMessage", "현재 비밀번호가 일치하지 않습니다."));
    }

    @ParameterizedTest(name = "[{index}] agreeWithdraw={0}")
    @NullSource
    @ValueSource(strings = {"N", ""})
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("탈퇴 동의 체크가 없으면 서비스를 호출하지 않고 탈퇴 화면으로 돌아간다")
    void withdraw_withoutAgreement(String agreeWithdraw) throws Exception {
        // given
        MockHttpServletRequestBuilder request = post("/mypage/withdraw").with(csrf()).param("currentPassword", "pw");
        if (agreeWithdraw != null) {
            request.param("agreeWithdraw", agreeWithdraw);
        }

        // when & then
        mockMvc.perform(request)
                .andExpect(redirectedUrl("/mypage/withdraw"))
                .andExpect(flash().attribute("errorMessage", "탈퇴 동의 체크가 필요합니다."));
        verifyNoInteractions(myPageService);
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("탈퇴 시 비밀번호가 틀리면 로그아웃하지 않고 탈퇴 화면으로 돌아간다")
    void withdraw_wrongPassword() throws Exception {
        // given
        doThrow(new IllegalArgumentException("비밀번호가 일치하지 않습니다."))
                .when(myPageService).withdraw("user01", "wrong");

        // when & then
        mockMvc.perform(post("/mypage/withdraw").with(csrf())
                        .param("currentPassword", "wrong")
                        .param("agreeWithdraw", "y"))
                .andExpect(redirectedUrl("/mypage/withdraw"))
                .andExpect(flash().attribute("errorMessage", "비밀번호가 일치하지 않습니다."))
                .andExpect(authenticated());
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("탈퇴에 성공하면 보안 컨텍스트를 비워 즉시 로그아웃시킨다")
    void withdraw_success_logsOut() throws Exception {
        mockMvc.perform(post("/mypage/withdraw").with(csrf())
                        .param("currentPassword", "pw")
                        .param("agreeWithdraw", "Y"))
                .andExpect(redirectedUrl("/login?withdraw"))
                .andExpect(unauthenticated());
    }

    @Test
    @WithMockUser(username = "user01", roles = "USER")
    @DisplayName("CSRF 토큰 없이 탈퇴를 요청하면 403으로 막는다")
    void withdraw_withoutCsrf() throws Exception {
        mockMvc.perform(post("/mypage/withdraw")
                        .param("currentPassword", "pw")
                        .param("agreeWithdraw", "Y"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(myPageService);
    }

    /**
     * @date 2026-04-20
     * @desc 테스트용 사용자 엔티티를 생성합니다.
     */
    private User createUser() {
        return User.builder()
                .id(1L)
                .userId("user01")
                .email("user01@example.com")
                .password("password")
                .name("테스트사용자")
                .role("USER")
                .status("ACTIVE")
                .build();
    }

    /**
     * @date 2026-04-20
     * @desc 테스트용 활동 DTO를 생성합니다.
     */
    private MyPageActivityDTO createActivity() {
        Page<com.dailydevinsight.dto.MyPageActivityItemDTO> emptyPage =
                new org.springframework.data.domain.PageImpl<>(Collections.emptyList(), PageRequest.of(0, 20), 0);
        return MyPageActivityDTO.builder()
                .bookmarkPage(emptyPage)
                .likePage(emptyPage)
                .build();
    }
}
