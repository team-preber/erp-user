package com.preber.erpuser.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 로그인 이력. 생성 후 변경하지 않는다.
 */
@Getter
@Entity
@Table(name = "login_histories")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoginHistory {

    private static final int IP_ADDRESS_MAX_LENGTH = 45;
    private static final int USER_AGENT_MAX_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "logged_in_at", nullable = false, updatable = false)
    private Instant loggedInAt;

    @Column(name = "ip_address", length = IP_ADDRESS_MAX_LENGTH, updatable = false)
    private String ipAddress;

    @Column(name = "user_agent", length = USER_AGENT_MAX_LENGTH, updatable = false)
    private String userAgent;

    @Builder
    private LoginHistory(Long userId, Instant loggedInAt, String ipAddress, String userAgent) {
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.loggedInAt = Objects.requireNonNull(loggedInAt, "loggedInAt must not be null");
        if (ipAddress != null && ipAddress.length() > IP_ADDRESS_MAX_LENGTH) {
            throw new IllegalArgumentException("ipAddress 는 " + IP_ADDRESS_MAX_LENGTH + "자를 넘을 수 없습니다.");
        }
        this.ipAddress = ipAddress;
        this.userAgent = truncate(userAgent, USER_AGENT_MAX_LENGTH);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
