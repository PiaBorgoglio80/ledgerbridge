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
@OpenAPIDefinition(info = @Info(title = "LedgerBridge Digital Banking API", version = "0.1", description = "Simulated money and fictional identities only. Use the guided demo to obtain temporary role-scoped credentials."))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class LedgerBridgeApplication {
    public static void main(String[] args) { SpringApplication.run(LedgerBridgeApplication.class, args); }
}
