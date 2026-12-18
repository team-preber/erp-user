package com.preber.erpuser.user.infra.warehouse;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 사용자 소속으로 지정할 창고가 활성 지점 창고인지 Inventory에 확인
 * 확인된 창고의 이름은 users.warehouse_name 스냅샷으로 저장
 * - 없는 창고, HQ 창고, 비활성 창고: 400 INVALID_TENANCY
 * - Inventory 장애, 타임아웃, 인증 실패, WAREHOUSE_NOT_FOUND가 아닌 404(경로 없음, 주소 설정 오류): 503 INVENTORY_UNAVAILABLE
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BranchWarehouseVerifier {

    private static final String WAREHOUSE_NOT_FOUND = "WAREHOUSE_NOT_FOUND";

    private final InventoryWarehouseClient inventoryWarehouseClient;
    private final JsonMapper jsonMapper;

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
            if (isInvalidWarehouse(exception)) {
                throw new UserException(UserErrorCode.INVALID_TENANCY);
            }
            log.warn("Inventory 창고 조회 실패. warehouseId={}, status={}", warehouseId, exception.status(), exception);
            throw new UserException(UserErrorCode.INVENTORY_UNAVAILABLE);
        }
    }

    // 400 또는 WAREHOUSE_NOT_FOUND 코드가 포함된 404를 창고 지정 오류로 판단
    private boolean isInvalidWarehouse(FeignException exception) {
        // 400 Bad Request는 잘못된 요청으로 판단
        if (exception.status() == HttpStatus.BAD_REQUEST.value()) {
            return true;
        }

        // 400과 404 이외의 오류는 창고 지정 오류가 아님
        if (exception.status() != HttpStatus.NOT_FOUND.value()) {
            return false;
        }
        try {
            // 오류 응답 본문에서 최상위 에러 코드를 추출
            String errorCode = jsonMapper.readTree(exception.contentUTF8())
                    .path("code")
                    .stringValue(null);

            // WAREHOUSE_NOT_FOUND인 404만 창고 지정 오류로 판단
            return WAREHOUSE_NOT_FOUND.equals(errorCode);
        } catch (JacksonException ignored) {
            // JSON 파싱 실패 시 창고 지정 오류로 판단하지 않음
            return false;
        }
    }
}
