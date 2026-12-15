package com.preber.erpuser.global.security;

import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 비밀번호 변경이 필요한 토큰(pwdChangeRequired=true)의 접근 제한
 * 허용 경로(비밀번호 변경, 내 정보, 로그아웃)를 뺀 나머지 API는 403 PASSWORD_CHANGE_REQUIRED
 * 허용 경로는 PasswordChangeRequiredConfig에서 제외한다.
 * 우선 erp-user 안에서만 적용하고, 다른 서비스 적용은 erp-common 후속 버전에서 공통 보안 모듈로 옮긴다.
 */
public class PasswordChangeRequiredInterceptor implements HandlerInterceptor {

    static final String PASSWORD_CHANGE_REQUIRED_CLAIM = "pwdChangeRequired";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof Jwt jwt
                && Boolean.TRUE.equals(jwt.getClaimAsBoolean(PASSWORD_CHANGE_REQUIRED_CLAIM))) {
            throw new UserAuthException(UserAuthErrorCode.PASSWORD_CHANGE_REQUIRED);
        }
        return true;
    }
}
