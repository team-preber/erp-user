package com.preber.erpuser.user.domain.repository;

import static com.preber.erpuser.user.domain.QUser.user;

import com.preber.erpcommon.web.request.SortSpec;
import com.preber.erpuser.user.domain.Role;
import com.preber.erpuser.user.domain.TenancyType;
import com.preber.erpuser.user.domain.User;
import com.preber.erpuser.user.domain.UserStatus;
import com.querydsl.core.types.Order;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.ComparableExpressionBase;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

@RequiredArgsConstructor
public class UserRepositoryImpl implements UserRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Page<User> search(UserSearchCondition condition, SortSpec<UserSortField> sort, Pageable pageable) {
        BooleanExpression[] where = conditionsOf(condition);

        List<User> content = queryFactory
                .selectFrom(user)
                .where(where)
                .orderBy(orderOf(sort))
                .offset(pageable.getOffset())
                .limit(pageable.getPageSize())
                .fetch();

        JPAQuery<Long> countQuery = queryFactory
                .select(user.count())
                .from(user)
                .where(where);

        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    private BooleanExpression[] conditionsOf(UserSearchCondition condition) {
        return new BooleanExpression[] {
                keywordContains(condition.keyword()),
                roleEq(condition.role()),
                tenancyTypeEq(condition.tenancyType()),
                warehouseIdEq(condition.warehouseId()),
                statusEq(condition.status())
        };
    }

    // containsIgnoreCase는 LIKE 특수문자(%, _)를 이스케이프하므로 입력 글자 그대로 찾는다.
    private BooleanExpression keywordContains(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String value = keyword.strip();
        return user.employeeNumber.containsIgnoreCase(value).or(user.name.containsIgnoreCase(value));
    }

    private BooleanExpression roleEq(Role role) {
        return role == null ? null : user.role.eq(role);
    }

    private BooleanExpression tenancyTypeEq(TenancyType tenancyType) {
        return tenancyType == null ? null : user.tenancyType.eq(tenancyType);
    }

    private BooleanExpression warehouseIdEq(Long warehouseId) {
        return warehouseId == null ? null : user.warehouseId.eq(warehouseId);
    }

    private BooleanExpression statusEq(UserStatus status) {
        return status == null ? null : user.status.eq(status);
    }

    // 같은 값끼리 페이지마다 순서가 바뀌지 않도록 id를 같은 방향의 보조 정렬로 둔다.
    private OrderSpecifier<?>[] orderOf(SortSpec<UserSortField> sort) {
        ComparableExpressionBase<?> key = switch (sort.field()) {
            case CREATED_AT -> user.createdAt;
            case EMPLOYEE_NUMBER -> user.employeeNumber;
            case NAME -> user.name;
        };
        Order order = sort.isAscending() ? Order.ASC : Order.DESC;
        return new OrderSpecifier<?>[] {
                new OrderSpecifier<>(order, key),
                new OrderSpecifier<>(order, user.id)
        };
    }
}
