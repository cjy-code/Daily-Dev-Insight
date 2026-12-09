package com.dailydevinsight.repository;

import com.dailydevinsight.entity.User;
import com.dailydevinsight.fixture.UserFixtures;
import com.dailydevinsight.support.RepositoryTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@RepositoryTest
class UserRepositoryTest {

    private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 9, 12, 0);

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @DisplayName("[@Query] 프로필 수정은 대상 사용자의 이름·이메일·수정 시각만 바꾼다")
    void updateProfileById() {
        // given
        User target = entityManager.persist(UserFixtures.user(1L, "alice", "alice@example.com", "USER", "ACTIVE"));
        entityManager.persist(UserFixtures.user(2L, "bob", "bob@example.com", "USER", "ACTIVE"));
        entityManager.flush();

        // when
        int updatedRows = userRepository.updateProfileById(target.getId(), "앨리스", "new@example.com", UPDATED_AT);
        entityManager.clear();

        // then
        assertThat(updatedRows).isEqualTo(1);
        User reloaded = userRepository.findById(1L).orElseThrow();
        assertThat(reloaded.getName()).isEqualTo("앨리스");
        assertThat(reloaded.getEmail()).isEqualTo("new@example.com");
        assertThat(reloaded.getUpdatedAt()).isEqualTo(UPDATED_AT);
        assertThat(reloaded.getPassword()).isEqualTo(UserFixtures.ENCODED_PASSWORD);
        assertThat(userRepository.findByUserId("bob").orElseThrow().getName()).isEqualTo("테스터");
    }

    @Test
    @DisplayName("[@Query] 벌크 UPDATE 후 영속성 컨텍스트를 비우지 않으면 이전 값이 보인다 (clear 필요성 확인)")
    void bulkUpdateBypassesPersistenceContext() {
        // given
        User user = entityManager.persistAndFlush(UserFixtures.user(1L, "alice", "alice@example.com", "USER", "ACTIVE"));

        // when
        userRepository.updateStatusById(user.getId(), "WITHDRAWN", UPDATED_AT);

        // then
        assertThat(userRepository.findById(1L).orElseThrow().getStatus()).isEqualTo("ACTIVE");
        entityManager.clear();
        assertThat(userRepository.findById(1L).orElseThrow().getStatus()).isEqualTo("WITHDRAWN");
    }

    @Test
    @DisplayName("[@Query] 비밀번호 변경 대상이 없으면 0을 반환한다")
    void updatePasswordById_missingUser() {
        assertThat(userRepository.updatePasswordById(404L, "{bcrypt}x", UPDATED_AT)).isZero();
    }

    @Test
    @DisplayName("[@Query] 비밀번호 변경은 암호화된 값으로 덮어쓴다")
    void updatePasswordById() {
        // given
        entityManager.persistAndFlush(UserFixtures.user(1L, "alice", "alice@example.com", "USER", "ACTIVE"));

        // when
        userRepository.updatePasswordById(1L, "{bcrypt}new", UPDATED_AT);
        entityManager.clear();

        // then
        assertThat(userRepository.findById(1L).orElseThrow().getPassword()).isEqualTo("{bcrypt}new");
    }

    @Test
    @DisplayName("상태별 회원 수는 대소문자를 구분하지 않고 센다")
    void countByStatusIgnoreCase() {
        // given
        entityManager.persist(UserFixtures.user(1L, "a", "a@example.com", "USER", "ACTIVE"));
        entityManager.persist(UserFixtures.user(2L, "b", "b@example.com", "USER", "active"));
        entityManager.persist(UserFixtures.user(3L, "c", "c@example.com", "USER", "WITHDRAWN"));
        entityManager.flush();

        // when & then
        assertThat(userRepository.countByStatusIgnoreCase("Active")).isEqualTo(2);
        assertThat(userRepository.findByEmail("c@example.com")).map(User::getUserId).contains("c");
    }
}
