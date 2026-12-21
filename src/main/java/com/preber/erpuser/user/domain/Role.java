package com.preber.erpuser.user.domain;

import lombok.Getter;

@Getter
public enum Role {
    ADMIN(TenancyType.HQ),
    HQ_MANAGER(TenancyType.HQ),
    HQ_STAFF(TenancyType.HQ),
    BRANCH_MANAGER(TenancyType.BRANCH),
    BRANCH_STAFF(TenancyType.BRANCH);

    private final TenancyType tenancyType;

    Role(TenancyType tenancyType) {
        this.tenancyType = tenancyType;
    }

    public boolean isHq() {
        return tenancyType == TenancyType.HQ;
    }

    public boolean isBranch() {
        return tenancyType == TenancyType.BRANCH;
    }
}
