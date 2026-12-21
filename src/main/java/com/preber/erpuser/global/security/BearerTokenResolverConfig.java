package com.preber.erpuser.global.security;

import com.preber.erpcommon.security.config.ErpSecurityProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.util.AntPathMatcher;

import java.util.List;

/**
 * permit 경로에서는 Authorization 헤더를 읽지 않아 refresh 요청을 통과시킴
 */
@Configuration
public class BearerTokenResolverConfig {
    // resource server 설정은 BearerTokenResolver 빈이 있으면 기본 구현 대신 빈을 사용
    @Bean
    public BearerTokenResolver bearerTokenResolver(ErpSecurityProperties erpSecurityProperties) {
        AntPathMatcher pathMatcher = new AntPathMatcher();
        DefaultBearerTokenResolver defaultResolver = new DefaultBearerTokenResolver();
        List<String> permitPaths = erpSecurityProperties.permitPaths();
        return request -> {
            String path = request.getRequestURI();
            boolean permitPath = permitPaths.stream().anyMatch(pattern -> pathMatcher.match(pattern,path));
            return  permitPath ? null: defaultResolver.resolve(request);
        };
    }
}
