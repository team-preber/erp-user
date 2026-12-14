package com.preber.erpuser.auth.infra.token;

import static com.preber.erpuser.user.domain.fixture.UserFixture.branchStaffWithId;
import static com.preber.erpuser.user.domain.fixture.UserFixture.hqStaffWithId;
import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class AccessTokenIssuerTest {

    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final JwtProperties PROPERTIES = new JwtProperties(
            "erp-auth", "erp-api", "test-key",
            new ClassPathResource("erp-security-test/test-private.pem"),
            new ClassPathResource("erp-security-test/test-public.pem"),
            Duration.ofMinutes(5), Duration.ofDays(7), Duration.ofSeconds(10));

    private final JwtKeyConfig jwtKeyConfig = new JwtKeyConfig();
    private final RSAKey signingKey = jwtKeyConfig.jwtSigningKey(PROPERTIES);
    private final AccessTokenIssuer accessTokenIssuer =
            new AccessTokenIssuer(jwtKeyConfig.jwtEncoder(signingKey), PROPERTIES, FIXED_CLOCK);

    // 만료 검증도 고정 시각 기준으로 해야 NOW + 5분 토큰이 실제 현재 시각 때문에 만료로 판정되지 않
    private Jwt decode(String tokenValue) throws JOSEException {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(signingKey.toRSAPublicKey()).build();
        JwtTimestampValidator timestampValidator = new JwtTimestampValidator();
        timestampValidator.setClock(FIXED_CLOCK);
        decoder.setJwtValidator(timestampValidator);
        return decoder.decode(tokenValue);
    }

    @Test
    @DisplayName("지점 사용자 토큰에 계약된 claim이 모두 들어간다")
    void includesBranchUserClaims() throws JOSEException {
        AccessToken accessToken = accessTokenIssuer.issue(branchStaffWithId(7L, "E0002", 10L), true);

        Jwt jwt = decode(accessToken.value());

        assertThat(jwt.getSubject()).isEqualTo("7");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("erp-auth");
        assertThat(jwt.getAudience()).containsExactly("erp-api");
        assertThat(jwt.getClaimAsString("empNo")).isEqualTo("E0002");
        assertThat(jwt.getClaimAsString("name")).isEqualTo("이지점");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("BRANCH_STAFF");
        assertThat(jwt.getClaimAsString("tenancyType")).isEqualTo("BRANCH");
        Long warehouseId = jwt.getClaim("warehouseId");
        assertThat(warehouseId).isEqualTo(10L);
        assertThat(jwt.getClaimAsString("warehouseName")).isEqualTo("강남지점");
        assertThat(jwt.getClaimAsBoolean("pwdChangeRequired")).isTrue();
        assertThat(jwt.getHeaders()).containsEntry("kid", "test-key");
    }

    @Test
    @DisplayName("본사 사용자 토큰에는 warehouseId claim이 없다")
    void omitsWarehouseIdForHqUser() throws JOSEException {
        AccessToken accessToken = accessTokenIssuer.issue(hqStaffWithId(1L, "E0001"), false);

        Jwt jwt = decode(accessToken.value());

        assertThat(jwt.hasClaim("warehouseId")).isFalse();
        assertThat(jwt.getClaimAsString("tenancyType")).isEqualTo("HQ");
        assertThat(jwt.getClaimAsBoolean("pwdChangeRequired")).isFalse();
    }

    @Test
    @DisplayName("발급 시각부터 5분 뒤 만료되고, expiresIn은 300초다")
    void expiresAfterAccessTokenTtl() throws JOSEException {
        AccessToken accessToken = accessTokenIssuer.issue(hqStaffWithId(1L, "E0001"), false);

        Jwt jwt = decode(accessToken.value());

        assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(accessToken.expiresAt()).isEqualTo(jwt.getExpiresAt());
        assertThat(accessToken.expiresIn()).isEqualTo(300L);
    }
}
