package com.preber.erpuser.user.api.dto.response;

import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "비밀번호 초기화 결과 (US-10). 임시 비밀번호는 이 응답에서 한 번만 내려준다")
public record ResetPasswordResponse(
        @Schema(description = "사용자 ID", example = "31")
        Long id,
        @Schema(description = "계정 상태. ACTIVE, PENDING 계정은 PENDING, INACTIVE 계정은 INACTIVE 유지", example = "PENDING")
        UserStatus status,
        @Schema(description = "임시 비밀번호 (영문,숫자 12자). 저장하지 않으므로 다시 조회할 수 없다", example = "Nw4kP9sT2bVe")
        String temporaryPassword
) {

    public static ResetPasswordResponse of(User user, String temporaryPassword) {
        return new ResetPasswordResponse(user.getId(), user.getStatus(), temporaryPassword);
    }

    // record 기본 toString은 모든 필드를 출력하므로, 로그에 찍혀도 임시 비밀번호가 남지 않게 가림
    @Override
    public String toString() {
        return "ResetPasswordResponse[id=" + id + ", status=" + status + ", temporaryPassword=****]";
    }
}
