package com.preber.erpuser.user.application.service;

import com.preber.erpuser.user.api.dto.response.UserInternalResponse;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 다른 서비스가 이력에 남기거나 보여 줄 처리자 정보를 조회한다. 계정 상태와 관계없이 반환한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserInternalService {

    private final UserRepository userRepository;

    public UserInternalResponse getUser(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserException(UserErrorCode.USER_NOT_FOUND));

        return UserInternalResponse.from(user);
    }
}
