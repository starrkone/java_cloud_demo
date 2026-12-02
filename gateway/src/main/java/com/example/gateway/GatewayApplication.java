package com.example.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 网关：外部流量的唯一入口。
 *
 * 职责：浏览器/App 只认这个端口（9000），网关再按路径把请求转发给
 * Nacos 里注册的 order-service / user-service 实例（轮询）。
 */
@SpringBootApplication
@EnableDiscoveryClient
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}