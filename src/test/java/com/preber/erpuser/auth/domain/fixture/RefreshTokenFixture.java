package com.preber.erpuser.auth.domain.fixture;

import com.preber.erpuser.auth.domain.RefreshToken;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 테스트용 refresh token
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RefreshTokenFixture {

    public static RefreshToken refreshTokenWithId(Long id, Long userId, String tokenHash, UUID familyId, Instant expiresAt) {
        RefreshToken token = RefreshToken.builder()
                .userId(userId)
                .tokenHash(tokenHash)
                .familyId(familyId)
                .expiresAt(expiresAt)
                .build();
        ReflectionTestUtils.setField(token, "id", id);
        return token;
    }
}
