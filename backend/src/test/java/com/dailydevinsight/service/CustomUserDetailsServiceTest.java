package com.dailydevinsight.service;

import com.dailydevinsight.fixture.UserFixtures;
import com.dailydevinsight.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CustomUserDetailsService customUserDetailsService;

    @Test
    @DisplayName("활성 사용자는 ROLE_ 접두사가 붙은 권한으로 로그인할 수 있는 상태가 된다")
    void loadsActiveUser() {
        // given
        given(userRepository.findByUserId("admin"))
                .willReturn(Optional.of(UserFixtures.user(1L, "admin", "a@example.com", " admin ", "active")));

        // when
        UserDetails userDetails = customUserDetailsService.loadUserByUsername("admin");

        // then
        assertThat(userDetails.getUsername()).isEqualTo("admin");
        assertThat(userDetails.getPassword()).isEqualTo(UserFixtures.ENCODED_PASSWORD);
        assertThat(userDetails.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_ADMIN");
        assertThat(userDetails.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("탈퇴한 사용자는 비활성(disabled) 상태로 로드되어 로그인할 수 없다")
    void withdrawnUserIsDisabled() {
        // given
        given(userRepository.findByUserId("left"))
                .willReturn(Optional.of(UserFixtures.user(2L, "left", "l@example.com", "USER", "WITHDRAWN")));

        // when
        UserDetails userDetails = customUserDetailsService.loadUserByUsername("left");

        // then
        assertThat(userDetails.isEnabled()).isFalse();
    }

    @Test
    @DisplayName("역할 값이 없으면 기본 권한 ROLE_USER를 부여한다")
    void defaultsToUserRole() {
        // given
        given(userRepository.findByUserId("norole"))
                .willReturn(Optional.of(UserFixtures.user(3L, "norole", "n@example.com", null, "ACTIVE")));

        // when
        UserDetails userDetails = customUserDetailsService.loadUserByUsername("norole");

        // then
        assertThat(userDetails.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_USER");
    }

    @Test
    @DisplayName("존재하지 않는 아이디면 UsernameNotFoundException이 발생한다")
    void throwsWhenUserMissing() {
        // given
        given(userRepository.findByUserId("ghost")).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> customUserDetailsService.loadUserByUsername("ghost"))
                .isInstanceOf(UsernameNotFoundException.class)
                .hasMessageContaining("ghost");
    }

    @Test
    @DisplayName("D14: DEMO 역할 사용자는 ROLE_DEMO 하나만 가진 활성 계정으로 읽힌다")
    void loadsDemoUser() {
        given(userRepository.findByUserId("demo"))
                .willReturn(Optional.of(UserFixtures.user(3L, "demo", "demo@example.invalid", "DEMO", "ACTIVE")));

        UserDetails userDetails = customUserDetailsService.loadUserByUsername("demo");

        assertThat(userDetails.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_DEMO");
        assertThat(userDetails.isEnabled()).isTrue();
    }
}
