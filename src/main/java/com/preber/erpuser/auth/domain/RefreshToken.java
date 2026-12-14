package com.preber.erpuser.auth.domain;

import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import com.preber.erpuser.global.entity.BaseCreatedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * RTR(Refresh Token Rotation) 리프레시 토큰. 원문이 아니라 SHA-256 hex 해시만 저장
 * expiresAt 은 계열(family) 최초 발급 시각 + 7일
 * 교체 발급 시 그대로 상속
 */
@Getter
@Entity
@Table(
        name = "refresh_tokens",
        uniqueConstraints = @UniqueConstraint(name = "UK_REFRESH_TOKENS_TOKEN_HASH", columnNames = "token_hash")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @JdbcTypeCode(SqlTypes.CHAR) // DDL이 CHAR(64)이므로
    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    @Column(name = "family_id", nullable = false, updatable = false)
    private UUID familyId;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Builder
    private RefreshToken(Long userId, String tokenHash, UUID familyId, Instant expiresAt) {
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.familyId = familyId;
        this.expiresAt = expiresAt;
    }

    // 토큰 사용 여부 판별 메서드
    public boolean isUsable(Instant now) {
        return !isUsed() && !isRevoked() && !isExpired(now);
    }

    // 토큰 만료 확인 메서드
    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    // 토큰 사용여부 확인 메서드
    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    // 교체 발급에 쓰였음을 표시하는 메서드
    // 이미 쓰인 토큰이면 거부
    // 응답은 INVALID_REFRESH_TOKEN 하나로 통일하고, 유예 10초 판단과 [SECURITY] 로그는 서비스가 담당
    public void markUsed(Instant now) {
        if (isUsed()) {
            throw new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN);
        }
        this.usedAt = now;
    }

    // 토큰 폐기 메서드
    // 이미 폐기된 토큰이면 무시
    public void revoke(Instant now) {
        if (isRevoked()) {
            return;
        }
        this.revokedAt = now;
    }
}
