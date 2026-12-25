package com.preber.erpuser.auth.infra.password;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpuser.auth.exception.UserAuthErrorCode;
import com.preber.erpuser.auth.exception.UserAuthException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PasswordCheckLimiterTest {

    private final PasswordCheckLimiter limiter =
            new PasswordCheckLimiter(new PasswordCheckProperties(1, Duration.ofMillis(50)));

    @Test
    @DisplayName("자리가 없으면 정해진 시간만 기다린 뒤 비교하지 않고 LOGIN_BUSY, 자리가 나면 다시 처리한다")
    void rejectsWhenBusyAndRecovers() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        AtomicBoolean checked = new AtomicBoolean();
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> running = executor.submit(() -> limiter.run(() -> {
                started.countDown();
                awaitQuietly(finish);
            }));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            assertLoginBusy(() -> checked.set(true));
            assertThat(checked).isFalse();

            finish.countDown();
            running.get(5, TimeUnit.SECONDS);
            limiter.run(() -> checked.set(true));
            assertThat(checked).isTrue();
        }
    }

    @Test
    @DisplayName("비교가 예외로 끝나도 자리를 돌려준다")
    void releasesPermitOnFailure() {
        assertThatThrownBy(() -> limiter.run(() -> {
            throw new UserAuthException(UserAuthErrorCode.INVALID_CREDENTIALS);
        })).isInstanceOf(UserAuthException.class);

        AtomicBoolean checked = new AtomicBoolean();
        limiter.run(() -> checked.set(true));

        assertThat(checked).isTrue();
    }

    private void assertLoginBusy(Runnable passwordCheck) {
        assertThatThrownBy(() -> limiter.run(passwordCheck))
                .isInstanceOfSatisfying(UserAuthException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(UserAuthErrorCode.LOGIN_BUSY));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
