package com.preber.erpuser.user.api.dto.request;

import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.repository.UserSearchCondition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Schema(description = "사용자 목록 검색 조건 (US-03)")
public record UserSearchRequest(
        @Schema(description = "검색어 (사번 또는 이름 부분 일치, 대소문자 무시, 생략 시 전체)", example = "BR")
        @Size(max = 50, message = "검색어는 50자 이하여야 합니다.")
        String keyword,

        @Schema(description = "역할 (생략 시 전체)", example = "BRANCH_STAFF")
        Role role,

        @Schema(description = "소속 유형 (HQ, BRANCH, 생략 시 전체)", example = "BRANCH")
        TenancyType tenancyType,

        @Schema(description = "소속 지점 창고 ID (생략 시 전체)", example = "102")
        @Positive(message = "창고 ID는 양수여야 합니다.")
        Long warehouseId,

        @Schema(description = "계정 상태 (PENDING, ACTIVE, INACTIVE, 생략 시 전체)", example = "ACTIVE")
        UserStatus status,

        @Schema(description = "페이지 번호 (0부터 시작, 생략 시 0)", example = "0")
        @PositiveOrZero(message = "페이지 번호는 0 이상이어야 합니다.")
        Integer page,

        @Schema(description = "페이지 크기 (1~50, 생략 시 10)", example = "10")
        @Positive(message = "페이지 크기는 1 이상이어야 합니다.")
        @Max(value = 50, message = "페이지 크기는 50 이하여야 합니다.")
        Integer size,

        @Schema(description = """
                정렬 조건 (`필드,asc|desc`, 생략 시 `createdAt,desc`, 정렬 조건은 하나만 지정)
                - 허용 필드: createdAt, employeeNumber, name
                """, example = "createdAt,desc")
        @Size(max = 50, message = "정렬 조건은 50자 이하여야 합니다.")
        String sort
) {

    public UserSearchCondition toCondition() {
        return new UserSearchCondition(keyword, role, tenancyType, warehouseId, status);
    }
}
