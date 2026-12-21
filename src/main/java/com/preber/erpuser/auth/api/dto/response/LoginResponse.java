package com.preber.erpuser.auth.api.dto.response;

import com.preber.erpuser.auth.infra.token.AccessToken;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 로그인 재발급 공통 응답
 * refresh token은 바디에 넣지 않고 HttpOnly 쿠키로만 전달
 */
@Schema(description = "로그인,토큰 재발급 응답")
public record LoginResponse(
        @Schema(description = "Access Token (JWT)")
        String accessToken,

        @Schema(description = "토큰 유형", example = "Bearer")
        String tokenType,

        @Schema(description = "Access Token 유효 시간(초)", example = "300")
        long expiresIn,

        @Schema(description = "true면 비밀번호 변경 화면으로 이동", example = "false")
        boolean passwordChangeRequired,

        @Schema(description = "로그인 사용자")
        UserResponse user
) {

    private static final String TOKEN_TYPE = "Bearer";

    public static LoginResponse of(AccessToken accessToken, User user, boolean passwordChangeRequired) {
        return new LoginResponse(
                accessToken.value(),
                TOKEN_TYPE,
                accessToken.expiresIn(),
                passwordChangeRequired,
                UserResponse.from(user)
        );
    }

    @Schema(description = "로그인 사용자 정보")
    public record UserResponse(
            @Schema(description = "사용자 ID", example = "12")
            Long id,

            @Schema(description = "사번", example = "BR001")
            String employeeNumber,

            @Schema(description = "이름", example = "김지점")
            String name,

            @Schema(description = "역할", example = "BRANCH_MANAGER")
            Role role,

            @Schema(description = "소속 유형", example = "BRANCH")
            TenancyType tenancyType,

            @Schema(description = "지점 창고 ID (본사는 null)", example = "102", nullable = true)
            Long warehouseId,

            @Schema(description = "소속 표시명", example = "강남 지점")
            String warehouseName
    ) {

        public static UserResponse from(User user) {
            return new UserResponse(
                    user.getId(),
                    user.getEmployeeNumber(),
                    user.getName(),
                    user.getRole(),
                    user.getTenancyType(),
                    user.getWarehouseId(),
                    user.getWarehouseName()
            );
        }
    }
}
