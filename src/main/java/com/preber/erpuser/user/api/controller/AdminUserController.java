package com.preber.erpuser.user.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpcommon.web.response.PageResponse;
import com.preber.erpuser.user.api.dto.request.CreateUserRequest;
import com.preber.erpuser.user.api.dto.request.UpdateUserRequest;
import com.preber.erpuser.user.api.dto.request.UserSearchRequest;
import com.preber.erpuser.user.api.dto.response.CreateUserResponse;
import com.preber.erpuser.user.api.dto.response.LoginHistoryResponse;
import com.preber.erpuser.user.api.dto.response.ResetPasswordResponse;
import com.preber.erpuser.user.api.dto.response.UserDetailResponse;
import com.preber.erpuser.user.api.dto.response.UserStatusResponse;
import com.preber.erpuser.user.api.dto.response.UserSummaryResponse;
import com.preber.erpuser.user.application.service.AdminUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 사용자 관리 (US-03 ~ US-10)
 * /api/v1/admin/** 는 공통 보안 설정이 ADMIN 역할만 허용한다 (토큰 없음 401, ADMIN 아님 403).
 * 요청자 ID는 Access Token의 sub에서 꺼낸다.
 */
@Tag(name = "관리자 사용자 관리", description = "사용자 목록, 등록, 상세, 로그인 기록, 수정, 비활성화, 활성화, 비밀번호 초기화 API")
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @Operation(
            summary = "사용자 목록 (US-03)",
            description = """
                    - 허용 권한: ADMIN
                    - keyword는 사번 또는 이름 부분 일치 (대소문자 무시)
                    - 역할, 소속 유형, 지점 창고, 상태로 거를 수 있고, 기본 정렬은 최근 등록 순
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: 검색 조건 형식 오류, SORT_NOT_ALLOWED: 허용하지 않는 정렬")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @GetMapping
    public ErpResponse<PageResponse<UserSummaryResponse>> search(
            @ParameterObject @Valid @ModelAttribute UserSearchRequest request
    ) {
        return ErpResponse.ok(adminUserService.search(request));
    }

    @Operation(
            summary = "사용자 등록 (US-04)",
            description = """
                    - 허용 권한: ADMIN
                    - PENDING 상태로 등록하고 임시 비밀번호를 이 응답에서 한 번만 내려준다
                    - 지점 역할은 Inventory에서 활성 지점 창고인지 확인하고 창고명을 소속명으로 저장한다
                    """
    )
    @ApiResponse(responseCode = "201", description = "등록 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE, ROLE_TENANCY_MISMATCH, INVALID_TENANCY")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @ApiResponse(responseCode = "409", description = "DUPLICATE_EMPLOYEE_NUMBER: 사번 중복")
    @ApiResponse(responseCode = "503", description = "INVENTORY_UNAVAILABLE: 창고 정보 조회 실패")
    @PostMapping
    public ErpResponse<CreateUserResponse> create(
            @Valid @RequestBody CreateUserRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return ErpResponse.created(adminUserService.create(request, requesterId(jwt)));
    }

    @Operation(summary = "사용자 상세 (US-05)", description = "- 허용 권한: ADMIN")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @ApiResponse(responseCode = "404", description = "USER_NOT_FOUND: 사용자 없음")
    @GetMapping("/{userId}")
    public ErpResponse<UserDetailResponse> getUser(@PathVariable Long userId) {
        return ErpResponse.ok(adminUserService.getUser(userId));
    }

    @Operation(summary = "사용자 로그인 기록 (US-06)", description = "- 허용 권한: ADMIN\n- 최신순")
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: size가 1~20이 아님")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @ApiResponse(responseCode = "404", description = "USER_NOT_FOUND: 사용자 없음")
    @GetMapping("/{userId}/login-histories")
    public ErpResponse<List<LoginHistoryResponse>> getLoginHistories(
            @PathVariable Long userId,
            @Parameter(description = "가져올 개수 (1~20, 생략 시 5)", example = "5")
            @RequestParam(required = false)
            @Min(value = 1, message = "size는 1 이상이어야 합니다.")
            @Max(value = 20, message = "size는 20 이하여야 합니다.")
            Integer size
    ) {
        return ErpResponse.ok(adminUserService.getLoginHistories(userId, size));
    }

    @Operation(
            summary = "사용자 수정 (US-07)",
            description = """
                    - 허용 권한: ADMIN
                    - 보낸 필드만 바꾼다. 사번은 바꿀 수 없다
                    - 바뀐 역할과 소속은 대상자의 Access Token 재발급 때 반영된다
                    """
    )
    @ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE, ROLE_TENANCY_MISMATCH, INVALID_TENANCY")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @ApiResponse(responseCode = "404", description = "USER_NOT_FOUND: 사용자 없음")
    @ApiResponse(responseCode = "409", description = "LAST_ADMIN: 마지막 활성 ADMIN의 역할 변경")
    @ApiResponse(responseCode = "503", description = "INVENTORY_UNAVAILABLE: 창고 정보 조회 실패")
    @PatchMapping("/{userId}")
    public ErpResponse<UserDetailResponse> update(
            @PathVariable Long userId,
            @Valid @RequestBody UpdateUserRequest request
    ) {
        return ErpResponse.ok(adminUserService.update(userId, request));
    }

    @Operation(
            summary = "사용자 비활성화 (US-08)",
            description = """
                    - 허용 권한: ADMIN
                    - ACTIVE, PENDING 계정을 INACTIVE로 바꾸고 대상자의 Refresh Token을 모두 폐기한다
                    - 이미 발급된 Access Token은 만료까지 유효하다
                    """
    )
    @ApiResponse(responseCode = "200", description = "비활성화 성공")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @ApiResponse(responseCode = "404", description = "USER_NOT_FOUND: 사용자 없음")
    @ApiResponse(responseCode = "409", description = "CANNOT_DEACTIVATE_SELF, LAST_ADMIN, INVALID_STATUS: 이미 비활성")
    @PostMapping("/{userId}/deactivate")
    public ErpResponse<UserStatusResponse> deactivate(@PathVariable Long userId, @AuthenticationPrincipal Jwt jwt) {
        return ErpResponse.ok(adminUserService.deactivate(userId, requesterId(jwt)));
    }

    @Operation(
            summary = "사용자 활성화 (US-09)",
            description = """
                    - 허용 권한: ADMIN
                    - INACTIVE 계정만 활성화한다. 비밀번호 변경이 필요한 계정은 PENDING, 아니면 ACTIVE
                    """
    )
    @ApiResponse(responseCode = "200", description = "활성화 성공")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @ApiResponse(responseCode = "404", description = "USER_NOT_FOUND: 사용자 없음")
    @ApiResponse(responseCode = "409", description = "INVALID_STATUS: INACTIVE가 아님")
    @PostMapping("/{userId}/activate")
    public ErpResponse<UserStatusResponse> activate(@PathVariable Long userId) {
        return ErpResponse.ok(adminUserService.activate(userId));
    }

    @Operation(
            summary = "비밀번호 초기화 (US-10)",
            description = """
                    - 허용 권한: ADMIN
                    - 새 임시 비밀번호를 이 응답에서 한 번만 내려주고, 대상자의 Refresh Token을 모두 폐기한다
                    - ACTIVE, PENDING 계정은 PENDING이 되고, INACTIVE 계정은 상태를 유지한다
                    - 본인 비밀번호는 비밀번호 변경(AU-04)을 사용한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "초기화 성공")
    @ApiResponse(responseCode = "403", description = "ACCESS_DENIED: ADMIN 아님")
    @ApiResponse(responseCode = "404", description = "USER_NOT_FOUND: 사용자 없음")
    @ApiResponse(responseCode = "409", description = "CANNOT_RESET_SELF: 자기 자신")
    @PostMapping("/{userId}/reset-password")
    public ErpResponse<ResetPasswordResponse> resetPassword(@PathVariable Long userId, @AuthenticationPrincipal Jwt jwt) {
        return ErpResponse.ok(adminUserService.resetPassword(userId, requesterId(jwt)));
    }

    // Access Token의 sub는 users.id
    private static Long requesterId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
