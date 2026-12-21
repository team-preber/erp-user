package com.preber.erpuser.auth.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.jwk.RSAKey;
import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpuser.auth.infra.token.JwtKeyConfig;
import com.preber.erpuser.global.security.BearerTokenResolverConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest(JwksController.class)
@ImportAutoConfiguration({ErpCommonWebAutoConfiguration.class, ErpSecurityAutoConfiguration.class})
@Import({JwtKeyConfig.class, BearerTokenResolverConfig.class})
@ActiveProfiles("test")
class JwksControllerTest {

    private static final String JWKS_PATH = "/.well-known/jwks.json";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private RSAKey jwtSigningKey;

    @Test
    @DisplayName("토큰 없이 서명 공개키를 표준 JWKS 형식으로 조회한다")
    void returnsPublicKeyWithoutToken() {
        MvcTestResult result = mvc.get().uri(JWKS_PATH).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.keys[0].kid").isEqualTo(jwtSigningKey.getKeyID());
        assertThat(result).bodyJson().extractingPath("$.keys[0].kty").isEqualTo("RSA");
        assertThat(result).bodyJson().extractingPath("$.keys[0].alg").isEqualTo("RS256");
        assertThat(result).bodyJson().extractingPath("$.keys[0].use").isEqualTo("sig");
        assertThat(result).bodyJson().extractingPath("$.keys[0].n")
                .isEqualTo(jwtSigningKey.getModulus().toString());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"d", "p", "q", "dp", "dq", "qi"})
    @DisplayName("개인키 성분은 내보내지 않는다")
    void doesNotExposePrivateKeyParameters(String privateParameter) {
        MvcTestResult result = mvc.get().uri(JWKS_PATH).exchange();

        assertThat(result).bodyJson().doesNotHavePath("$.keys[0]." + privateParameter);
    }

    @Test
    @DisplayName("Authorization 헤더에 잘못된 토큰이 있어도 조회된다")
    void ignoresInvalidBearerToken() {
        MvcTestResult result = mvc.get().uri(JWKS_PATH)
                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token")
                .exchange();

        assertThat(result).hasStatusOk();
    }
}
