package com.tickethub.payment;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Smoke test: the Spring context must start. If a bean is missing or circular, this fails first. */
@SpringBootTest
class PaymentApplicationTests {
    @Test
    void contextLoads() {
    }
}
