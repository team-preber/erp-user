package com.preber.erpuser.user.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * 사용자 계정 상태와 전이 규칙.
 *
 * <pre>
 * PENDING  → ACTIVE   : 첫 비밀번호 변경
 * PENDING  → INACTIVE : 비활성화
 * ACTIVE   → INACTIVE : 비활성화
 * ACTIVE   → PENDING  : 비밀번호 초기화
 * INACTIVE → ACTIVE   : 재활성화(비밀번호 변경 불필요)
 * INACTIVE → PENDING  : 재활성화(비밀번호 변경 필요)
 * </pre>
 */
public enum UserStatus {
    PENDING,
    ACTIVE,
    INACTIVE;

    public boolean canTransitTo(UserStatus target) {
        return allowedTargets().contains(target);
    }

    /** 첫 비밀번호 변경으로 활성화 가능한가. */
    public boolean canActivate() {
        return this == PENDING;
    }

    public boolean canDeactivate() {
        return this == PENDING || this == ACTIVE;
    }

    public boolean canReactivate() {
        return this == INACTIVE;
    }

    /** 비밀번호 초기화 가능한가. PENDING 은 상태 유지, INACTIVE 는 거부. */
    public boolean canResetPassword() {
        return this == ACTIVE || this == PENDING;
    }

    public boolean canLogin() {
        return this != INACTIVE;
    }

    private Set<UserStatus> allowedTargets() {
        return switch (this) {
            case PENDING -> EnumSet.of(ACTIVE, INACTIVE);
            case ACTIVE -> EnumSet.of(INACTIVE, PENDING);
            case INACTIVE -> EnumSet.of(ACTIVE, PENDING);
        };
    }
}
