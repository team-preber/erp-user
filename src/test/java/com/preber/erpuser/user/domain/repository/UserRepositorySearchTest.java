package com.preber.erpuser.user.domain.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.querydsl.autoconfigure.ErpQuerydslAutoConfiguration;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpuser.global.config.JpaAuditingConfig;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

/**
 * 사용자 목록(US-03) 검색 쿼리를 실제 PostgreSQL로 검증한다.
 * V2 시드 ADMIN이 함께 들어 있으므로 결과는 이 테스트가 넣은 사번(T로 시작)으로 좁혀 확인한다.
 * 이름은 정렬 규칙(ICU, C)에 따라 순서가 달라지지 않도록 영문 대문자로 시작한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnablePostgresTestContainer
@ImportAutoConfiguration(ErpQuerydslAutoConfiguration.class)
@Import(JpaAuditingConfig.class)
@ActiveProfiles("test")
class UserRepositorySearchTest {

    private static final PageRequest ALL = PageRequest.of(0, 50);
    private static final SortSpec<UserSortField> CREATED_AT_DESC =
            new SortSpec<>(UserSortField.CREATED_AT, Sort.Direction.DESC);
    private static final Long GANGNAM = 102L;
    private static final Long JAMSIL = 103L;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    private User hqManager;
    private User gangnamStaff;
    private User jamsilManager;

    private static User user(String employeeNumber, String name, Role role, Long warehouseId) {
        return User.builder()
                .employeeNumber(employeeNumber)
                .name(name)
                .role(role)
                .warehouseId(warehouseId)
                .warehouseName(warehouseId == null ? "본사" : "지점 " + warehouseId)
                .build();
    }

    private static UserSearchCondition keyword(String keyword) {
        return new UserSearchCondition(keyword, null, null, null, null);
    }

    private List<String> employeeNumbers(UserSearchCondition condition, SortSpec<UserSortField> sort) {
        return userRepository.search(condition, sort, ALL).getContent().stream()
                .map(User::getEmployeeNumber)
                .toList();
    }

    @BeforeEach
    void setUp() {
        hqManager = userRepository.save(user("THQ01", "Charlie", Role.HQ_MANAGER, null));
        gangnamStaff = userRepository.save(user("TBR01", "Alpha", Role.BRANCH_STAFF, GANGNAM));
        jamsilManager = userRepository.save(user("TBR02", "Bravo", Role.BRANCH_MANAGER, JAMSIL));
        jamsilManager.activate();
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @DisplayName("조건이 없으면 시드 ADMIN을 포함한 전체를 최근 등록 순으로 돌려준다")
    void returnsAllNewestFirst() {
        Page<User> page = userRepository.search(keyword(null), CREATED_AT_DESC, ALL);

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent()).extracting(User::getEmployeeNumber)
                .containsExactly("TBR02", "TBR01", "THQ01", "ADMIN");
    }

    @Test
    @DisplayName("keyword는 사번과 이름을 대소문자 구분 없이 부분 일치로 찾는다")
    void searchesByEmployeeNumberOrName() {
        assertThat(employeeNumbers(keyword("tbr"), CREATED_AT_DESC)).containsExactly("TBR02", "TBR01");
        assertThat(employeeNumbers(keyword(" alp "), CREATED_AT_DESC)).containsExactly("TBR01");
    }

    @Test
    @DisplayName("keyword의 %, _ 는 와일드카드가 아니라 글자 그대로 찾는다")
    void treatsLikeWildcardsLiterally() {
        assertThat(employeeNumbers(keyword("%"), CREATED_AT_DESC)).isEmpty();
        assertThat(employeeNumbers(keyword("T_R"), CREATED_AT_DESC)).isEmpty();
    }

    @Test
    @DisplayName("역할, 소속 유형, 지점 창고, 상태 조건을 함께 적용한다")
    void filtersByRoleTenancyWarehouseAndStatus() {
        assertThat(employeeNumbers(new UserSearchCondition("T", Role.HQ_MANAGER, null, null, null), CREATED_AT_DESC))
                .containsExactly("THQ01");
        assertThat(employeeNumbers(new UserSearchCondition("T", null, TenancyType.BRANCH, null, null), CREATED_AT_DESC))
                .containsExactly("TBR02", "TBR01");
        assertThat(employeeNumbers(new UserSearchCondition(null, null, null, GANGNAM, null), CREATED_AT_DESC))
                .containsExactly("TBR01");
        assertThat(employeeNumbers(new UserSearchCondition("T", null, null, null, UserStatus.ACTIVE), CREATED_AT_DESC))
                .containsExactly("TBR02");
    }

    @Test
    @DisplayName("사번, 이름 정렬과 방향을 적용한다")
    void sortsByEmployeeNumberAndName() {
        UserSearchCondition onlyTestUsers = keyword("T");

        assertThat(employeeNumbers(onlyTestUsers, new SortSpec<>(UserSortField.EMPLOYEE_NUMBER, Sort.Direction.ASC)))
                .containsExactly("TBR01", "TBR02", "THQ01");
        assertThat(employeeNumbers(onlyTestUsers, new SortSpec<>(UserSortField.NAME, Sort.Direction.DESC)))
                .containsExactly("THQ01", "TBR02", "TBR01");
    }

    @Test
    @DisplayName("페이지 크기만큼 자르고 전체 건수는 조건에 맞는 수를 센다")
    void pagesResults() {
        Page<User> page = userRepository.search(keyword("T"), CREATED_AT_DESC, PageRequest.of(0, 2));

        assertThat(page.getContent()).extracting(User::getEmployeeNumber).containsExactly("TBR02", "TBR01");
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.hasNext()).isTrue();
    }
}
