package com.tickethub.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * API Gateway - the ONLY public entry point (behind the load balancer).
 *
 * PATTERN: API Gateway / Edge service. Cross-cutting concerns live here once, not in every service:
 *   JWT validation, rate limiting (Redis token bucket), routing, circuit breaker, CORS.
 * WHY reactive: a gateway mostly waits on network I/O; non-blocking Netty handles many connections per thread.
 * Port: 8080
 */
@SpringBootApplication
public class GatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
