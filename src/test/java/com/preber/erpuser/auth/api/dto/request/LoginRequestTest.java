package com.preber.erpuser.auth.api.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpuser.auth.domain.LoginAffiliation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LoginRequestTest {

    @Test
    @DisplayName("사번 앞뒤 공백은 지우고, toString에는 비밀번호를 남기지 않는다")
    void stripsEmployeeNumberAndMasksPassword() {
        LoginRequest request = new LoginRequest("  BR001 ", "Password1!", LoginAffiliation.BRANCH);

        assertThat(request.employeeNumber()).isEqualTo("BR001");
        assertThat(request.toString()).doesNotContain("Password1!");
    }
}
