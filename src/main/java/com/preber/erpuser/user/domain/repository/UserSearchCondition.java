package com.preber.erpuser.user.domain.repository;

import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.UserStatus;

/**
 * 사용자 목록(US-03) 검색 조건. null인 조건은 적용하지 않는다.
 *
 * @param keyword 사번 또는 이름 부분 일치. 대소문자를 무시하고 %, _ 는 글자 그대로 찾는다. 공백만 있으면 조건 없음
 */
public record UserSearchCondition(
        String keyword,
        Role role,
        TenancyType tenancyType,
        Long warehouseId,
        UserStatus status
) {
}
