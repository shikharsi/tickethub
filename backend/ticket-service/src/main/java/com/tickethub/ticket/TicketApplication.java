package com.tickethub.ticket;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Ticket + Notification: PDF/QR to S3, email/SMS. Kafka consumer.
 *
 * WHY @SpringBootApplication: = @Configuration + @EnableAutoConfiguration + @ComponentScan.
 *   Component scan starts at THIS package (com.tickethub.ticket) and goes down. Keep all code under it.
 * Port: 8085  (see application.yml)
 */
@SpringBootApplication
public class TicketApplication {
    public static void main(String[] args) {
        SpringApplication.run(TicketApplication.class, args);
    }
}
