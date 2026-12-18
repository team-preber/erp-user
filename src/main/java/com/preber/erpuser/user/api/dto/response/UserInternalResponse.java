package com.preber.erpuser.user.api.dto.response;

import com.preber.erpuser.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "서비스 간 사용자 조회")
public record UserInternalResponse(
        @Schema(description = "사용자 ID", example = "1")
        Long id,

        @Schema(description = "사용자 이름", example = "박철수")
        String name,

        @Schema(description = "사번", example = "BR001")
        String employeeNumber
) {

    public static UserInternalResponse from(User user) {
        return new UserInternalResponse(user.getId(), user.getName(), user.getEmployeeNumber());
    }
}
