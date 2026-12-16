package com.dailydevinsight.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.csrf.CsrfException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;

@Configuration
public class SecurityConfig {

    private static final String ROLE_ADMIN = "ROLE_ADMIN";
    private static final String ROLE_ADMIN_VIEWER = "ROLE_ADMIN_VIEWER";
    private static final String ROLE_USER = "ROLE_USER";
    private static final String USER_LOGIN_PATH = "/login";
    private static final String ADMIN_LOGIN_PATH = "/admin/login";
    private static final String USER_SUCCESS_PATH = "/";
    private static final String ADMIN_SUCCESS_PATH = "/admin";
    private static final String ADMIN_DENIED_PATH = "/admin/login?adminDenied=true";
    private static final String ADMIN_CSRF_ERROR_PATH = "/admin/login?csrfError=true";
    private static final String VIEWER_DENIED_MESSAGE = "열람 전용 계정은 사용할 수 없는 기능입니다.";
    private static final String LOGOUT_PATH = "/auth/logout";

    /**
     * @date 2026-12-10
     * @desc Actuator 경로는 관리 포트로 들어온 요청만 허용하고, 앱 포트로 들어온 요청은 거부합니다.
     *       관리 포트는 외부에 공개하지 않고 Prometheus만 내부 네트워크로 수집합니다.
     *       상세: docs/02-design/features/live-demo-monitoring.md §4.3
     */
    @Bean
    @Order(0)
    public SecurityFilterChain actuatorSecurityFilterChain(
            HttpSecurity http,
            ObjectProvider<ManagementPortHolder> managementPortHolder
    ) throws Exception {
        http
                .securityMatcher("/actuator/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(request -> isManagementPortRequest(managementPortHolder, request)).permitAll()
                        .anyRequest().denyAll()
                )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable);

        return http.build();
    }

    /**
     * @date 2026-12-10
     * @desc 요청이 실제 관리 포트로 들어왔는지 확인합니다. 포트 정보 빈이 없는 슬라이스 테스트 등에서는 거부합니다.
     */
    private boolean isManagementPortRequest(ObjectProvider<ManagementPortHolder> managementPortHolder, HttpServletRequest request) {
        ManagementPortHolder holder = managementPortHolder.getIfAvailable();
        return holder != null && holder.isManagementPort(request.getLocalPort());
    }

    /**
     * @date 2026-04-15
     * @desc 관리자 경로 보안을 위한 필터 체인을 구성합니다.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain adminSecurityFilterChain(
            HttpSecurity http,
            UserDetailsService userDetailsService
    ) throws Exception {
        http
                .securityMatcher("/admin/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(ADMIN_LOGIN_PATH, "/error", "/css/**", "/js/**", "/images/**", "/fonts/**", "/uploads/**").permitAll()
                        // 회원 정보(이메일 등)는 열람 전용 계정에 노출하지 않는다.
                        .requestMatchers("/admin/members", "/admin/members/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/admin/**").hasAnyRole("ADMIN", "ADMIN_VIEWER")
                        .requestMatchers(HttpMethod.HEAD, "/admin/**").hasAnyRole("ADMIN", "ADMIN_VIEWER")
                        .anyRequest().hasRole("ADMIN")
                )
                .formLogin(form -> form
                        .loginPage(ADMIN_LOGIN_PATH)
                        .loginProcessingUrl(ADMIN_LOGIN_PATH)
                        .successHandler((request, response, authentication) ->
                                processRoleBoundLoginSuccess(request, response, authentication, Set.of(ROLE_ADMIN, ROLE_ADMIN_VIEWER), ADMIN_SUCCESS_PATH, ADMIN_LOGIN_PATH))
                        .permitAll()
                )
                .exceptionHandling(exception -> exception
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                processAdminAccessDenied(request, response, accessDeniedException))
                )
                .userDetailsService(userDetailsService);

        return http.build();
    }

    /**
     * @date 2026-04-15
     * @desc 사용자 경로 보안을 위한 필터 체인을 구성합니다.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain userSecurityFilterChain(
            HttpSecurity http,
            UserDetailsService userDetailsService
    ) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(USER_LOGIN_PATH, ADMIN_LOGIN_PATH, "/error", "/css/**", "/js/**", "/images/**", "/fonts/**", "/uploads/**").permitAll()
                        .requestMatchers(LOGOUT_PATH).authenticated()
                        .anyRequest().hasRole("USER")
                )
                .formLogin(form -> form
                        .loginPage(USER_LOGIN_PATH)
                        .loginProcessingUrl(USER_LOGIN_PATH)
                        .successHandler((request, response, authentication) ->
                                processRoleBoundLoginSuccess(request, response, authentication, Set.of(ROLE_USER), USER_SUCCESS_PATH, USER_LOGIN_PATH))
                        .permitAll()
                )
                .userDetailsService(userDetailsService);

        return http.build();
    }

    /**
     * @date 2026-04-15
     * @desc 현재 프로젝트 정책에 맞는 비밀번호 인코더를 제공합니다.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * @date 2026-04-21
     * @desc 로그인 엔드포인트에 맞는 역할인지 확인하고 불일치 시 로그아웃 후 에러 페이지로 이동시킵니다.
     */
    private void processRoleBoundLoginSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication,
            Set<String> allowedRoles,
            String successRedirectPath,
            String loginPath
    ) throws IOException {
        if (allowedRoles.stream().anyMatch(role -> hasAuthority(authentication, role))) {
            response.sendRedirect(successRedirectPath);
            return;
        }

        new SecurityContextLogoutHandler().logout(request, response, authentication);
        response.sendRedirect(loginPath + "?error");
    }

    /**
     * @date 2026-04-21
     * @desc 인증 사용자 권한 목록에 지정된 권한 문자열이 포함되어 있는지 확인합니다.
     */
    private boolean hasAuthority(Authentication authentication, String authority) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }

        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .anyMatch(authority::equals);
    }

    /**
     * @date 2026-04-22
     * @desc 관리자 경로 접근 거부 시 CSRF 실패와 권한 부족을 구분하여 적절한 화면으로 이동시킵니다.
     */
    private void processAdminAccessDenied(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        if (accessDeniedException instanceof CsrfException) {
            String postsPath = resolveSameOriginAdminPostsPath(request);
            if (postsPath != null) {
                response.sendRedirect(postsPath + (postsPath.contains("?") ? "&" : "?") + "csrfError=true");
                return;
            }
            response.sendRedirect(ADMIN_CSRF_ERROR_PATH);
            return;
        }
        if (hasAuthority(SecurityContextHolder.getContext().getAuthentication(), ROLE_ADMIN_VIEWER)) {
            writeViewerDenied(request, response);
            return;
        }
        response.sendRedirect(ADMIN_DENIED_PATH);
    }

    /**
     * @date 2026-12-15
     * @desc Referer가 같은 호스트의 관리자 게시물 화면일 때만 그 경로(+쿼리)를 돌려줍니다.
     *       외부 주소를 그대로 리다이렉트하지 않도록(오픈 리다이렉트 방지) 호스트를 비교하고 경로만 사용합니다.
     */
    private String resolveSameOriginAdminPostsPath(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer == null) {
            return null;
        }
        try {
            java.net.URI uri = new java.net.URI(referer);
            if (uri.getHost() != null && !uri.getHost().equalsIgnoreCase(request.getServerName())) {
                return null;
            }
            String path = uri.getRawPath();
            String adminPostsPrefix = request.getContextPath() + "/admin/posts/";
            if (path == null || !path.startsWith(adminPostsPrefix) || path.startsWith("//")) {
                return null;
            }
            return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
        } catch (java.net.URISyntaxException exception) {
            return null;
        }
    }

    /**
     * @date 2026-12-02
     * @desc 열람 전용 계정의 거부 응답을 403으로 반환합니다. JSON 요청에는 JSON, 화면 요청에는 안내 HTML을 사용합니다.
     */
    private void writeViewerDenied(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String contentType = request.getContentType();
        boolean jsonRequest = contentType != null && contentType.startsWith(MediaType.APPLICATION_JSON_VALUE);
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        if (jsonRequest) {
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"success\":false,\"errorCode\":\"READ_ONLY_ACCOUNT\",\"message\":\"" + VIEWER_DENIED_MESSAGE + "\"}");
            return;
        }
        response.setContentType(MediaType.TEXT_HTML_VALUE);
        response.getWriter().write("<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\"><title>접근 제한</title></head>"
                + "<body><p>" + VIEWER_DENIED_MESSAGE + "</p><a href=\"" + request.getContextPath() + "/admin/dashboard\">대시보드로 돌아가기</a></body></html>");
    }
}
