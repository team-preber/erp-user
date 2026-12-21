package com.preber.erpuser.user.api.dto.response;

import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "사용자 목록 항목 (US-03)")
public record UserSummaryResponse(
        @Schema(description = "사용자 ID", example = "12")
        Long id,
        @Schema(description = "사번", example = "BR001")
        String employeeNumber,
        @Schema(description = "이름", example = "김지점")
        String name,
        @Schema(description = "직책", example = "과장", nullable = true)
        String position,
        @Schema(description = "역할", example = "BRANCH_MANAGER")
        Role role,
        @Schema(description = "소속 유형", example = "BRANCH")
        TenancyType tenancyType,
        @Schema(description = "소속 지점 창고 ID. 본사는 null", example = "102", nullable = true)
        Long warehouseId,
        @Schema(description = "소속 표시명 (본사 또는 지점 창고명)", example = "강남 지점")
        String warehouseName,
        @Schema(description = "계정 상태", example = "ACTIVE")
        UserStatus status,
        @Schema(description = "등록 시각")
        Instant createdAt
) {

    public static UserSummaryResponse from(User user) {
        return new UserSummaryResponse(
                user.getId(),
                user.getEmployeeNumber(),
                user.getName(),
                user.getPosition(),
                user.getRole(),
                user.getTenancyType(),
                user.getWarehouseId(),
                user.getWarehouseName(),
                user.getStatus(),
                user.getCreatedAt());
    }
}
