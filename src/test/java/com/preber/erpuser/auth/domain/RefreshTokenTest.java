package com.preber.erpuser.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RefreshTokenTest {

    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plus(Duration.ofDays(7));

    private static RefreshToken newToken() {
        return RefreshToken.builder()
                .userId(1L)
                .tokenHash("a".repeat(64))
                .familyId(UUID.randomUUID())
                .expiresAt(EXPIRES_AT)
                .build();
    }

    @Test
    @DisplayName("한 번 쓴 토큰은 더 이상 쓸 수 없다")
    void usedTokenIsNotUsable() {
        RefreshToken token = newToken();

        token.markUsed(NOW);

        assertThat(token.isUsed()).isTrue();
        assertThat(token.isUsable(NOW)).isFalse();
    }

    @Test
    @DisplayName("이미 쓴 토큰을 다시 쓰면 INVALID_REFRESH_TOKEN")
    void rejectsReusedToken() {
        RefreshToken token = newToken();
        token.markUsed(NOW);

        Throwable thrown = catchThrowable(() -> token.markUsed(NOW.plusSeconds(1)));

        assertThat(thrown).isInstanceOfSatisfying(UserAuthException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(UserAuthErrorCode.INVALID_REFRESH_TOKEN));
    }

    @Test
    @DisplayName("만료 시각 1초 전에는 쓸 수 있고, 만료 시각부터는 만료다")
    void expiresAtExpiresAt() {
        RefreshToken token = newToken();

        assertThat(token.isUsable(EXPIRES_AT.minusSeconds(1))).isTrue();
        assertThat(token.isExpired(EXPIRES_AT)).isTrue();
    }

    @Test
    @DisplayName("폐기는 여러 번 해도 처음 폐기 시각을 유지한다")
    void revokeKeepsFirstRevokedAt() {
        RefreshToken token = newToken();

        token.revoke(NOW);
        token.revoke(NOW.plusSeconds(10));

        assertThat(token.getRevokedAt()).isEqualTo(NOW);
    }
}
