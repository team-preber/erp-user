package com.preber.erpuser.auth.domain;

import com.preber.erpuser.user.domain.Role;

/**
 * 로그인 화면에서 고르는 소속 구분 (ERP-189)
 * ADMIN도 소속 유형(tenancyType)은 HQ라서, 소속 유형이 아니라 역할로 판단한다.
 * - ADMIN: ADMIN
 * - HQ: HQ_MANAGER, HQ_STAFF
 * - BRANCH: BRANCH_MANAGER, BRANCH_STAFF
 */
public enum LoginAffiliation {
    ADMIN,
    HQ,
    BRANCH;

    public boolean matches(Role role) {
        return switch (this) {
            case ADMIN -> role == Role.ADMIN;
            case HQ -> role.isHq() && role != Role.ADMIN;
            case BRANCH -> role.isBranch();
        };
    }
}
