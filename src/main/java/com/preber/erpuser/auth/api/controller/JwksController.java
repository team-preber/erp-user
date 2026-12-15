package com.preber.erpuser.auth.api.controller;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.MediaType;

import java.util.Map;

/**
 * 다른 서비스와 Gateway가 토큰 서명 검증용 공개키를 요청하는 컨트롤러
 * JWKS는 표준 형식이어야 하므로 ErpResponse로 감싸지 않음
 * Gateway에서 외부로 라우팅하지 않는 내부 API
 */
@Tag(name = "JWKS", description = "토큰 서명 검증용 공개키 요청 엔드포인트(내부 API)")
@RestController
public class JwksController {

    private final Map<String, Object> jwks;

    // 키가 서버 시작 후 바뀌지 않으므로 한 번만 만듦
    // toPublicJWK()로 개인키 성분을 제거
    public JwksController(RSAKey jwtSigningKey) {
        this.jwks = new JWKSet(jwtSigningKey.toPublicJWK()).toJSONObject();
    }

    @Operation(summary = "공개키 목록 조회")
    @GetMapping(value = "/.well-known/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> getJwks() {
        return jwks;
    }
}
