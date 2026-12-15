package com.preber.erpuser.user.api.dto.request;

import com.preber.erpuser.user.domain.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 사용자 수정 요청 (US-07). 보낸 필드만 바꾸고, null인 필드는 지금 값을 유지한다.
 * 사번은 바꿀 수 없다.
 */
@Schema(description = "사용자 수정 요청. 보낸 필드만 바꾼다")
public record UpdateUserRequest(
        @Schema(description = "이름 (최대 50자). 생략 시 유지", example = "이직원", nullable = true)
        @Size(min = 1, max = 50, message = "이름은 1자 이상 50자 이하여야 합니다.")
        String name,

        @Schema(description = "역할. 생략 시 유지. 소속 유형은 역할로 정해진다", example = "BRANCH_MANAGER", nullable = true)
        Role role,

        @Schema(description = """
                소속 지점 창고 ID
                - 지점 역할: 생략하면 지금 소속 지점을 유지한다. 본사 역할에서 지점 역할로 바꿀 때는 필수
                - 본사 역할: 보내지 않는다. 지점 역할에서 본사 역할로 바꾸면 소속은 자동으로 '본사'가 된다
                """, example = "102", nullable = true)
        @Positive(message = "창고 ID가 올바르지 않습니다.")
        Long warehouseId,

        @Schema(description = "직책 (최대 30자). 생략 시 유지, 빈 문자열이면 직책을 지운다", example = "과장", nullable = true)
        @Size(max = 30, message = "직책은 30자 이하여야 합니다.")
        String position
) {

    // 이름, 직책의 앞뒤 공백을 지운다. 공백만 보낸 이름은 빈 문자열이 되어 @Size(min = 1)에 걸린다.
    // 직책은 빈 문자열을 그대로 두어 '지우기'로 쓰고, 서비스에서 null로 저장한다.
    public UpdateUserRequest {
        name = name == null ? null : name.strip();
        position = position == null ? null : position.strip();
    }
}
