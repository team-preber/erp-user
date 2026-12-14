package com.preber.erpuser;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

// 테스트 코드 수행시 테스트용 애플리케이션 yml을 사용해 진행
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ErpUserApplicationTests {

    @Test
    void contextLoads() {
    }

}
