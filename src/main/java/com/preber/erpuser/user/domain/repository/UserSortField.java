package com.preber.erpuser.user.domain.repository;

import com.preber.erpcommon.web.request.SortField;
import lombok.RequiredArgsConstructor;

/**
 * 사용자 목록(US-03) 정렬 허용 필드. sort 파라미터의 정렬 키만 정하고, 정렬식은 UserRepositoryImpl이 만든다.
 * 필드를 추가하면 UserRepositoryImpl의 switch에 정렬식을 추가해야 컴파일된다.
 */
@RequiredArgsConstructor
public enum UserSortField implements SortField {
    CREATED_AT("createdAt"),
    EMPLOYEE_NUMBER("employeeNumber"),
    NAME("name");

    private final String sortKey;

    @Override
    public String sortKey() {
        return sortKey;
    }
}
