package com.preber.erpuser.auth.domain.repository;

import static com.preber.erpuser.user.domain.fixture.UserFixture.hqStaff;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpuser.auth.domain.RefreshToken;
import com.preber.erpuser.global.config.JpaAuditingConfig;
import com.preber.erpuser.user.domain.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * RTR 조건부 UPDATE와 일괄 폐기 쿼리 검증
 * 토큰 해시는 SHA-256 hex 형태(64자)를 흉내 낸 테스트 값
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class RefreshTokenRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plus(Duration.ofDays(7));

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private EntityManager entityManager;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(hqStaff("E0001")).getId();
    }

    private RefreshToken saveToken(Long ownerId, char hashChar, UUID familyId, Instant expiresAt) {
        return refreshTokenRepository.save(RefreshToken.builder()
                .userId(ownerId)
                .tokenHash(String.valueOf(hashChar).repeat(64))
                .familyId(familyId)
                .expiresAt(expiresAt)
                .build());
    }

    private RefreshToken saveToken(char hashChar, UUID familyId) {
        return saveToken(userId, hashChar, familyId, EXPIRES_AT);
    }

    private RefreshToken reload(Long tokenId) {
        entityManager.flush();
        entityManager.clear();
        return refreshTokenRepository.findById(tokenId).orElseThrow();
    }

    @Test
    @DisplayName("토큰 해시로 토큰을 찾는다")
    void findsByTokenHash() {
        RefreshToken saved = saveToken('a', UUID.randomUUID());
        entityManager.flush();
        entityManager.clear();

        RefreshToken found = refreshTokenRepository.findByTokenHash("a".repeat(64)).orElseThrow();

        assertThat(found.getId()).isEqualTo(saved.getId());
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Nested
    @DisplayName("RTR 사용 처리 (조건부 UPDATE)")
    class MarkUsedIfUsable {

        @Test
        @DisplayName("쓸 수 있는 토큰이면 1행을 바꾸고 사용 시각을 기록한다")
        void marksUsableToken() {
            RefreshToken token = saveToken('a', UUID.randomUUID());

            int updated = refreshTokenRepository.markUsedIfUsable(token.getId(), NOW);

            assertThat(updated).isEqualTo(1);
            assertThat(reload(token.getId()).getUsedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("이미 쓴 토큰이면 0행이고 처음 사용 시각을 유지한다")
        void doesNotMarkUsedTokenAgain() {
            RefreshToken token = saveToken('a', UUID.randomUUID());
            refreshTokenRepository.markUsedIfUsable(token.getId(), NOW);

            int updated = refreshTokenRepository.markUsedIfUsable(token.getId(), NOW.plusSeconds(3));

            assertThat(updated).isZero();
            assertThat(reload(token.getId()).getUsedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("폐기된 토큰이면 0행")
        void doesNotMarkRevokedToken() {
            RefreshToken token = saveToken('a', UUID.randomUUID());
            token.revoke(NOW.minusSeconds(1));

            int updated = refreshTokenRepository.markUsedIfUsable(token.getId(), NOW);

            assertThat(updated).isZero();
        }

        @Test
        @DisplayName("만료 시각이 된 토큰이면 0행")
        void doesNotMarkExpiredToken() {
            RefreshToken token = saveToken(userId, 'a', UUID.randomUUID(), NOW);

            int updated = refreshTokenRepository.markUsedIfUsable(token.getId(), NOW);

            assertThat(updated).isZero();
        }
    }

    @Nested
    @DisplayName("일괄 폐기")
    class Revoke {

        @Test
        @DisplayName("같은 계열만 폐기하고, 이미 폐기된 토큰의 폐기 시각은 바꾸지 않는다")
        void revokesOnlySameFamily() {
            UUID familyId = UUID.randomUUID();
            RefreshToken first = saveToken('a', familyId);
            RefreshToken alreadyRevoked = saveToken('b', familyId);
            alreadyRevoked.revoke(NOW.minusSeconds(60));
            RefreshToken otherFamily = saveToken('c', UUID.randomUUID());

            int revoked = refreshTokenRepository.revokeFamily(familyId, NOW);

            assertThat(revoked).isEqualTo(1);
            assertThat(reload(first.getId()).getRevokedAt()).isEqualTo(NOW);
            assertThat(reload(alreadyRevoked.getId()).getRevokedAt()).isEqualTo(NOW.minusSeconds(60));
            assertThat(reload(otherFamily.getId()).getRevokedAt()).isNull();
        }

        @Test
        @DisplayName("사용자의 모든 계열을 폐기하고 다른 사용자 토큰은 건드리지 않는다")
        void revokesAllTokensOfUser() {
            Long otherUserId = userRepository.save(hqStaff("E0002")).getId();
            RefreshToken first = saveToken('a', UUID.randomUUID());
            RefreshToken second = saveToken('b', UUID.randomUUID());
            RefreshToken otherUsers = saveToken(otherUserId, 'c', UUID.randomUUID(), EXPIRES_AT);

            int revoked = refreshTokenRepository.revokeAllByUserId(userId, NOW);

            assertThat(revoked).isEqualTo(2);
            assertThat(reload(first.getId()).isRevoked()).isTrue();
            assertThat(reload(second.getId()).isRevoked()).isTrue();
            assertThat(reload(otherUsers.getId()).isRevoked()).isFalse();
        }
    }
}
