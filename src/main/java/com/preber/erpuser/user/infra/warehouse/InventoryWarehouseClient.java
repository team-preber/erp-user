package com.preber.erpuser.user.infra.warehouse;

import com.preber.erpcommon.web.response.ErpResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Inventory 창고 단건 조회
 */
@FeignClient(
        name = "erp-inventory",
        contextId = "inventory-warehouse",
        url = "${erp.clients.inventory.url}",
        path = "/internal/v1/warehouses"
)
public interface InventoryWarehouseClient {

    @GetMapping("/{warehouseId}")
    ErpResponse<InventoryWarehouse> getWarehouse(@PathVariable("warehouseId") Long warehouseId);
}
