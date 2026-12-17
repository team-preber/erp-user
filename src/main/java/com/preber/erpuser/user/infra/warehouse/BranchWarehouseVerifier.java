package com.preber.erpuser.user.infra.warehouse;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * 사용자 소속으로 지정할 창고가 활성 지점 창고인지 Inventory에 확인
 * 확인된 창고의 이름은 users.warehouse_name 스냅샷으로 저장
 * - 없는 창고, HQ 창고, 비활성 창고: 400 INVALID_TENANCY
 * - Inventory 장애, 타임아웃, 인증 실패: 503 INVENTORY_UNAVAILABLE
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BranchWarehouseVerifier {

    private final InventoryWarehouseClient inventoryWarehouseClient;

    public InventoryWarehouse verify(Long warehouseId) {
        InventoryWarehouse warehouse = fetch(warehouseId);
        if (!warehouse.isActiveBranch()) {
            throw new UserException(UserErrorCode.INVALID_TENANCY);
        }
        return warehouse;
    }

    private InventoryWarehouse fetch(Long warehouseId) {
        try {
            ErpResponse<InventoryWarehouse> response = inventoryWarehouseClient.getWarehouse(warehouseId);
            if (response == null || response.getData() == null) {
                log.warn("Inventory 창고 조회 응답 본문 없음. warehouseId={}", warehouseId);
                throw new UserException(UserErrorCode.INVENTORY_UNAVAILABLE);
            }
            return response.getData();
        } catch (FeignException exception) {
            if (isNotFound(exception)) {
                throw new UserException(UserErrorCode.INVALID_TENANCY);
            }
            log.warn("Inventory 창고 조회 실패. warehouseId={}, status={}", warehouseId, exception.status(), exception);
            throw new UserException(UserErrorCode.INVENTORY_UNAVAILABLE);
        }
    }

    // 404 창고 없음. 400(숫자가 아닌 ID 등)도 잘못된 창고 지정으로 본다.
    private static boolean isNotFound(FeignException exception) {
        return exception.status() == HttpStatus.NOT_FOUND.value()
                || exception.status() == HttpStatus.BAD_REQUEST.value();
    }
}
