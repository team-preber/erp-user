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

    // used_at은 DB 조건부 UPDATE(markUsedIfUsable)로만 채워져 엔티티에 전이 메서드가 없음
    // 단위 테스트에서 "이미 사용된 토큰" 상태가 필요할 때만 리플렉션으로 주입
    public static RefreshToken usedRefreshTokenWithId(Long id, Long userId, String tokenHash, UUID familyId,
                                                      Instant expiresAt, Instant usedAt) {
        RefreshToken token = refreshTokenWithId(id, userId, tokenHash, familyId, expiresAt);
        ReflectionTestUtils.setField(token, "usedAt", usedAt);
        return token;
    }
}
