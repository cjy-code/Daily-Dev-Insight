package com.dailydevinsight.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.List;

import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * 공개 데모 방문자가 버튼 한 번으로 읽기 전용 DEMO 계정에 입장하게 합니다.
 * 설계: docs/02-design/features/demo-account.md §2.5
 */
@Controller
public class DemoLoginController {

    static final String DEMO_AUTHORITY = "ROLE_DEMO";
    private static final String DEMO_UNAVAILABLE_PATH = "redirect:/login?demoUnavailable";

    private final boolean demoEnabled;
    private final String demoUserId;
    private final UserDetailsService userDetailsService;
    private final SecurityContextRepository securityContextRepository;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextHolderStrategy securityContextHolderStrategy = SecurityContextHolder.getContextHolderStrategy();

    public DemoLoginController(
            @Value("${demo.enabled:false}") boolean demoEnabled,
            @Value("${demo.user-id:demo}") String demoUserId,
            UserDetailsService userDetailsService,
            SecurityContextRepository securityContextRepository,
            CsrfTokenRepository csrfTokenRepository
    ) {
        this.demoEnabled = demoEnabled;
        this.demoUserId = demoUserId;
        this.userDetailsService = userDetailsService;
        this.securityContextRepository = securityContextRepository;
        // 폼 로그인과 같은 후처리: 세션 고정 방지(세션 ID 교체) → CSRF 토큰 교체
        this.sessionAuthenticationStrategy = new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(csrfTokenRepository)
        ));
    }

    /**
     * @date 2026-12-15
     * @desc 설정된 데모 계정이 DEMO 역할이고 활성 상태일 때만 인증해 세션에 저장한 뒤, 허용된 화면으로 이동합니다.
     *       CSRF 검사는 이 메서드보다 먼저 보안 필터가 수행합니다.
     */
    @PostMapping("/auth/demo-login")
    public String demoLogin(
            @RequestParam(value = "target", required = false) String target,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (!demoEnabled) {
            throw new ResponseStatusException(NOT_FOUND);
        }

        UserDetails demoUser;
        try {
            demoUser = userDetailsService.loadUserByUsername(demoUserId);
        } catch (UsernameNotFoundException exception) {
            return DEMO_UNAVAILABLE_PATH;
        }
        if (!isUsableDemoAccount(demoUser)) {
            return DEMO_UNAVAILABLE_PATH;
        }

        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                demoUser, null, demoUser.getAuthorities());
        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);

        SecurityContext context = securityContextHolderStrategy.createEmptyContext();
        context.setAuthentication(authentication);
        securityContextHolderStrategy.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        return "redirect:" + resolveTargetPath(target);
    }

    /**
     * @date 2026-12-15
     * @desc 권한이 정확히 ROLE_DEMO 하나이고 활성 상태인 계정만 데모 입장에 쓸 수 있습니다.
     *       설정이 실수로 다른 계정을 가리켜도 이 endpoint가 관리자 로그인 우회로가 되지 않게 합니다.
     */
    private boolean isUsableDemoAccount(UserDetails user) {
        if (user == null || !user.isEnabled() || !user.isAccountNonLocked()
                || !user.isAccountNonExpired() || !user.isCredentialsNonExpired()) {
            return false;
        }
        Collection<? extends GrantedAuthority> authorities = user.getAuthorities();
        return authorities != null
                && authorities.size() == 1
                && DEMO_AUTHORITY.equals(authorities.iterator().next().getAuthority());
    }

    /**
     * @date 2026-12-15
     * @desc 이동 대상은 고정된 두 값만 허용합니다. 입력 문자열을 리다이렉트 주소로 쓰지 않습니다(오픈 리다이렉트 방지).
     */
    private String resolveTargetPath(String target) {
        return "admin".equals(target) ? "/admin" : "/";
    }
}
