package com.preber.erpuser.auth.api.controller;

import com.preber.erpcommon.web.response.ErpResponse;
import com.preber.erpuser.auth.api.cookie.RefreshTokenCookieFactory;
import com.preber.erpuser.auth.api.dto.request.ChangePasswordRequest;
import com.preber.erpuser.auth.api.dto.request.LoginRequest;
import com.preber.erpuser.auth.api.dto.response.LoginResponse;
import com.preber.erpuser.auth.application.dto.AuthResult;
import com.preber.erpuser.auth.application.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 로그인, 재발급, 로그아웃, 비밀번호 변경
 * 로그인, 재발급, 로그아웃은 erp.security.permit-paths에 있어 access token 없이 호출
 * 비밀번호 변경은 access token이 필요하고, 비밀번호 변경이 필요한 토큰으로도 호출할 수 있다.
 * 접속 IP는 server.forward-headers-strategy=native로 Tomcat이 신뢰하는 프록시를 건너뛰고 계산한 값(getRemoteAddr)을 사용
 */
@Tag(name = "인증", description = "로그인, 토큰 재발급, 로그아웃 API")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenCookieFactory refreshTokenCookieFactory;

    @Operation(
            summary = "로그인",
            description = """
                    - 허용 권한: 공개
                    - 사번, 비밀번호와 로그인 화면에서 고른 소속(ADMIN, HQ, BRANCH)으로 로그인한다
                    - 소속은 역할로 판단한다: ADMIN은 ADMIN, HQ는 HQ_MANAGER와 HQ_STAFF, BRANCH는 BRANCH_MANAGER와 BRANCH_STAFF
                    - Access Token은 응답 본문, Refresh Token은 HttpOnly 쿠키(refreshToken, Path=/api/v1/auth)로 반환
                    - passwordChangeRequired가 true면 비밀번호 변경 화면으로 이동
                    """
    )
    @ApiResponse(responseCode = "200", description = "로그인 성공")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: 사번, 비밀번호, 소속 누락, 사번 20자 초과")
    @ApiResponse(responseCode = "401", description = "INVALID_CREDENTIALS: 사번이 없거나 비밀번호 불일치, AFFILIATION_MISMATCH: 고른 소속과 계정 역할이 다름")
    @ApiResponse(responseCode = "403", description = "ACCOUNT_INACTIVE: 비활성 계정")
    @ApiResponse(responseCode = "503", description = "LOGIN_BUSY: 로그인이 몰려 제한 시간 안에 처리하지 못함")
    @PostMapping("/login")
    public ErpResponse<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        AuthResult result = authService.login(request, httpRequest.getRemoteAddr(), httpRequest.getHeader(HttpHeaders.USER_AGENT));
        setRefreshTokenCookie(httpResponse, result);
        return ErpResponse.ok(result.response());
    }

    @Operation(
            summary = "Access Token 재발급",
            description = """
                    - 허용 권한: 공개 (refreshToken 쿠키로 인증)
                    - Refresh Token Rotation: Access Token과 Refresh Token을 함께 새로 발급하고, 쓴 Refresh Token은 다시 쓸 수 없음
                    - 실패하면 401 하나로 응답 프론트는 300ms 뒤 한 번 재시도하고, 또 401이면 로그인 화면으로 이동
                    - 실패해도 쿠키를 지우지 않음(다른 탭이 방금 받은 새 쿠키를 지우지 않기 위해)
                    """
    )
    @ApiResponse(responseCode = "200", description = "재발급 성공")
    @ApiResponse(responseCode = "401", description = "INVALID_REFRESH_TOKEN: 쿠키 없음, 만료, 폐기, 이미 사용된 토큰")
    @ApiResponse(responseCode = "403", description = "ACCOUNT_INACTIVE: 비활성 계정")
    @PostMapping("/refresh")
    public ErpResponse<LoginResponse> refresh(
            @Parameter(description = "Refresh Token 쿠키 (브라우저가 자동으로 보냄)")
            @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String refreshToken,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse
    ) {
        AuthResult result = authService.refresh(refreshToken, httpRequest.getRemoteAddr(), httpRequest.getHeader(HttpHeaders.USER_AGENT));
        setRefreshTokenCookie(httpResponse, result);
        return ErpResponse.ok(result.response());
    }

    @Operation(
            summary = "로그아웃",
            description = """
                    - 허용 권한: 공개 (refreshToken 쿠키 기준, Access Token이 만료돼도 로그아웃 가능)
                    - 쿠키의 Refresh Token이 속한 계열을 폐기하고 쿠키를 삭제
                    - 쿠키가 없거나 이미 폐기된 토큰이어도 204 (여러 번 호출해도 결과 같음)
                    - Access Token은 만료(최대 5분)까지 유효하므로 프론트가 메모리에서 삭제
                    """
    )
    @ApiResponse(responseCode = "204", description = "로그아웃 성공")
    @PostMapping("/logout")
    public ErpResponse<Void> logout(
            @Parameter(description = "Refresh Token 쿠키 (브라우저가 자동으로 보냄)")
            @CookieValue(name = RefreshTokenCookieFactory.COOKIE_NAME, required = false) String refreshToken,
            HttpServletResponse httpResponse
    ) {
        authService.logout(refreshToken);
        httpResponse.addHeader(HttpHeaders.SET_COOKIE, refreshTokenCookieFactory.expire().toString());
        return ErpResponse.noContent();
    }

    @Operation(
            summary = "비밀번호 변경 (AU-04)",
            description = """
                    - 허용 권한: 로그인한 모든 사용자 (비밀번호 변경이 필요한 토큰 포함)
                    - 새 비밀번호: 8~64자(설정 erp.password-policy), 영문과 숫자 각 1자 이상, UTF-8 72바이트 이하
                    - PENDING 계정은 ACTIVE가 된다
                    - 모든 Refresh Token을 폐기하고(다른 기기 로그아웃) 새 Access Token과 Refresh Token 쿠키를 내려준다
                    - 새 비밀번호 확인 입력값 일치는 화면에서 검사한다
                    """
    )
    @ApiResponse(responseCode = "200", description = "변경 성공 (로그인 응답과 같은 형식, passwordChangeRequired=false)")
    @ApiResponse(responseCode = "400", description = "INVALID_INPUT_VALUE: 값 누락, INVALID_CURRENT_PASSWORD, PASSWORD_POLICY_VIOLATION, PASSWORD_SAME_AS_CURRENT")
    @ApiResponse(responseCode = "401", description = "UNAUTHORIZED: 토큰 없음 또는 만료")
    @ApiResponse(responseCode = "403", description = "ACCOUNT_INACTIVE: 비활성 계정")
    @PatchMapping("/password")
    public ErpResponse<LoginResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletResponse httpResponse
    ) {
        AuthResult result = authService.changePassword(Long.valueOf(jwt.getSubject()), request);
        setRefreshTokenCookie(httpResponse, result);
        return ErpResponse.ok(result.response());
    }

    private void setRefreshTokenCookie(HttpServletResponse httpResponse, AuthResult result) {
        httpResponse.addHeader(HttpHeaders.SET_COOKIE,
                refreshTokenCookieFactory.create(result.refreshToken(), result.refreshTokenExpiresAt()).toString());
    }
}
