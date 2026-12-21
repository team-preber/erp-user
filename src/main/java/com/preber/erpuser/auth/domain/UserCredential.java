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
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.domain.Persistable;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 사용자 비밀번호 자격 증명
 * PK는 users.id와 같은 값을 외부에서 확인
 * 해시 인코딩은 서비스 계층(PasswordEncoder) 책임, 여기서는 BCrypt 해시 문자열만 확인
 */
@Getter
@Entity
@Table(name = "user_credentials")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserCredential implements Persistable<Long> {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "password_hash", nullable = false, length = 72)
    private String passwordHash;

    @Column(name = "is_password_change_required", nullable = false)
    private boolean passwordChangeRequired;

    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // 할당 ID 엔티티라 save() 때 merge(추가 SELECT)되지 않도록 신규 여부를 직접 관리한다.
    @Transient
    private boolean isNew = true;

    @Builder
    private UserCredential(Long userId, String passwordHash) {
        this.userId = userId;
        this.passwordHash = passwordHash;
        this.passwordChangeRequired = true;
    }

    // 사용자가 직접 비밀번호를 바꾼다. 변경 필요 표시를 해제한다.
    public void changePassword(String newPasswordHash, Instant changedAt) {
        this.passwordHash = newPasswordHash;
        this.passwordChangedAt = changedAt;
        this.passwordChangeRequired = false;
    }

    // 관리자 초기화로 임시 비밀번호를 설정한다. 다음 로그인 때 변경이 필요하다.
    public void resetPassword(String temporaryPasswordHash) {
        this.passwordHash = temporaryPasswordHash;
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
}
