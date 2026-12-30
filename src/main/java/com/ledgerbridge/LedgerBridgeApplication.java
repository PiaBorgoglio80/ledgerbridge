package com.ledgerbridge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;

@SpringBootApplication
@EnableScheduling
@OpenAPIDefinition(info = @Info(title = "LedgerBridge Digital Banking API", version = "1.0.0", description = "Simulated money and fictional identities only. Use the guided demo to obtain temporary role-scoped credentials."))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class LedgerBridgeApplication {
    public static void main(String[] args) {
        // A short-lived process owns schema migrations; API runtime credentials never need DDL.
        if (args.length == 1 && args[0].equals("--migrate-only")) {
            org.flywaydb.core.Flyway.configure()
                .dataSource(required("DATABASE_URL"), required("DATABASE_USER"), required("DATABASE_PASSWORD"))
                .locations("classpath:db/migration").load().migrate();
            return;
        }
        SpringApplication.run(LedgerBridgeApplication.class, args);
    }
    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value;
    }
}
