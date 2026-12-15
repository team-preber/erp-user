package com.preber.erpuser.user.api.dto.response;

import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "사용자 등록 응답 임시 비밀번호는 이 응답에서 한 번만 내려준다")
public record CreateUserResponse(
        @Schema(description = "사용자 ID", example = "13")
        Long id,
        @Schema(description = "사번", example = "BR002")
        String employeeNumber,
        @Schema(description = "이름", example = "박지점")
        String name,
        @Schema(description = "직책", example = "사원", nullable = true)
        String position,
        @Schema(description = "역할", example = "BRANCH_STAFF")
        Role role,
        @Schema(description = "소속 유형", example = "BRANCH")
        TenancyType tenancyType,
        @Schema(description = "소속 지점 창고 ID. 본사는 null", example = "102", nullable = true)
        Long warehouseId,
        @Schema(description = "소속 표시명 (본사 또는 지점 창고명)", example = "강남 지점")
        String warehouseName,
        @Schema(description = "계정 상태. 등록 직후는 PENDING", example = "PENDING")
        UserStatus status,
        @Schema(description = "임시 비밀번호 (영문,숫자 12자). 저장하지 않으므로 다시 조회할 수 없다", example = "Xa7k2Pq9Lm3T")
        String temporaryPassword,
        @Schema(description = "등록 시각")
        Instant createdAt
) {

    public static CreateUserResponse of(User user, String temporaryPassword) {
        return new CreateUserResponse(
                user.getId(),
                user.getEmployeeNumber(),
                user.getName(),
                user.getPosition(),
                user.getRole(),
                user.getTenancyType(),
                user.getWarehouseId(),
                user.getWarehouseName(),
                user.getStatus(),
                temporaryPassword,
                user.getCreatedAt());
    }

    // record 기본 toString은 모든 필드를 출력하므로, 로그에 찍혀도 임시 비밀번호가 남지 않게 가림
    @Override
    public String toString() {
        return "CreateUserResponse[id=" + id + ", employeeNumber=" + employeeNumber
                + ", role=" + role + ", status=" + status + ", temporaryPassword=****]";
    }
}
