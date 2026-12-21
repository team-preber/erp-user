package com.preber.erpuser.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpuser.auth.api.controller.JwksController;
import com.preber.erpuser.auth.infra.token.JwtKeyConfig;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * permit 경로와 인증이 필요한 경로를 실제 보안 설정으로 확인한다.
 * 인증 컨트롤러는 ERP-95에서 만들므로 지금은 404가 나오며, 여기서는 401이 아닌 것만 확인
 */
@WebMvcTest(JwksController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
@Import({JwtKeyConfig.class, BearerTokenResolverConfig.class})
@ActiveProfiles("test")
class PermitPathSecurityTest {

    @Autowired
    private MockMvcTester mvc;

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout"})
    @DisplayName("인증 경로는 토큰 없이 호출해도 401이 아니다")
    void authPathsDoNotRequireToken(String path) {
        MvcTestResult result = mvc.post().uri(path).exchange();

        assertThat(result.getResponse().getStatus()).isNotEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout"})
    @DisplayName("인증 경로는 만료되거나 잘못된 access token이 붙어 와도 401이 아니다")
    void authPathsIgnoreBearerToken(String path) {
        MvcTestResult result = mvc.post().uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")
                .exchange();

        assertThat(result.getResponse().getStatus()).isNotEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("그 밖의 경로는 토큰이 없으면 401 UNAUTHORIZED")
    void otherPathsRequireToken() {
        MvcTestResult result = mvc.get().uri("/api/v1/users/me").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("UNAUTHORIZED");
    }
}
