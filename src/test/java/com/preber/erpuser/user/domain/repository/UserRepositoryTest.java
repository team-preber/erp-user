package com.preber.erpuser.user.domain.repository;

import static com.preber.erpuser.user.domain.fixture.UserFixture.branchStaff;
import static com.preber.erpuser.user.domain.fixture.UserFixture.hqStaff;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpuser.global.config.JpaAuditingConfig;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

/**
 * 사용자 조회 쿼리와 users 테이블 제약검증
 * V2 시드로 주입한 ADMIN 계정사용
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static User admin(String employeeNumber) {
        return User.builder()
                .employeeNumber(employeeNumber)
                .name("관리자")
                .role(Role.ADMIN)
                .warehouseName("본사")
                .build();
    }

    @Test
    @DisplayName("V2 시드로 PENDING 상태의 ADMIN 계정이 들어 있다")
    void seedsPendingAdmin() {
        User admin = userRepository.findByEmployeeNumber("ADMIN").orElseThrow();

        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getStatus()).isEqualTo(UserStatus.PENDING);
        assertThat(admin.getWarehouseId()).isNull();
    }

    @Test
    @DisplayName("사번으로 사용자를 찾고, 감사 시각이 채워진다")
    void findsByEmployeeNumber() {
        userRepository.save(branchStaff("E0002", 10L));
        flushAndClear();

        User found = userRepository.findByEmployeeNumber("E0002").orElseThrow();

        assertThat(found.getTenancyType()).isEqualTo(TenancyType.BRANCH);
        assertThat(found.getWarehouseId()).isEqualTo(10L);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    @DisplayName("없는 사번이면 빈 결과")
    void returnsEmptyForUnknownEmployeeNumber() {
        assertThat(userRepository.findByEmployeeNumber("UNKNOWN")).isEmpty();
    }

    @Test
    @DisplayName("같은 사번을 두 번 저장하면 유니크 제약 위반")
    void rejectsDuplicateEmployeeNumber() {
        userRepository.saveAndFlush(hqStaff("E0001"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(hqStaff("E0001")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("비활성이 아닌 ADMIN만 센다")
    void countsAdminsNotInactive() {
        userRepository.save(admin("A0001"));
        User inactiveAdmin = userRepository.save(admin("A0002"));
        inactiveAdmin.deactivate();
        userRepository.save(hqStaff("E0001"));
        flushAndClear();

        long count = userRepository.countByRoleAndStatusNot(Role.ADMIN, UserStatus.INACTIVE);

        assertThat(count).isEqualTo(2); // V2 시드 ADMIN + A0001
    }
}
