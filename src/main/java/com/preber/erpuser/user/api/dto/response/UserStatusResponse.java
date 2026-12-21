package com.preber.erpuser.user.api.dto.response;

import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "사용자 상태 변경 결과 (US-08 비활성화, US-09 활성화)")
public record UserStatusResponse(
        @Schema(description = "사용자 ID", example = "31")
        Long id,
        @Schema(description = "바뀐 계정 상태. 비활성화는 INACTIVE, 활성화는 ACTIVE 또는 PENDING", example = "INACTIVE")
        UserStatus status
) {

    public static UserStatusResponse from(User user) {
        return new UserStatusResponse(user.getId(), user.getStatus());
    }
}
