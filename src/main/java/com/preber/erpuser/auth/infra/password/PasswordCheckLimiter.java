package com.preber.erpuser.auth.infra.password;

import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 동시에 실행하는 BCrypt 비교 수를 제한한다.
 * 제한이 없으면 로그인이 몰릴 때 요청 스레드가 모두 CPU를 나눠 써 비교 하나가 수 초씩 걸리고,
 * 비밀번호와 관계없는 재발급 요청까지 함께 늦어진다.
 * 먼저 온 요청부터 처리하고, 제한 시간 안에 차례가 오지 않으면 503 LOGIN_BUSY
 */
@Component
@EnableConfigurationProperties(PasswordCheckProperties.class)
public class PasswordCheckLimiter {

    private final Semaphore permits;
    private final long waitTimeoutMillis;

    public PasswordCheckLimiter(PasswordCheckProperties properties) {
        this.permits = new Semaphore(properties.maxConcurrent(), true);
        this.waitTimeoutMillis = properties.waitTimeout().toMillis();
    }

    public void run(Runnable passwordCheck) {
        if (!acquire()) {
            throw new UserAuthException(UserAuthErrorCode.LOGIN_BUSY);
        }
        try {
            passwordCheck.run();
        } finally {
            permits.release();
        }
    }

    private boolean acquire() {
        try {
            return permits.tryAcquire(waitTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
