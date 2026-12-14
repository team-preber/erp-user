package com.preber.erpuser.user.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LoginHistoryTest {

    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");

    @Test
    @DisplayName("45자를 넘는 IP는 저장하지 않는다")
    void discardsTooLongIpAddress() {
        LoginHistory history = LoginHistory.builder()
                .userId(1L).loggedInAt(NOW).ipAddress("1".repeat(46)).userAgent("Mozilla/5.0").build();

        assertThat(history.getIpAddress()).isNull();
    }

    @Test
    @DisplayName("IPv6 최대 길이(45자)까지는 그대로 저장한다")
    void keepsIpAddressWithinLimit() {
        String ipv6 = "0000:0000:0000:0000:0000:ffff:192.168.100.228";

        LoginHistory history = LoginHistory.builder().userId(1L).loggedInAt(NOW).ipAddress(ipv6).build();

        assertThat(history.getIpAddress()).isEqualTo(ipv6);
    }

    @Test
    @DisplayName("255자를 넘는 User-Agent는 255자로 자른다")
    void truncatesTooLongUserAgent() {
        LoginHistory history = LoginHistory.builder()
                .userId(1L).loggedInAt(NOW).userAgent("a".repeat(300)).build();

        assertThat(history.getUserAgent()).hasSize(255);
    }
}
