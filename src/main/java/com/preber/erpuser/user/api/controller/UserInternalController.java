package com.preber.erpuser.user.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpuser.global.security.AllRoles;
import com.preber.erpuser.user.api.dto.response.UserInternalResponse;
import com.preber.erpuser.user.application.service.UserInternalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 다른 서비스가 호출하는 사용자 내부 API. Gateway로 외부에 열지 않는다.
 * 호출 서비스가 전달한 사용자 토큰의 역할과 비밀번호 변경 필요 여부를 검사한다.
 */
@Tag(name = "사용자 (내부)", description = "서비스 간 사용자 조회 API")
@ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음, 만료, 위조")
@ApiResponse(responseCode = "403", description = "ACCESS_DENIED: 허용 권한에 없는 역할, PASSWORD_CHANGE_REQUIRED: 비밀번호 변경 필요")
@RestController
@RequestMapping("/internal/v1/users")
@RequiredArgsConstructor
public class UserInternalController {

    private final UserInternalService userInternalService;

    @Operation(
            summary = "사용자 단건 조회",
            description = """
                    - 호출 서비스: Procurement (구매 주문 이력과 입고 기록의 처리자 이름), Inventory (재고 이력 상세의 처리자 사번과 이름)
                    - 인증: 호출 서비스가 전달한 사용자 액세스 토큰
                    - 허용 권한: ADMIN, HQ_MANAGER, HQ_STAFF, BRANCH_MANAGER, BRANCH_STAFF
                    - 이력의 처리자 표시가 목적이므로 계정 상태(대기, 비활성)에 관계없이 ID, 이름, 사번만 반환한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "404", description = "USER_NOT_FOUND: 해당 ID의 사용자 없음")
    @AllRoles
    @GetMapping("/{userId}")
    public ErpResponse<UserInternalResponse> getUser(
            @Parameter(description = "사용자 ID", example = "1") @PathVariable Long userId) {
        return ErpResponse.ok(userInternalService.getUser(userId));
    }
}
