package com.freshcart.inventory;

import com.freshcart.common.db.DatabaseBootstrap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@EnableDiscoveryClient
@ComponentScan(basePackages = {"com.freshcart.inventory", "com.freshcart.common.security"})
public class InventoryServiceApplication {
    public static void main(String[] args) {
        // PostgreSQL has no createDatabaseIfNotExist flag (MySQL-only), so create the DB ourselves.
        DatabaseBootstrap.ensureDatabase("freshcart_inventory");
        SpringApplication.run(InventoryServiceApplication.class, args);
    }
}
