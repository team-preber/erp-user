package com.preber.erpuser.auth.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpuser.auth.api.cookie.RefreshTokenCookieFactory;
import com.preber.erpuser.auth.api.dto.request.ChangePasswordRequest;
import com.preber.erpuser.auth.api.dto.request.LoginRequest;
import com.preber.erpuser.auth.api.dto.response.LoginResponse;
import com.preber.erpuser.auth.application.dto.AuthResult;
import com.preber.erpuser.auth.application.service.AuthService;
import com.preber.erpuser.auth.domain.LoginAffiliation;
import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import com.preber.erpuser.auth.infra.token.JwtKeyConfig;
import com.preber.erpuser.global.config.ClockConfig;
import com.preber.erpuser.global.security.BearerTokenResolverConfig;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(AuthController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
@Import({JwtKeyConfig.class, BearerTokenResolverConfig.class, RefreshTokenCookieFactory.class, ClockConfig.class})
@ActiveProfiles("test")
class AuthControllerTest {

    private static final String LOGIN_PATH = "/api/v1/auth/login";
    private static final String REFRESH_PATH = "/api/v1/auth/refresh";
    private static final String LOGOUT_PATH = "/api/v1/auth/logout";

    private static final String IP_ADDRESS = "203.0.113.10";
    private static final String USER_AGENT = "Mozilla/5.0";
    private static final String OLD_REFRESH_TOKEN = "old-refresh-token";
    private static final String NEW_REFRESH_TOKEN = "new-refresh-token";

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private AuthService authService;

    private static AuthResult authResult() {
        LoginResponse response = new LoginResponse("access-token", "Bearer", 300, false,
                new LoginResponse.UserResponse(1L, "BR001", "이지점", Role.BRANCH_STAFF, TenancyType.BRANCH, 10L, "강남지점"));
        return new AuthResult(response, NEW_REFRESH_TOKEN, Instant.now().plus(Duration.ofDays(7)));
    }

    // MockMvc 기본 remoteAddr는 127.0.0.1이므로 테스트용 외부 IP로 바꾼다.
    private static RequestPostProcessor remoteAddr(String ipAddress) {
        return request -> {
            request.setRemoteAddr(ipAddress);
            return request;
        };
    }

    private static String setCookieHeader(MvcTestResult result) {
        return result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
    }

    @Nested
    @DisplayName("로그인")
    class Login {

        private MvcTestResult login(String body) {
            return mvc.post().uri(LOGIN_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body)
                    .header(HttpHeaders.USER_AGENT, USER_AGENT)
                    .with(remoteAddr(IP_ADDRESS))
                    .exchange();
        }

        @Test
        @DisplayName("access token은 바디로, refresh token은 HttpOnly 쿠키로 내려주고 접속 IP와 User-Agent를 서비스에 넘긴다")
        void returnsTokens() {
            given(authService.login(any(LoginRequest.class), eq(IP_ADDRESS), eq(USER_AGENT))).willReturn(authResult());

            MvcTestResult result = login("""
                    {"employeeNumber": " BR001 ", "password": "Password1!", "affiliation": "BRANCH"}
                    """);

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(200);
            assertThat(result).bodyJson().extractingPath("$.data.accessToken").isEqualTo("access-token");
            assertThat(result).bodyJson().extractingPath("$.data.tokenType").isEqualTo("Bearer");
            assertThat(result).bodyJson().extractingPath("$.data.user.warehouseId").isEqualTo(10);
            assertThat(result).bodyJson().doesNotHavePath("$.data.refreshToken");
            assertThat(setCookieHeader(result))
                    .startsWith("refreshToken=" + NEW_REFRESH_TOKEN)
                    .contains("Path=/api/v1/auth", "HttpOnly", "Secure", "SameSite=Strict", "Max-Age=");

            ArgumentCaptor<LoginRequest> captor = ArgumentCaptor.forClass(LoginRequest.class);
            verify(authService).login(captor.capture(), eq(IP_ADDRESS), eq(USER_AGENT));
            assertThat(captor.getValue().employeeNumber()).isEqualTo("BR001");
            assertThat(captor.getValue().affiliation()).isEqualTo(LoginAffiliation.BRANCH);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "{\"employeeNumber\": \"BR001\", \"password\": \"Password1!\"}",
                "{\"employeeNumber\": \"BR001\", \"password\": \"Password1!\", \"affiliation\": \"UNKNOWN\"}"
        })
        @DisplayName("소속이 없거나 ADMIN, HQ, BRANCH가 아니면 400 INVALID_INPUT_VALUE이고 서비스를 호출하지 않는다")
        void rejectsMissingOrUnknownAffiliation(String body) {
            MvcTestResult result = login(body);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verifyNoInteractions(authService);
        }

        @Test
        @DisplayName("고른 소속이 계정과 다르면 401 AFFILIATION_MISMATCH이고 쿠키를 내리지 않는다")
        void rejectsAffiliationMismatch() {
            given(authService.login(any(LoginRequest.class), any(), any()))
                    .willThrow(new UserAuthException(UserAuthErrorCode.AFFILIATION_MISMATCH));

            MvcTestResult result = login("""
                    {"employeeNumber": "BR001", "password": "Password1!", "affiliation": "HQ"}
                    """);

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("AFFILIATION_MISMATCH");
            assertThat(setCookieHeader(result)).isNull();
        }

        @Test
        @DisplayName("사번이 비어 있으면 400 INVALID_INPUT_VALUE이고 서비스를 호출하지 않는다")
        void rejectsBlankEmployeeNumber() {
            MvcTestResult result = login("""
                    {"employeeNumber": "  ", "password": "Password1!", "affiliation": "BRANCH"}
                    """);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verifyNoInteractions(authService);
        }

        @Test
        @DisplayName("사번 또는 비밀번호가 틀리면 401 INVALID_CREDENTIALS이고 쿠키를 내리지 않는다")
        void rejectsInvalidCredentials() {
            given(authService.login(any(LoginRequest.class), any(), any()))
                    .willThrow(new UserAuthException(UserAuthErrorCode.INVALID_CREDENTIALS));

            MvcTestResult result = login("""
                    {"employeeNumber": "BR001", "password": "wrong", "affiliation": "BRANCH"}
                    """);

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.status").isEqualTo(401);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CREDENTIALS");
            assertThat(setCookieHeader(result)).isNull();
        }

        @Test
        @DisplayName("비활성 계정이면 403 ACCOUNT_INACTIVE")
        void rejectsInactiveAccount() {
            given(authService.login(any(LoginRequest.class), any(), any()))
                    .willThrow(new UserException(UserErrorCode.ACCOUNT_INACTIVE));

            MvcTestResult result = login("""
                    {"employeeNumber": "BR001", "password": "Password1!", "affiliation": "BRANCH"}
                    """);

            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCOUNT_INACTIVE");
        }
    }

    @Nested
    @DisplayName("재발급")
    class Refresh {

        @Test
        @DisplayName("쿠키의 refresh token으로 재발급하고 새 refresh token 쿠키를 내려준다")
        void rotatesCookie() {
            given(authService.refresh(OLD_REFRESH_TOKEN, IP_ADDRESS, USER_AGENT)).willReturn(authResult());

            MvcTestResult result = mvc.post().uri(REFRESH_PATH)
                    .cookie(new Cookie(RefreshTokenCookieFactory.COOKIE_NAME, OLD_REFRESH_TOKEN))
                    .header(HttpHeaders.USER_AGENT, USER_AGENT)
                    .with(remoteAddr(IP_ADDRESS))
                    .exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.accessToken").isEqualTo("access-token");
            assertThat(setCookieHeader(result)).startsWith("refreshToken=" + NEW_REFRESH_TOKEN);
        }

        @Test
        @DisplayName("만료되거나 잘못된 access token이 Authorization에 붙어 와도 재발급된다")
        void ignoresInvalidBearerToken() {
            given(authService.refresh(eq(OLD_REFRESH_TOKEN), any(), any())).willReturn(authResult());

            MvcTestResult result = mvc.post().uri(REFRESH_PATH)
                    .cookie(new Cookie(RefreshTokenCookieFactory.COOKIE_NAME, OLD_REFRESH_TOKEN))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer expired-or-invalid-token")
                    .exchange();

            assertThat(result).hasStatusOk();
        }

        @Test
        @DisplayName("재발급에 실패하면 401 INVALID_REFRESH_TOKEN이고 쿠키를 건드리지 않는다")
        void keepsCookieOnFailure() {
            given(authService.refresh(eq(OLD_REFRESH_TOKEN), any(), any()))
                    .willThrow(new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN));

            MvcTestResult result = mvc.post().uri(REFRESH_PATH)
                    .cookie(new Cookie(RefreshTokenCookieFactory.COOKIE_NAME, OLD_REFRESH_TOKEN))
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_REFRESH_TOKEN");
            assertThat(setCookieHeader(result)).isNull();
        }

        @Test
        @DisplayName("쿠키가 없으면 null로 서비스에 넘겨 같은 401로 응답한다")
        void passesNullWithoutCookie() {
            given(authService.refresh(isNull(), any(), any()))
                    .willThrow(new UserAuthException(UserAuthErrorCode.INVALID_REFRESH_TOKEN));

            MvcTestResult result = mvc.post().uri(REFRESH_PATH).exchange();

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_REFRESH_TOKEN");
        }
    }

    @Nested
    @DisplayName("로그아웃")
    class Logout {

        @Test
        @DisplayName("쿠키의 계열을 폐기하고 204와 삭제 쿠키(Max-Age=0)를 내려준다")
        void revokesAndExpiresCookie() {
            MvcTestResult result = mvc.post().uri(LOGOUT_PATH)
                    .cookie(new Cookie(RefreshTokenCookieFactory.COOKIE_NAME, OLD_REFRESH_TOKEN))
                    .exchange();

            assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(setCookieHeader(result))
                    .startsWith("refreshToken=;")
                    .contains("Path=/api/v1/auth", "Max-Age=0");
            verify(authService).logout(OLD_REFRESH_TOKEN);
        }

        @Test
        @DisplayName("쿠키가 없어도 204")
        void succeedsWithoutCookie() {
            MvcTestResult result = mvc.post().uri(LOGOUT_PATH).exchange();

            assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
            verify(authService).logout(null);
        }
    }

    @Nested
    @DisplayName("비밀번호 변경")
    class ChangePassword {

        private static final String PASSWORD_PATH = "/api/v1/auth/password";
        private static final TestTokenFactory TOKENS = TestTokenFactory.fromTestKeys();
        private static final String BODY = """
                {"currentPassword": "Tmp8xQ2w7Lk3", "newPassword": "Parts2026!"}
                """;

        private MvcTestResult change(String body, boolean withToken) {
            var request = mvc.patch().uri(PASSWORD_PATH).contentType(MediaType.APPLICATION_JSON).content(body);
            if (withToken) {
                request.header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKENS.validToken("7", "BRANCH_STAFF"));
            }
            return request.exchange();
        }

        @Test
        @DisplayName("토큰 sub의 사용자로 변경하고, 새 access token과 refresh 쿠키를 내려준다")
        void changesPassword() {
            given(authService.changePassword(eq(7L), any())).willReturn(authResult());

            MvcTestResult result = change(BODY, true);

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.accessToken").isEqualTo("access-token");
            assertThat(setCookieHeader(result)).startsWith("refreshToken=" + NEW_REFRESH_TOKEN);
            verify(authService).changePassword(7L, new ChangePasswordRequest("Tmp8xQ2w7Lk3", "Parts2026!"));
        }

        @Test
        @DisplayName("새 비밀번호가 비어 있으면 서비스를 부르지 않고 400 INVALID_INPUT_VALUE")
        void rejectsBlankNewPassword() {
            MvcTestResult result = change("""
                    {"currentPassword": "Tmp8xQ2w7Lk3", "newPassword": ""}
                    """, true);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_INPUT_VALUE");
            verifyNoInteractions(authService);
        }

        @Test
        @DisplayName("새 비밀번호 규칙 위반은 400 PASSWORD_POLICY_VIOLATION")
        void mapsPolicyViolation() {
            given(authService.changePassword(eq(7L), any()))
                    .willThrow(new UserAuthException(UserAuthErrorCode.PASSWORD_POLICY_VIOLATION));

            MvcTestResult result = change(BODY, true);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("PASSWORD_POLICY_VIOLATION");
        }

        @Test
        @DisplayName("현재 비밀번호가 틀리면 400 INVALID_CURRENT_PASSWORD")
        void mapsInvalidCurrentPassword() {
            given(authService.changePassword(eq(7L), any()))
                    .willThrow(new UserAuthException(UserAuthErrorCode.INVALID_CURRENT_PASSWORD));

            MvcTestResult result = change(BODY, true);

            assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("INVALID_CURRENT_PASSWORD");
        }

        @Test
        @DisplayName("토큰이 없으면 401 UNAUTHORIZED")
        void rejectsWithoutToken() {
            MvcTestResult result = change(BODY, false);

            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
            verifyNoInteractions(authService);
        }
    }
}
