package com.preber.erpuser.auth.infra.token;

import com.preber.erpuser.user.domain.User;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/**
 * accessToken 발급
 * JWT 토큰
 * RS256 비대칭 키로 생성
 */
@Component
@RequiredArgsConstructor
public class AccessTokenIssuer {
    private static final String EMPLOYEE_NUMBER = "empNo";
    private static final String NAME = "name";
    private static final String ROLE = "role";
    private static final String TENANCY_TYPE = "tenancyType";
    private static final String WAREHOUSE_ID = "warehouseId";
    private static final String WAREHOUSE_NAME = "warehouseName";
    private static final String PASSWORD_CHANGE_REQUIRED = "pwdChangeRequired";

    private final JwtEncoder jwtEncoder;
    private final JwtProperties jwtProperties;
    private final Clock clock;

    // true인 토큰은 4단계에서 비밀번호 변경, 내 정보, 로그아웃만 허용
    public AccessToken issue(User user, boolean passwordChangeRequired) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(jwtProperties.accessTokenTtl());

        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(jwtProperties.issuer())
                .audience(List.of(jwtProperties.audience()))
                .subject(String.valueOf(user.getId()))
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim(EMPLOYEE_NUMBER, user.getEmployeeNumber())
                .claim(NAME, user.getName())
                .claim(ROLE, user.getRole().name())
                .claim(TENANCY_TYPE, user.getTenancyType().name())
                .claim(WAREHOUSE_NAME, user.getWarehouseName())
                .claim(PASSWORD_CHANGE_REQUIRED, passwordChangeRequired);
        // 본사 역할은 소속 창고가 없음
        // claim()은 null 값을 받지 않으므로 claim 자체를 넣지 않는다.
        if (user.getWarehouseId() != null) {
            claims.claim(WAREHOUSE_ID, user.getWarehouseId());
        }

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        String tokenValue = jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new AccessToken(tokenValue, expiresAt, jwtProperties.accessTokenTtl().toSeconds());
    }
}
