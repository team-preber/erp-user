package com.preber.erpuser.user.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpuser.auth.infra.token.AccessTokenIssuer;
import com.preber.erpuser.auth.infra.token.JwtKeyConfig;
import com.preber.erpuser.global.config.ClockConfig;
import com.preber.erpuser.global.security.BearerTokenResolverConfig;
import com.preber.erpuser.user.api.dto.response.UserInternalResponse;
import com.preber.erpuser.user.application.service.UserInternalService;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.fixture.UserFixture;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
 * 사용자 내부 API의 응답 형식, 오류 변환, 역할 검사와 비밀번호 변경 제한을 실제 보안 설정으로 확인한다.
 */
@WebMvcTest(UserInternalController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
@Import({JwtKeyConfig.class, AccessTokenIssuer.class, ClockConfig.class, BearerTokenResolverConfig.class})
@ActiveProfiles("test")
class UserInternalControllerTest {

    private static final TestTokenFactory TOKENS = TestTokenFactory.fromTestKeys();

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private AccessTokenIssuer accessTokenIssuer;

    @MockitoBean
    private UserInternalService userInternalService;

    private MvcTestResult get(String uri, String token) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    @Test
    @DisplayName("지점 역할 토큰으로도 ID, 이름, 사번만 응답한다")
    void returnsIdNameAndEmployeeNumberForBranchRole() {
        given(userInternalService.getUser(1L)).willReturn(new UserInternalResponse(1L, "박철수", "BR001"));

        User caller = UserFixture.branchStaffWithId(12L, "BR012", 102L);
        MvcTestResult result = get("/internal/v1/users/1", accessTokenIssuer.issue(caller, false).value());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.data.id").isEqualTo(1);
        assertThat(result).bodyJson().extractingPath("$.data.name").isEqualTo("박철수");
        assertThat(result).bodyJson().extractingPath("$.data.employeeNumber").isEqualTo("BR001");
        assertThat(result).bodyJson().doesNotHavePath("$.data.role");
        assertThat(result).bodyJson().doesNotHavePath("$.data.status");
    }

    @Test
    @DisplayName("비밀번호 변경이 필요한 토큰은 403 PASSWORD_CHANGE_REQUIRED이며 서비스를 호출하지 않는다")
    void rejectsPasswordChangeRequiredToken() {
        User caller = UserFixture.branchStaffWithId(12L, "BR012", 102L);

        MvcTestResult result = get("/internal/v1/users/1", accessTokenIssuer.issue(caller, true).value());

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("PASSWORD_CHANGE_REQUIRED");
        verifyNoInteractions(userInternalService);
    }

    @Test
    @DisplayName("사용자가 없으면 404 USER_NOT_FOUND")
    void returnsUserNotFoundCode() {
        given(userInternalService.getUser(99L)).willThrow(new UserException(UserErrorCode.USER_NOT_FOUND));

        MvcTestResult result = get("/internal/v1/users/99", TOKENS.validToken("ADMIN"));

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("USER_NOT_FOUND");
    }

    @Test
    @DisplayName("명세에 없는 역할의 토큰은 403 ACCESS_DENIED이며 서비스를 호출하지 않는다")
    void rejectsTokenWithoutKnownRole() {
        MvcTestResult result = get("/internal/v1/users/1", TOKENS.validToken("GUEST"));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("ACCESS_DENIED");
        verifyNoInteractions(userInternalService);
    }
}
