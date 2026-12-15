package com.preber.erpuser.auth.infra.password;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class TemporaryPasswordGeneratorTest {

    private final TemporaryPasswordGenerator generator = new TemporaryPasswordGenerator();

    @RepeatedTest(20)
    @DisplayName("영문 대문자,소문자,숫자를 각각 1자 이상 포함한 12자를 만든다")
    void generatesTwelveAlphanumericCharacters() {
        String password = generator.generate();

        assertThat(password)
                .hasSize(12)
                .matches("^[A-Za-z0-9]+$")
                .containsPattern("[A-Z]")
                .containsPattern("[a-z]")
                .containsPattern("[0-9]");
    }

    @Test
    @DisplayName("호출할 때마다 다른 값을 만든다")
    void generatesDifferentPasswords() {
        Set<String> passwords = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            passwords.add(generator.generate());
        }

        assertThat(passwords).hasSize(100);
    }
}
