package com.dailydevinsight.service;

import com.dailydevinsight.entity.User;
import com.dailydevinsight.fixture.UserFixtures;
import com.dailydevinsight.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static com.dailydevinsight.fixture.UserFixtures.ENCODED_PASSWORD;
import static com.dailydevinsight.fixture.UserFixtures.LOGIN_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    private final User loginUser = UserFixtures.activeUser();

    @Test
    @DisplayName("로그인 아이디로 사용자를 찾지 못하면 예외가 발생한다")
    void findRequiredByUserId_throwsWhenMissing() {
        // given
        given(userRepository.findByUserId("ghost")).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> userService.findRequiredByUserId("ghost"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("사용자 정보를 찾을 수 없습니다.");
    }

    @Nested
    @DisplayName("회원정보 수정")
    class UpdateProfile {

        @Test
        @DisplayName("이름과 이메일의 앞뒤 공백을 제거해 저장한다")
        void updatesTrimmedValues() {
            // given
            given(userRepository.findByUserId(LOGIN_ID)).willReturn(Optional.of(loginUser));
            given(userRepository.findByEmail("new@example.com")).willReturn(Optional.empty());

            // when
            userService.updateProfile(LOGIN_ID, "  새 이름 ", " new@example.com ");

            // then
            verify(userRepository).updateProfileById(eq(1L), eq("새 이름"), eq("new@example.com"), any(LocalDateTime.class));
        }

        @Test
        @DisplayName("본인이 이미 쓰고 있는 이메일이면 그대로 저장할 수 있다")
        void allowsOwnEmail() {
            // given
            given(userRepository.findByUserId(LOGIN_ID)).willReturn(Optional.of(loginUser));
            given(userRepository.findByEmail(loginUser.getEmail())).willReturn(Optional.of(loginUser));

            // when
            userService.updateProfile(LOGIN_ID, "이름", loginUser.getEmail());

            // then
            verify(userRepository).updateProfileById(eq(1L), eq("이름"), eq(loginUser.getEmail()), any());
        }

        @Test
        @DisplayName("다른 사용자가 쓰는 이메일이면 수정하지 않고 예외가 발생한다")
        void rejectsDuplicateEmail() {
            // given
            User otherUser = UserFixtures.user(2L, "other", "taken@example.com", "USER", "ACTIVE");
            given(userRepository.findByUserId(LOGIN_ID)).willReturn(Optional.of(loginUser));
            given(userRepository.findByEmail("taken@example.com")).willReturn(Optional.of(otherUser));

            // when & then
            assertThatThrownBy(() -> userService.updateProfile(LOGIN_ID, "이름", "taken@example.com"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("이미 사용중인 이메일입니다.");
            verify(userRepository, never()).updateProfileById(any(), any(), any(), any());
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("이름이 비어 있으면 예외가 발생한다")
        void rejectsBlankName(String blankName) {
            // given
            given(userRepository.findByUserId(LOGIN_ID)).willReturn(Optional.of(loginUser));

            // when & then
            assertThatThrownBy(() -> userService.updateProfile(LOGIN_ID, blankName, "a@example.com"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("이름을(를) 입력해주세요.");
        }
    }

    @Nested
    @DisplayName("비밀번호 변경")
    class ChangePassword {

        @Test
        @DisplayName("현재 비밀번호가 맞고 새 비밀번호가 규칙을 만족하면 암호화해서 저장한다")
        void changesPassword() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("current-pw", ENCODED_PASSWORD)).willReturn(true);
            given(passwordEncoder.matches("new-password", ENCODED_PASSWORD)).willReturn(false);
            given(passwordEncoder.encode("new-password")).willReturn("{bcrypt}new");

            // when
            userService.changePassword(LOGIN_ID, "current-pw", "new-password", "new-password");

            // then
            verify(userRepository).updatePasswordById(eq(1L), eq("{bcrypt}new"), any(LocalDateTime.class));
        }

        @Test
        @DisplayName("현재 비밀번호가 틀리면 예외가 발생한다")
        void rejectsWrongCurrentPassword() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("wrong", ENCODED_PASSWORD)).willReturn(false);

            // when & then
            assertPasswordChangeFails("wrong", "new-password", "new-password", "현재 비밀번호가 일치하지 않습니다.");
        }

        @Test
        @DisplayName("새 비밀번호와 확인 값이 다르면 예외가 발생한다")
        void rejectsConfirmMismatch() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("current-pw", ENCODED_PASSWORD)).willReturn(true);

            // when & then
            assertPasswordChangeFails("current-pw", "new-password", "new-passw0rd",
                    "새 비밀번호와 확인 값이 일치하지 않습니다.");
        }

        @Test
        @DisplayName("새 비밀번호가 7자이면 예외가 발생한다 (경계값: 최소 8자)")
        void rejectsSevenCharacters() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("current-pw", ENCODED_PASSWORD)).willReturn(true);

            // when & then
            assertPasswordChangeFails("current-pw", "1234567", "1234567", "새 비밀번호는 8자 이상이어야 합니다.");
        }

        @Test
        @DisplayName("새 비밀번호가 정확히 8자이면 변경된다 (경계값)")
        void acceptsEightCharacters() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("current-pw", ENCODED_PASSWORD)).willReturn(true);
            given(passwordEncoder.matches("12345678", ENCODED_PASSWORD)).willReturn(false);
            given(passwordEncoder.encode("12345678")).willReturn("{bcrypt}8");

            // when
            userService.changePassword(LOGIN_ID, "current-pw", "12345678", "12345678");

            // then
            verify(userRepository).updatePasswordById(eq(1L), eq("{bcrypt}8"), any());
        }

        @Test
        @DisplayName("새 비밀번호가 UTF-8 기준 72바이트를 넘으면 예외가 발생한다 (BCrypt 입력 한도)")
        void rejectsOver72Bytes() {
            // given: 한글 25자 = 75바이트
            String koreanPassword = "가".repeat(25);
            givenLoginUser();
            given(passwordEncoder.matches("current-pw", ENCODED_PASSWORD)).willReturn(true);

            // when & then
            assertPasswordChangeFails("current-pw", koreanPassword, koreanPassword,
                    "새 비밀번호는 72바이트(UTF-8 기준)를 초과할 수 없습니다.");
        }

        @Test
        @DisplayName("새 비밀번호가 현재 비밀번호와 같으면 예외가 발생한다")
        void rejectsSamePassword() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("same-password", ENCODED_PASSWORD)).willReturn(true);

            // when & then
            assertPasswordChangeFails("same-password", "same-password", "same-password",
                    "현재 비밀번호와 동일한 값으로 변경할 수 없습니다.");
        }

        @Test
        @DisplayName("새 비밀번호 확인 값이 비어 있으면 예외가 발생한다")
        void rejectsBlankConfirm() {
            // given
            givenLoginUser();

            // when & then
            assertPasswordChangeFails("current-pw", "new-password", " ", "새 비밀번호 확인을(를) 입력해주세요.");
        }

        private void assertPasswordChangeFails(String current, String newPw, String confirm, String expectedMessage) {
            assertThatThrownBy(() -> userService.changePassword(LOGIN_ID, current, newPw, confirm))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(expectedMessage);
            verify(userRepository, never()).updatePasswordById(any(), anyString(), any());
        }
    }

    @Nested
    @DisplayName("회원 탈퇴")
    class Withdraw {

        @Test
        @DisplayName("비밀번호가 맞으면 상태를 WITHDRAWN으로 바꾼다")
        void withdrawsUser() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("current-pw", ENCODED_PASSWORD)).willReturn(true);

            // when
            userService.withdraw(LOGIN_ID, "current-pw");

            // then
            verify(userRepository).updateStatusById(eq(1L), eq("WITHDRAWN"), any(LocalDateTime.class));
        }

        @Test
        @DisplayName("비밀번호가 틀리면 탈퇴하지 않는다")
        void rejectsWrongPassword() {
            // given
            givenLoginUser();
            given(passwordEncoder.matches("wrong", ENCODED_PASSWORD)).willReturn(false);

            // when & then
            assertThatThrownBy(() -> userService.withdraw(LOGIN_ID, "wrong"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("비밀번호가 일치하지 않습니다.");
            verify(userRepository, never()).updateStatusById(any(), any(), any());
        }
    }

    @Test
    @DisplayName("findByUserId는 저장소 조회 결과를 그대로 돌려준다")
    void findByUserId_delegates() {
        // given
        given(userRepository.findByUserId(LOGIN_ID)).willReturn(Optional.of(loginUser));

        // when & then
        assertThat(userService.findByUserId(LOGIN_ID)).contains(loginUser);
    }

    private void givenLoginUser() {
        given(userRepository.findByUserId(LOGIN_ID)).willReturn(Optional.of(loginUser));
    }
}
