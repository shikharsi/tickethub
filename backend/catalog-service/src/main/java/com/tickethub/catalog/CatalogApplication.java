package com.tickethub.catalog;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Catalog: movies, theatres, screens, shows, layouts. AP service (serve stale over failing). Postgres + Mongo.
 *
 * WHY @SpringBootApplication: = @Configuration + @EnableAutoConfiguration + @ComponentScan.
 *   Component scan starts at THIS package (com.tickethub.catalog) and goes down. Keep all code under it.
 * Port: 8081  (see application.yml)
 */
@SpringBootApplication
public class CatalogApplication {
    public static void main(String[] args) {
        SpringApplication.run(CatalogApplication.class, args);
    }
}
