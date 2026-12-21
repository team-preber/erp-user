package com.preber.erpuser.user.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpuser.user.api.dto.response.LoginHistoryResponse;
import com.preber.erpuser.user.api.dto.response.MyInfoResponse;
import com.preber.erpuser.user.application.service.MyUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 내 정보 (US-01, US-02). 로그인한 모든 사용자가 본인 정보만 조회한다.
 */
@Tag(name = "내 정보", description = "내 정보, 내 최근 로그인 기록 API")
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class MyUserController {

    private final MyUserService myUserService;

    @Operation(
            summary = "내 정보 (US-01)",
            description = """
                    - 허용 권한: 로그인한 모든 사용자 (비밀번호 변경이 필요한 토큰 포함)
                    - 토큰의 sub로 본인을 조회한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음 또는 만료")
    @GetMapping
    public ErpResponse<MyInfoResponse> getMyInfo(@AuthenticationPrincipal Jwt jwt) {
        return ErpResponse.ok(myUserService.getMyInfo(userId(jwt)));
    }

    @Operation(
            summary = "내 최근 로그인 기록 (US-02)",
            description = """
                    - 허용 권한: 로그인한 모든 사용자 (비밀번호 변경이 필요한 토큰은 403)
                    - 본인의 로그인 기록을 최신순 배열로 돌려준다
                    """
    )
    @ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: size가 1~20이 아님")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음 또는 만료")
    @ApiResponse(responseCode = "403", description = "PASSWORD_CHANGE_REQUIRED: 비밀번호 변경 필요")
    @GetMapping("/login-histories")
    public ErpResponse<List<LoginHistoryResponse>> getMyLoginHistories(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "가져올 개수 (1~20, 생략 시 5)", example = "5")
            @RequestParam(required = false)
            @Min(value = 1, message = "size는 1 이상이어야 합니다.")
            @Max(value = 20, message = "size는 20 이하여야 합니다.")
            Integer size
    ) {
        return ErpResponse.ok(myUserService.getMyLoginHistories(userId(jwt), size));
    }

    // Access Token의 sub는 users.id
    private static Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }
}
