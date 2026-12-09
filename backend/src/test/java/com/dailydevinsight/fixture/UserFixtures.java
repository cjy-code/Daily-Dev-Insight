package com.dailydevinsight.fixture;

import com.dailydevinsight.entity.User;

import java.time.LocalDateTime;

/**
 * 사용자 엔티티 테스트 데이터입니다.
 */
public final class UserFixtures {

    public static final String LOGIN_ID = "tester";
    public static final String ENCODED_PASSWORD = "{bcrypt}encoded-password";

    private UserFixtures() {
    }

    public static User activeUser() {
        return user(1L, LOGIN_ID, "tester@example.com", "USER", "ACTIVE");
    }

    public static User user(Long id, String userId, String email, String role, String status) {
        return User.builder()
                .id(id)
                .userId(userId)
                .email(email)
                .password(ENCODED_PASSWORD)
                .name("테스터")
                .role(role)
                .status(status)
                .createdAt(LocalDateTime.of(2026, 1, 1, 9, 0))
                .updatedAt(LocalDateTime.of(2026, 1, 1, 9, 0))
                .build();
    }
}
