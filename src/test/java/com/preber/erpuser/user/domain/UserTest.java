package com.preber.erpuser.user.domain;

import static com.preber.erpuser.user.domain.fixture.UserFixture.branchStaff;
import static com.preber.erpuser.user.domain.fixture.UserFixture.hqStaff;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.preber.erpuser.user.exception.UserErrorCode;
import com.preber.erpuser.user.exception.UserException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class UserTest {

    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");

    private static void assertErrorCode(Throwable thrown, UserErrorCode errorCode) {
        assertThat(thrown).isInstanceOfSatisfying(UserException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(errorCode));
    }

    private static User activeUser() {
        User user = hqStaff("E001");
        user.activate();
        return user;
    }

    private static User inactiveUser() {
        User user = hqStaff("E0001");
        user.deactivate();
        return user;
    }

    @Nested
    @DisplayName("사용자 생성")
    class Create {

        @Test
        @DisplayName("새 사용자는 PENDING이고 역할에 맞는 소속 유형을 가진다")
        void createsPendingUser() {
            User user = branchStaff("E0002", 10L);

            assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING);
            assertThat(user.getTenancyType()).isEqualTo(TenancyType.BRANCH);
            assertThat(user.getWarehouseId()).isEqualTo(10L);
        }

        @Test
        @DisplayName("본사 역할에 소속 창고를 지정하면 ROLE_TENANCY_MISMATCH")
        void rejectsHqRoleWithWarehouse() {
            Throwable thrown = catchThrowable(() -> User.builder()
                    .employeeNumber("E0001")
                    .name("김본사")
                    .role(Role.HQ_STAFF)
                    .warehouseId(10L)
                    .warehouseName("강남지점")
                    .build());

            assertErrorCode(thrown, UserErrorCode.ROLE_TENANCY_MISMATCH);
        }

        @Test
        @DisplayName("지점 역할에 소속 창고가 없으면 ROLE_TENANCY_MISMATCH")
        void rejectsBranchRoleWithoutWarehouse() {
            Throwable thrown = catchThrowable(() -> User.builder()
                    .employeeNumber("E0002")
                    .name("이지점")
                    .role(Role.BRANCH_STAFF)
                    .warehouseName("본사")
                    .build());

            assertErrorCode(thrown, UserErrorCode.ROLE_TENANCY_MISMATCH);
        }
    }

    @Nested
    @DisplayName("역할과 소속 변경")
    class ChangeRoleAndTenancy {

        @Test
        @DisplayName("본사 직원을 지점 직원으로 바꾸면 소속 유형과 창고가 함께 바뀐다")
        void changesHqStaffToBranchStaff() {
            User user = hqStaff("E0001");

            user.changeRoleAndTenancy(Role.BRANCH_STAFF, 10L, "강남지점");

            assertThat(user.getRole()).isEqualTo(Role.BRANCH_STAFF);
            assertThat(user.getTenancyType()).isEqualTo(TenancyType.BRANCH);
            assertThat(user.getWarehouseId()).isEqualTo(10L);
        }

        @Test
        @DisplayName("지점 역할로 바꾸면서 소속 창고를 빼면 ROLE_TENANCY_MISMATCH")
        void rejectsBranchRoleWithoutWarehouse() {
            User user = hqStaff("E0001");

            Throwable thrown = catchThrowable(() -> user.changeRoleAndTenancy(Role.BRANCH_STAFF, null, "본사"));

            assertErrorCode(thrown, UserErrorCode.ROLE_TENANCY_MISMATCH);
        }
    }

    @Nested
    @DisplayName("계정 상태 변경")
    class ChangeStatus {

        @Test
        @DisplayName("PENDING 계정을 활성화하면 ACTIVE")
        void activatesPendingUser() {
            User user = hqStaff("E0001");

            user.activate();

            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        @Test
        @DisplayName("ACTIVE 계정을 다시 활성화하면 INVALID_STATUS")
        void rejectsActivatingActiveUser() {
            User user = activeUser();

            Throwable thrown = catchThrowable(user::activate);

            assertErrorCode(thrown, UserErrorCode.INVALID_STATUS);
        }

        @Test
        @DisplayName("이미 비활성인 계정을 비활성화하면 INVALID_STATUS")
        void rejectsDeactivatingInactiveUser() {
            User user = inactiveUser();

            Throwable thrown = catchThrowable(user::deactivate);

            assertErrorCode(thrown, UserErrorCode.INVALID_STATUS);
        }

        @Test
        @DisplayName("비밀번호 변경이 필요하도록 재활성화하면 PENDING")
        void reactivatesToPending() {
            User user = inactiveUser();

            user.reactivate(true);

            assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING);
        }

        @Test
        @DisplayName("비밀번호 변경 없이 재활성화하면 ACTIVE")
        void reactivatesToActive() {
            User user = inactiveUser();

            user.reactivate(false);

            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        @Test
        @DisplayName("비활성이 아닌 계정을 재활성화하면 INVALID_STATUS")
        void rejectsReactivatingActiveUser() {
            User user = activeUser();

            Throwable thrown = catchThrowable(() -> user.reactivate(false));

            assertErrorCode(thrown, UserErrorCode.INVALID_STATUS);
        }

        @Test
        @DisplayName("ACTIVE 계정의 비밀번호를 초기화하면 PENDING")
        void resetsActiveUserToPending() {
            User user = activeUser();

            user.markPasswordReset();

            assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING);
        }

        @Test
        @DisplayName("PENDING 계정의 비밀번호를 초기화해도 PENDING을 유지한다")
        void keepsPendingUserOnReset() {
            User user = hqStaff("E0001");

            user.markPasswordReset();

            assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING);
        }

        @Test
        @DisplayName("비활성 계정의 비밀번호를 초기화해도 INACTIVE를 유지한다")
        void keepsInactiveUserOnReset() {
            User user = inactiveUser();

            user.markPasswordReset();

            assertThat(user.getStatus()).isEqualTo(UserStatus.INACTIVE);
        }
    }

    @Nested
    @DisplayName("로그인 기록")
    class RecordLogin {

        @Test
        @DisplayName("로그인하면 마지막 로그인 시각이 기록된다")
        void recordsLastLoginAt() {
            User user = activeUser();

            user.recordLogin(NOW);

            assertThat(user.getLastLoginAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("비활성 계정이 로그인하면 ACCOUNT_INACTIVE")
        void rejectsInactiveUser() {
            User user = inactiveUser();

            Throwable thrown = catchThrowable(() -> user.recordLogin(NOW));

            assertErrorCode(thrown, UserErrorCode.ACCOUNT_INACTIVE);
        }
    }

}
