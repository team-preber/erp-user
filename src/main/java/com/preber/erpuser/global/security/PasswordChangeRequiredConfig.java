package com.preber.erpuser.global.security;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 비밀번호 변경이 필요한 토큰이 쓸 수 있는 경로만 인터셉터에서 뺀다.
 * - /api/v1/auth/** : 비밀번호 변경(AU-04)과 로그인, 재발급, 로그아웃
 *   (로그인, 재발급, 로그아웃은 permit 경로라 토큰을 읽지 않으므로 원래 검사 대상이 아님)
 * - /api/v1/users/me : 내 정보(US-01). 내 로그인 기록(/api/v1/users/me/login-histories)은 제한 대상
 */
@Configuration
public class PasswordChangeRequiredConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new PasswordChangeRequiredInterceptor())
                .addPathPatterns("/api/**", "/internal/**")
                .excludePathPatterns("/api/v1/auth/**", "/api/v1/users/me");
    }
}
