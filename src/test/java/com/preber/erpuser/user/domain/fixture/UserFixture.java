package com.preber.erpuser.user.domain.fixture;

import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.User;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 테스트용 사용자
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class UserFixture {
    public static User hqStaff(String employeeNumber) {
        return User.builder()
                .employeeNumber(employeeNumber)
                .name("김본사")
                .position("사원").role(Role.HQ_STAFF)
                .warehouseName("본사")
                .build();
    }

    public static User branchStaff(String employeeNumber, Long warehouseId) {
        return User.builder()
                .employeeNumber(employeeNumber)
                .name("이 지점")
                .position("사원")
                .role(Role.BRANCH_STAFF)
                .warehouseId(warehouseId)
                .warehouseName("강남지점")
                .build();
    }

    public static User hqStaffWithId(Long id, String employeeNumber) {
        return withId(hqStaff(employeeNumber), id);
    }

    public static User branchStaffWithId(Long id, String employeeNumber, Long warehouseId) {
        return withId(branchStaff(employeeNumber, warehouseId), id);
    }

    private static User withId(User user, Long id) {
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
