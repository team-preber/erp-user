package com.preber.erpuser.user.domain.repository;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpuser.user.domain.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface UserRepositoryCustom {

    // US-03 사용자 목록. 정렬은 pageable이 아니라 검증된 SortSpec으로 받는다.
    Page<User> search(UserSearchCondition condition, SortSpec<UserSortField> sort, Pageable pageable);
}
