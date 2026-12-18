package com.tickethub.user;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * User/Profile: profile, bookmarks. Mongo.
 *
 * WHY @SpringBootApplication: = @Configuration + @EnableAutoConfiguration + @ComponentScan.
 *   Component scan starts at THIS package (com.tickethub.user) and goes down. Keep all code under it.
 * Port: 8084  (see application.yml)
 */
@SpringBootApplication
public class UserApplication {
    public static void main(String[] args) {
        SpringApplication.run(UserApplication.class, args);
    }
}
