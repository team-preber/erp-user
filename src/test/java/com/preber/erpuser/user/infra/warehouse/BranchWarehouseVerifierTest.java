package com.preber.erpuser.user.infra.warehouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.BDDMockito.given;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import feign.FeignException;
import feign.Request;
import feign.Request.HttpMethod;
import feign.Response;
import feign.RetryableException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class BranchWarehouseVerifierTest {

    private static final Long WAREHOUSE_ID = 102L;
    private static final Request REQUEST = Request.create(
            HttpMethod.GET, "/internal/v1/warehouses/102", Map.of(), null, StandardCharsets.UTF_8, null);

    @Mock
    private InventoryWarehouseClient inventoryWarehouseClient;

    private BranchWarehouseVerifier verifier;

    @BeforeEach
    void setUp() {
        verifier = new BranchWarehouseVerifier(inventoryWarehouseClient, JsonMapper.builder().build());
    }

    private void givenWarehouse(String type, boolean active) {
        given(inventoryWarehouseClient.getWarehouse(WAREHOUSE_ID)).willReturn(
                ErpResponse.ok(new InventoryWarehouse(WAREHOUSE_ID, "강남 지점", type, active)));
    }

    private void givenInventoryStatus(int status) {
        Response response = Response.builder()
                .status(status)
                .reason("error")
                .request(REQUEST)
                .headers(Map.of())
                .build();
        given(inventoryWarehouseClient.getWarehouse(WAREHOUSE_ID))
                .willThrow(FeignException.errorStatus("InventoryWarehouseClient#getWarehouse", response));
    }

    private void givenInventoryNotFound(String code) {
        Response response = Response.builder()
                .status(404)
                .reason("error")
                .request(REQUEST)
                .headers(Map.of())
                .body("{\"code\":\"" + code + "\"}", StandardCharsets.UTF_8)
                .build();
        given(inventoryWarehouseClient.getWarehouse(WAREHOUSE_ID))
                .willThrow(FeignException.errorStatus("InventoryWarehouseClient#getWarehouse", response));
    }

    private static void assertErrorCode(Throwable thrown, UserErrorCode errorCode) {
        assertThat(thrown).isInstanceOfSatisfying(UserException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(errorCode));
    }

    @Test
    @DisplayName("활성 지점 창고면 창고 정보를 그대로 돌려준다")
    void returnsActiveBranch() {
        givenWarehouse("BRANCH", true);

        InventoryWarehouse warehouse = verifier.verify(WAREHOUSE_ID);

        assertThat(warehouse).isEqualTo(new InventoryWarehouse(WAREHOUSE_ID, "강남 지점", "BRANCH", true));
    }

    @Test
    @DisplayName("HQ 창고면 INVALID_TENANCY")
    void rejectsHqWarehouse() {
        givenWarehouse("HQ", true);

        assertErrorCode(catchThrowable(() -> verifier.verify(WAREHOUSE_ID)), UserErrorCode.INVALID_TENANCY);
    }

    @Test
    @DisplayName("비활성 지점 창고면 INVALID_TENANCY")
    void rejectsInactiveBranch() {
        givenWarehouse("BRANCH", false);

        assertErrorCode(catchThrowable(() -> verifier.verify(WAREHOUSE_ID)), UserErrorCode.INVALID_TENANCY);
    }

    @Test
    @DisplayName("404 본문 코드가 WAREHOUSE_NOT_FOUND면 INVALID_TENANCY")
    void rejectsUnknownWarehouse() {
        givenInventoryNotFound("WAREHOUSE_NOT_FOUND");

        assertErrorCode(catchThrowable(() -> verifier.verify(WAREHOUSE_ID)), UserErrorCode.INVALID_TENANCY);
    }

    @Test
    @DisplayName("404 본문 코드가 WAREHOUSE_NOT_FOUND가 아니면(경로 없음 등) INVENTORY_UNAVAILABLE")
    void treatsOtherNotFoundAsUnavailable() {
        givenInventoryNotFound("NOT_FOUND");

        assertErrorCode(catchThrowable(() -> verifier.verify(WAREHOUSE_ID)), UserErrorCode.INVENTORY_UNAVAILABLE);
    }

    @ParameterizedTest(name = "Inventory {0}")
    @ValueSource(ints = {500, 503, 401, 403})
    @DisplayName("Inventory 장애, 인증 실패면 INVENTORY_UNAVAILABLE")
    void failsWhenInventoryErrors(int status) {
        givenInventoryStatus(status);

        assertErrorCode(catchThrowable(() -> verifier.verify(WAREHOUSE_ID)), UserErrorCode.INVENTORY_UNAVAILABLE);
    }

    @Test
    @DisplayName("연결 실패, 타임아웃이면 INVENTORY_UNAVAILABLE")
    void failsWhenInventoryUnreachable() {
        given(inventoryWarehouseClient.getWarehouse(WAREHOUSE_ID))
                .willThrow(new RetryableException(-1, "Read timed out", HttpMethod.GET, (Long) null, REQUEST));

        assertErrorCode(catchThrowable(() -> verifier.verify(WAREHOUSE_ID)), UserErrorCode.INVENTORY_UNAVAILABLE);
    }
}
