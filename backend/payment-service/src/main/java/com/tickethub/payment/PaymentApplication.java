package com.tickethub.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Payment: idempotent payments, webhooks, refunds. Postgres.
 *
 * WHY @SpringBootApplication: = @Configuration + @EnableAutoConfiguration + @ComponentScan.
 *   Component scan starts at THIS package (com.tickethub.payment) and goes down. Keep all code under it.
 * Port: 8083  (see application.yml)
 */
@SpringBootApplication
public class PaymentApplication {
    public static void main(String[] args) {
        SpringApplication.run(PaymentApplication.class, args);
    }
}
