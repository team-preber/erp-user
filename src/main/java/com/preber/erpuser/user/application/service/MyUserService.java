package com.preber.erpuser.user.application.service;

import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.user.api.dto.response.LoginHistoryResponse;
import com.preber.erpuser.user.api.dto.response.MyInfoResponse;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 본인 정보 조회 (US-01, US-02). 사용자 ID는 Access Token의 sub
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyUserService {

    // US-02 size를 생략하면 5건. 최대값(20) 검증은 컨트롤러가 맡는다.
    static final int DEFAULT_LOGIN_HISTORY_SIZE = 5;

    private final UserRepository userRepository;
    private final UserCredentialRepository userCredentialRepository;
    private final LoginHistoryRepository loginHistoryRepository;

    /**
     * US-01 내 정보. 비밀번호 변경이 필요한 계정도 조회할 수 있다.
     */
    public MyInfoResponse getMyInfo(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));
        Instant passwordChangedAt = userCredentialRepository.findById(userId)
                .map(UserCredential::getPasswordChangedAt)
                .orElse(null);
        return MyInfoResponse.of(user, passwordChangedAt);
    }

    /**
     * US-02 내 최근 로그인 기록 (최신순)
     */
    public List<LoginHistoryResponse> getMyLoginHistories(Long userId, Integer size) {
        int limit = size == null ? DEFAULT_LOGIN_HISTORY_SIZE : size;
        return loginHistoryRepository.findByUserIdOrderByLoggedInAtDescIdDesc(userId, Limit.of(limit)).stream()
                .map(LoginHistoryResponse::from)
                .toList();
    }
}
