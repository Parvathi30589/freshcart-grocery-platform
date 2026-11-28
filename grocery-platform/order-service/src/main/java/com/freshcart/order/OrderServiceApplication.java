package com.freshcart.order;

import com.freshcart.common.db.DatabaseBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableDiscoveryClient
@EnableFeignClients
@ComponentScan(basePackages = {"com.freshcart.order", "com.freshcart.common.security"})
public class OrderServiceApplication {
    public static void main(String[] args) {
        // PostgreSQL has no createDatabaseIfNotExist flag (MySQL-only), so create the DB ourselves.
        DatabaseBootstrap.ensureDatabase("freshcart_order");
        SpringApplication.run(OrderServiceApplication.class, args);
    }
}
