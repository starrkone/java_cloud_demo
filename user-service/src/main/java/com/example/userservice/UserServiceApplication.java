package com.example.userservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 服务提供者（user-service）。
 * 启动后会把自己注册到 Nacos，服务名就是 spring.application.name。
 */
@SpringBootApplication
@EnableDiscoveryClient   // 开启服务注册发现（新版可省略，写上更明确）
public class UserServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserServiceApplication.class, args);
    }
}
