package com.preber.erpuser.user.domain.repository;

import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long>, UserRepositoryCustom {

    // 로그인
    Optional<User> findByEmployeeNumber(String employeeNumber);

    // 사용자 등록 시 사번 중복 확인
    boolean existsByEmployeeNumber(String employeeNumber);

    // 마지막 ADMIN 비활성화 방지
    long countByRoleAndStatusNot(Role role, UserStatus status);
}
