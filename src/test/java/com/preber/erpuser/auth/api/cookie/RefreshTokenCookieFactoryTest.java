package com.preber.erpuser.auth.api.cookie;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

class RefreshTokenCookieFactoryTest {

    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final RefreshTokenCookieFactory factory =
            new RefreshTokenCookieFactory(new RefreshTokenCookieProperties(true, "Strict"), clock);

    @Nested
    @DisplayName("발급 쿠키")
    class Create {

        @Test
        @DisplayName("HttpOnly, Secure, SameSite=Strict, Path=/api/v1/auth로 만든다")
        void setsSecurityAttributes() {
            ResponseCookie cookie = factory.create("raw-token", NOW.plus(Duration.ofDays(7)));

            assertThat(cookie.getName()).isEqualTo("refreshToken");
            assertThat(cookie.getValue()).isEqualTo("raw-token");
            assertThat(cookie.isHttpOnly()).isTrue();
            assertThat(cookie.isSecure()).isTrue();
            assertThat(cookie.getSameSite()).isEqualTo("Strict");
            assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        }

        @Test
        @DisplayName("Max-Age는 계열 만료 시각까지 남은 시간이다")
        void maxAgeIsRemainingFamilyLifetime() {
            ResponseCookie cookie = factory.create("raw-token", NOW.plus(Duration.ofDays(2)));

            assertThat(cookie.getMaxAge()).isEqualTo(Duration.ofDays(2));
        }

        @Test
        @DisplayName("만료 시각이 이미 지났으면 Max-Age는 0이다")
        void maxAgeIsZeroWhenAlreadyExpired() {
            ResponseCookie cookie = factory.create("raw-token", NOW.minusSeconds(1));

            assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
        }
    }

    @Nested
    @DisplayName("삭제 쿠키")
    class Expire {

        @Test
        @DisplayName("같은 이름과 경로에 빈 값, Max-Age=0을 내려 브라우저 쿠키를 지운다")
        void expiresCookieWithSameNameAndPath() {
            ResponseCookie cookie = factory.expire();

            assertThat(cookie.getName()).isEqualTo("refreshToken");
            assertThat(cookie.getValue()).isEmpty();
            assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
            assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
            assertThat(cookie.isHttpOnly()).isTrue();
        }
    }
}
