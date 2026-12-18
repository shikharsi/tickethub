package com.tickethub.booking;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Booking: holds, bookings, My Orders, outbox. CP service (reject over wrong). Postgres + Redis.
 *
 * WHY @SpringBootApplication: = @Configuration + @EnableAutoConfiguration + @ComponentScan.
 *   Component scan starts at THIS package (com.tickethub.booking) and goes down. Keep all code under it.
 * Port: 8082  (see application.yml)
 */
@SpringBootApplication
public class BookingApplication {
    public static void main(String[] args) {
        SpringApplication.run(BookingApplication.class, args);
    }
}
