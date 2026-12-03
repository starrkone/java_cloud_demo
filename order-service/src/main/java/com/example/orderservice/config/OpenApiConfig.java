package com.example.orderservice.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * API 文档元信息。
 *
 * 文档地址：
 * 直连服务 —— http://localhost:8081/swagger-ui/index.html
 * 经网关 —— http://localhost:9000/swagger-ui/index.html（右上角下拉框切换到"订单服务"）
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI orderServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("订单服务 API")
                        .description("下单接口。用户信息通过 OpenFeign 调用 user-service 获取，"
                                + "本地只保存 user_id 逻辑外键，不做跨库关联查询。")
                        .version("v0.2.0"))
                .servers(List.of(new Server()
                        .url("/")
                        .description("相对当前页面地址：经网关打开文档走 9000，直连服务打开文档走 8081")));
    }
}
