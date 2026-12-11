package com.preber.erpuser.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 사용자 비밀번호 자격 증명. PK 는 users.id 와 같은 값을 외부에서 받는다.
 * 해시 인코딩은 서비스 계층 책임이며, 여기서는 BCrypt 해시 문자열만 받는다.
 */
@Getter
@Entity
@Table(name = "user_credentials")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserCredential implements Persistable<Long> {

    private static final int PASSWORD_HASH_MAX_LENGTH = 72;

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "password_hash", nullable = false, length = PASSWORD_HASH_MAX_LENGTH)
    private String passwordHash;

    @Column(name = "is_password_change_required", nullable = false)
    private boolean passwordChangeRequired;

    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** 할당 ID 엔티티라 save() 시 merge(추가 SELECT)되지 않도록 신규 여부를 직접 관리한다. */
    @Transient
    private boolean isNew = true;

    @Builder
    private UserCredential(Long userId, String passwordHash) {
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.passwordHash = requireHash(passwordHash);
        this.passwordChangeRequired = true;
    }

    /** 사용자가 직접 비밀번호를 변경. 변경 필요 플래그를 해제한다. */
    public void changePassword(String newPasswordHash, Instant changedAt) {
        this.passwordHash = requireHash(newPasswordHash);
        this.passwordChangedAt = Objects.requireNonNull(changedAt, "changedAt must not be null");
        this.passwordChangeRequired = false;
    }

    /** 관리자 초기화로 임시 비밀번호 설정. 다음 로그인 때 변경이 필요하다. */
    public void resetPassword(String temporaryPasswordHash) {
        this.passwordHash = requireHash(temporaryPasswordHash);
        this.passwordChangeRequired = true;
    }

    @Override
    public Long getId() {
        return userId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    private static String requireHash(String hash) {
        if (hash == null || hash.isBlank()) {
            throw new IllegalArgumentException("passwordHash 는 비어 있을 수 없습니다.");
        }
        if (hash.length() > PASSWORD_HASH_MAX_LENGTH) {
            throw new IllegalArgumentException("passwordHash 는 " + PASSWORD_HASH_MAX_LENGTH + "자를 넘을 수 없습니다.");
        }
        return hash;
    }
}
