package com.urbanpulse.context;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// No local users: the only caller is the monolith, with a signed token (ADR-17, #127).
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ContextServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ContextServiceApplication.class, args);
    }
}
