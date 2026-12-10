package com.revisia.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Point d'entrée unique du frontend (http://localhost:8080). Les routes et le CORS sont définis
 * dans config-service (config-repo/gateway-service.yml) ; "lb://" = adresse résolue par Eureka.
 */
@SpringBootApplication
public class GatewayServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayServiceApplication.class, args);
    }
}
