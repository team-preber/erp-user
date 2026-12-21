package com.preber.erpuser.user.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpuser.auth.infra.token.AccessTokenIssuer;
import com.preber.erpuser.auth.infra.token.JwtKeyConfig;
import com.preber.erpuser.global.config.ClockConfig;
import com.preber.erpuser.global.security.BearerTokenResolverConfig;
import com.preber.erpuser.user.api.dto.response.LoginHistoryResponse;
import com.preber.erpuser.user.api.dto.response.MyInfoResponse;
import com.preber.erpuser.user.application.service.MyUserService;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.fixture.UserFixture;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 내 정보 API와 비밀번호 변경 필요 토큰의 접근 제한을 실제 보안 설정, 실제 토큰 발급기로 확인한다.
 */
@WebMvcTest(MyUserController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
@Import({JwtKeyConfig.class, AccessTokenIssuer.class, ClockConfig.class, BearerTokenResolverConfig.class})
@ActiveProfiles("test")
class MyUserControllerTest {

    private static final String ME_PATH = "/api/v1/users/me";
    private static final String HISTORIES_PATH = ME_PATH + "/login-histories";
    private static final Long USER_ID = 12L;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private AccessTokenIssuer accessTokenIssuer;

    @MockitoBean
    private MyUserService myUserService;

    private String bearer(boolean passwordChangeRequired) {
        User user = UserFixture.branchStaffWithId(USER_ID, "BR001", 102L);
        return "Bearer " + accessTokenIssuer.issue(user, passwordChangeRequired).value();
    }

    private static MyInfoResponse myInfo(UserStatus status) {
        return new MyInfoResponse(USER_ID, "BR001", "이지점", "사원", Role.BRANCH_STAFF, TenancyType.BRANCH, 102L,
                "강남지점", status, Instant.parse("2026-12-01T00:00:00Z"), null, null);
    }

    private static void assertErrorCode(MvcTestResult result, HttpStatus status, String code) {
        assertThat(result).hasStatus(status);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo(code);
    }

    @Nested
    @DisplayName("US-01 내 정보")
    class GetMyInfo {

        @Test
        @DisplayName("토큰 sub로 본인 정보를 돌려준다")
        void returnsMyInfo() {
            given(myUserService.getMyInfo(USER_ID)).willReturn(myInfo(UserStatus.ACTIVE));

            MvcTestResult result = mvc.get().uri(ME_PATH).header(HttpHeaders.AUTHORIZATION, bearer(false)).exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.employeeNumber").isEqualTo("BR001");
        }

        @Test
        @DisplayName("비밀번호 변경이 필요한 토큰으로도 조회할 수 있다")
        void allowsPasswordChangeRequiredToken() {
            given(myUserService.getMyInfo(USER_ID)).willReturn(myInfo(UserStatus.PENDING));

            MvcTestResult result = mvc.get().uri(ME_PATH).header(HttpHeaders.AUTHORIZATION, bearer(true)).exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data.status").isEqualTo("PENDING");
        }

        @Test
        @DisplayName("토큰이 없으면 401 UNAUTHORIZED")
        void rejectsWithoutToken() {
            assertErrorCode(mvc.get().uri(ME_PATH).exchange(), HttpStatus.UNAUTHORIZED, "UNAUTHORIZED");
        }
    }

    @Nested
    @DisplayName("US-02 내 최근 로그인 기록")
    class GetMyLoginHistories {

        @Test
        @DisplayName("size를 넘기고 기록 배열을 돌려준다")
        void returnsHistories() {
            given(myUserService.getMyLoginHistories(USER_ID, 3)).willReturn(List.of(
                    new LoginHistoryResponse(Instant.parse("2026-12-09T23:55:00Z"), "203.0.113.10", "Mozilla/5.0")));

            MvcTestResult result = mvc.get().uri(HISTORIES_PATH).param("size", "3")
                    .header(HttpHeaders.AUTHORIZATION, bearer(false))
                    .exchange();

            assertThat(result).hasStatusOk();
            assertThat(result).bodyJson().extractingPath("$.data[0].ipAddress").isEqualTo("203.0.113.10");
        }

        @Test
        @DisplayName("size를 생략하면 null로 넘겨 서비스 기본값(5)을 쓴다")
        void passesNullSize() {
            given(myUserService.getMyLoginHistories(USER_ID, null)).willReturn(List.of());

            assertThat(mvc.get().uri(HISTORIES_PATH).header(HttpHeaders.AUTHORIZATION, bearer(false)).exchange())
                    .hasStatusOk();
            then(myUserService).should().getMyLoginHistories(USER_ID, null);
        }

        @ParameterizedTest(name = "size={0}")
        @ValueSource(strings = {"0", "21"})
        @DisplayName("size가 1~20이 아니면 400 INVALID_INPUT_VALUE")
        void rejectsInvalidSize(String size) {
            MvcTestResult result = mvc.get().uri(HISTORIES_PATH).param("size", size)
                    .header(HttpHeaders.AUTHORIZATION, bearer(false))
                    .exchange();

            assertErrorCode(result, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE");
        }

        @Test
        @DisplayName("비밀번호 변경이 필요한 토큰이면 403 PASSWORD_CHANGE_REQUIRED이고 서비스를 부르지 않는다")
        void rejectsPasswordChangeRequiredToken() {
            MvcTestResult result = mvc.get().uri(HISTORIES_PATH).header(HttpHeaders.AUTHORIZATION, bearer(true)).exchange();

            assertErrorCode(result, HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED");
            then(myUserService).shouldHaveNoInteractions();
        }
    }
}
