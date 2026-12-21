package com.preber.erpuser.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 로그인 이력 생성 후 변경X
 * ip와 User-Agent는 요청 헤더에서 온 값이므로 예외를 던지지 않고 컬럼 길이에 맞게 정리해 저장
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
        this.userId = userId;
        this.loggedInAt = loggedInAt;
        this.ipAddress = discardIfTooLong(ipAddress);
        this.userAgent = truncate(userAgent);
    }

    // IP는 일부만 남기면 의미가 없으므로 길이를 넘으면 폐기
    private static String discardIfTooLong(String ipAddress) {
        if (ipAddress == null || ipAddress.length() > IP_ADDRESS_MAX_LENGTH) {
            return null;
        }
        return ipAddress;
    }

    // User-Agent는 앞부분만으로도 브라우저를 알 수 있으므로 길이에 맞게 자른다.
    private static String truncate(String userAgent) {
        if (userAgent == null || userAgent.length() <= USER_AGENT_MAX_LENGTH) {
            return userAgent;
        }
        return userAgent.substring(0, USER_AGENT_MAX_LENGTH);
    }
}
