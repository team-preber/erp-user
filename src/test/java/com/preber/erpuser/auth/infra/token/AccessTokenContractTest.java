package com.preber.erpuser.auth.infra.token;

import static com.preber.erpuser.user.domain.fixture.UserFixture.hqStaffWithId;
import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;

/**
 * erp-user가 발급한 토큰을, 다른 서비스와 같은 리소스 서버 검증 설정(공개키, issuer, audience, 만료)으로 읽을 수 있는지 테스트
 * 발급 설정과 검증 설정 오류를 테스트
 */
@ActiveProfiles("test")
@EnablePostgresTestContainer
@SpringBootTest
class AccessTokenContractTest {

    @Autowired
    private AccessTokenIssuer accessTokenIssuer;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("발급한 토큰이 리소스 서버 검증을 통과한다")
    void issuedTokenPassesResourceServerValidation() {
        AccessToken accessToken = accessTokenIssuer.issue(hqStaffWithId(1L, "E0001"), false);

        Jwt jwt = jwtDecoder.decode(accessToken.value());

        assertThat(jwt.getSubject()).isEqualTo("1");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("HQ_STAFF");
    }
}
