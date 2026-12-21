package com.preber.erpuser.user.domain.repository;

import com.preber.erpuser.user.domain.LoginHistory;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LoginHistoryRepository extends JpaRepository<LoginHistory, Long> {
    /**
     * 마이페이지, 사용자 상세의 최근 로그인 기록
     * DX_LOGIN_HISTORIES_USER_LOGGED_IN(user_id, logged_in_at DESC)인덱스 활용
     * 같은 시각 기록끼리 순서가 바뀌지 않도록 id를 보조 정렬로 활용
     */
    List<LoginHistory> findByUserIdOrderByLoggedInAtDescIdDesc(Long userId, Limit limit);
}
