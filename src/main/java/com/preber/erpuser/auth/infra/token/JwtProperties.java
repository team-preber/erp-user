package com.preber.erpuser.auth.infra.token;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.io.Resource;
import org.springframework.validation.annotation.Validated;

/**
 * 토큰 발급 설정(erp.jwt.*)
 * 유효 시간이 0이하이면 발급 즉시 만료된 토큰이 나가므로 서버 시작 시점에 차단
 */
@Validated
@ConfigurationProperties(prefix = "erp.jwt")
public record JwtProperties(
        @NotBlank String issuer,
        @NotBlank String audience,
        @NotBlank String keyId,
        @NotNull Resource privateKeyLocation,
        @NotNull Resource publicKeyLocation,
        @NotNull Duration accessTokenTtl,
        @NotNull Duration refreshTokenTtl,
        @NotNull Duration refreshReuseGrace
) {
    // null은 @NotNull이 따로 잡으므로 여기서는 통과
    @AssertTrue(message = "access-token-ttl은 0보다 커야 합니다.")
    public boolean isAccessTokenTtlPositive() {
        return accessTokenTtl == null || accessTokenTtl.isPositive();
    }

    @AssertTrue(message = "refresh-token-ttl은 0보다 커야 합니다.")
    public boolean isRefreshTokenTtlPositive() {
        return refreshTokenTtl == null || refreshTokenTtl.isPositive();
    }

    // 0s면 동시 refresh(여러 탭),재전송이 곧바로 family revoke로 이어져 프론트 재시도 규칙이 깨짐
    @AssertTrue(message = "refresh-reuse-grace는 0보다 커야 합니다.")
    public boolean isRefreshReuseGracePositive() {
        return refreshReuseGrace == null || refreshReuseGrace.isPositive();
    }
}
