package com.itmzh.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "spring.ai.deepseek.api-key=test-only-not-a-real-key")
class BackendApplicationTests {

    @Test
    void contextLoads() {
    }

}
