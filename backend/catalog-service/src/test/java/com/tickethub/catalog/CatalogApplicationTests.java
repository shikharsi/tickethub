package com.tickethub.catalog;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Smoke test: the Spring context must start. If a bean is missing or circular, this fails first. */
@SpringBootTest
class CatalogApplicationTests {
    @Test
    void contextLoads() {
    }
}
