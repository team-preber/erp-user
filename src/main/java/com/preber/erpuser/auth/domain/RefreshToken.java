package com.preber.erpuser.auth.domain;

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
 * RTR(Refresh Token Rotation) 리프레시 토큰. 원문이 아니라 SHA-256 hex 해시만 저장한다.
 * expiresAt 은 계열(family) 최초 발급 시각 + 7일이며, 교체 발급 시 그대로 상속한다.
 */
@Getter
@Entity
@Table(
        name = "refresh_tokens",
        uniqueConstraints = @UniqueConstraint(name = "UK_REFRESH_TOKENS_TOKEN_HASH", columnNames = "token_hash")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshToken extends BaseCreatedEntity {

    private static final int TOKEN_HASH_LENGTH = 64;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @JdbcTypeCode(SqlTypes.CHAR) // DDL이 CHAR(64)이므로
    @Column(name = "token_hash", nullable = false, updatable = false, length = TOKEN_HASH_LENGTH)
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
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.tokenHash = requireTokenHash(tokenHash);
        this.familyId = Objects.requireNonNull(familyId, "familyId must not be null");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }

    /** 미사용·미폐기·미만료면 사용 가능. */
    public boolean isUsable(Instant now) {
        return !isUsed() && !isRevoked() && !isExpired(now);
    }

    public boolean isExpired(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        return !now.isBefore(expiresAt);
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    /** 교체 발급에 사용됨 표시. 이미 사용된 토큰이면 재사용(탈취 의심)이므로 예외. */
    public void markUsed(Instant now) {
        if (isUsed()) {
            throw new IllegalStateException("이미 사용된 리프레시 토큰입니다. id=" + id);
        }
        this.usedAt = Objects.requireNonNull(now, "now must not be null");
    }

    /** 폐기. 이미 폐기된 토큰이면 무시한다. */
    public void revoke(Instant now) {
        if (isRevoked()) {
            return;
        }
        this.revokedAt = Objects.requireNonNull(now, "now must not be null");
    }

    private static String requireTokenHash(String tokenHash) {
        if (tokenHash == null || tokenHash.length() != TOKEN_HASH_LENGTH) {
            throw new IllegalArgumentException("tokenHash 는 " + TOKEN_HASH_LENGTH + "자리 SHA-256 hex 여야 합니다.");
        }
        return tokenHash;
    }
}
