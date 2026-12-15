package com.preber.erpuser.user.infra.warehouse;

/**
 * Inventory 창고 응답 중 소속 검증에 필요한 필드만 확인
 * type은 Inventory 쪽 enum을 의존하지 않도록 문자열로 수신
 */
public record InventoryWarehouse(
        Long id,
        String name,
        String type,
        boolean active
) {
    private static final String BRANCH_TYPE = "BRANCH";

    public boolean isActiveBranch() {
        return BRANCH_TYPE.equals(type) && active;
    }
}
