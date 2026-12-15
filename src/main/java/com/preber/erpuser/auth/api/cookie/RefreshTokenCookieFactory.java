package com.preber.erpuser.auth.api.cookie;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * refresh token 쿠키 생성과 삭제
 * HttpOnly 쿠키로 전달하여 XSS 공격을 통해 토큰이 탈취될 위협을 차단
 * Path:/api/v1/auth:로그인, 재발급, 로그아웃 요청에만 쿠키가 실림
 */
@Component
@EnableConfigurationProperties(RefreshTokenCookieProperties.class)
@RequiredArgsConstructor
public class RefreshTokenCookieFactory {

    // 리프레시 토큰을 전달할 쿠키 이름
    public static final String COOKIE_NAME = "refreshToken";
    // 쿠키를 전달할 api 경로
    public static final String COOKIE_PATH = "/api/v1/auth";

    private final RefreshTokenCookieProperties properties;

    private final Clock clock;

    // Max-Age는 계열 만료 시각까지 남은 시간
    // 재발급해도 expires_at을 이어받으므로 쿠키 수명도 같이 감소
    public ResponseCookie create(String refreshToken, Instant expiresAt) {
        Duration remaining = Duration.between(clock.instant(), expiresAt);
        Duration maxAge = remaining.isNegative() ? Duration.ZERO : remaining;
        return baseCookie(refreshToken)
                .maxAge(maxAge)
                .build();
    }

    // 브라우저는 이름, 경로, 도메인이 같은 쿠키를 덮어쓰므로 같은 속성에 Max-Age=0을 내려 삭제
    public ResponseCookie expire() {
        return baseCookie("")
                .maxAge(Duration.ZERO)
                .build();
    }

    private ResponseCookie.ResponseCookieBuilder baseCookie(String value) {
        return ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(properties.secure())
                .sameSite(properties.sameSite())
                .path(COOKIE_PATH);
    }

}
