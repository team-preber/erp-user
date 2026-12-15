package com.preber.erpuser.user.application.service;

import static com.preber.erpuser.user.domain.fixture.UserFixture.branchStaffWithId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.BDDMockito.given;

import com.preber.erpuser.auth.domain.UserCredential;
import com.preber.erpuser.auth.domain.repository.UserCredentialRepository;
import com.preber.erpuser.user.api.dto.response.LoginHistoryResponse;
import com.preber.erpuser.user.api.dto.response.MyInfoResponse;
import com.preber.erpuser.user.domain.LoginHistory;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.repository.LoginHistoryRepository;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

@ExtendWith(MockitoExtension.class)
class MyUserServiceTest {

    private static final Long USER_ID = 12L;

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserCredentialRepository userCredentialRepository;
    @Mock
    private LoginHistoryRepository loginHistoryRepository;

    private MyUserService myUserService;

    @BeforeEach
    void setUp() {
        myUserService = new MyUserService(userRepository, userCredentialRepository, loginHistoryRepository);
    }

    @Test
    @DisplayName("내 정보와 비밀번호 변경 시각을 돌려준다")
    void returnsMyInfo() {
        Instant changedAt = Instant.parse("2026-12-01T00:05:00Z");
        UserCredential credential = UserCredential.builder().userId(USER_ID).passwordHash("hash").build();
        credential.changePassword("new-hash", changedAt);
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(branchStaffWithId(USER_ID, "BR001", 102L)));
        given(userCredentialRepository.findById(USER_ID)).willReturn(Optional.of(credential));

        MyInfoResponse response = myUserService.getMyInfo(USER_ID);

        assertThat(response.id()).isEqualTo(USER_ID);
        assertThat(response.employeeNumber()).isEqualTo("BR001");
        assertThat(response.status()).isEqualTo(UserStatus.PENDING);
        assertThat(response.passwordChangedAt()).isEqualTo(changedAt);
    }

    @Test
    @DisplayName("토큰의 사용자가 없으면 USER_NOT_FOUND")
    void rejectsUnknownUser() {
        given(userRepository.findById(USER_ID)).willReturn(Optional.empty());

        Throwable thrown = catchThrowable(() -> myUserService.getMyInfo(USER_ID));

        assertThat(thrown).isInstanceOfSatisfying(UserException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(UserErrorCode.USER_NOT_FOUND));
    }

    @Test
    @DisplayName("내 로그인 기록을 요청한 개수만큼, 생략하면 5건 가져온다")
    void returnsMyLoginHistories() {
        LoginHistory history = LoginHistory.builder()
                .userId(USER_ID)
                .loggedInAt(Instant.parse("2026-12-09T23:55:00Z"))
                .ipAddress("203.0.113.10")
                .userAgent("Mozilla/5.0")
                .build();
        given(loginHistoryRepository.findByUserIdOrderByLoggedInAtDescIdDesc(USER_ID, Limit.of(3)))
                .willReturn(List.of(history));
        given(loginHistoryRepository.findByUserIdOrderByLoggedInAtDescIdDesc(USER_ID, Limit.of(5)))
                .willReturn(List.of());

        assertThat(myUserService.getMyLoginHistories(USER_ID, 3)).containsExactly(new LoginHistoryResponse(
                Instant.parse("2026-12-09T23:55:00Z"), "203.0.113.10", "Mozilla/5.0"));
        assertThat(myUserService.getMyLoginHistories(USER_ID, null)).isEmpty();
    }
}
