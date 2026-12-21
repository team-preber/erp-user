package com.preber.erpuser.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.BDDMockito.given;

import com.preber.erpuser.user.api.dto.response.UserInternalResponse;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import com.preber.erpuser.user.domain.fixture.UserFixture;
import com.preber.erpuser.user.domain.repository.UserRepository;
import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserInternalServiceTest {

    @Mock
    private UserRepository userRepository;

    @Test
    @DisplayName("사용자가 있으면 ID, 이름, 사번만 돌려준다")
    void returnsIdNameAndEmployeeNumber() {
        User user = UserFixture.hqStaffWithId(1L, "HQ001");
        ReflectionTestUtils.setField(user, "name", "박철수");
        given(userRepository.findById(1L)).willReturn(Optional.of(user));

        UserInternalResponse response = new UserInternalService(userRepository).getUser(1L);

        assertThat(response).isEqualTo(new UserInternalResponse(1L, "박철수", "HQ001"));
    }

    @Test
    @DisplayName("대기 상태나 비활성 사용자도 이력의 처리자 표시를 위해 그대로 돌려준다")
    void returnsUserRegardlessOfStatus() {
        User pending = UserFixture.hqStaffWithId(2L, "HQ002");
        User inactive = UserFixture.hqStaffWithId(3L, "HQ003");
        ReflectionTestUtils.setField(inactive, "status", UserStatus.INACTIVE);
        given(userRepository.findById(2L)).willReturn(Optional.of(pending));
        given(userRepository.findById(3L)).willReturn(Optional.of(inactive));
        UserInternalService service = new UserInternalService(userRepository);

        assertThat(pending.getStatus()).isEqualTo(UserStatus.PENDING);
        assertThat(service.getUser(2L).id()).isEqualTo(2L);
        assertThat(service.getUser(3L).id()).isEqualTo(3L);
    }

    @Test
    @DisplayName("사용자가 없으면 USER_NOT_FOUND")
    void rejectsUnknownUser() {
        given(userRepository.findById(99L)).willReturn(Optional.empty());

        Throwable thrown = catchThrowable(() -> new UserInternalService(userRepository).getUser(99L));

        assertThat(thrown).isInstanceOfSatisfying(UserException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(UserErrorCode.USER_NOT_FOUND));
    }
}
