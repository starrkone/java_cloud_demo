package com.example.userservice.config;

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
 * 直连服务 —— http://localhost:8082/swagger-ui/index.html
 * 经网关 —— http://localhost:9000/swagger-ui/index.html（右上角下拉框切换到"用户服务"）
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI userServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("用户服务 API")
                        .description("用户查询与更新接口。读接口走 Redis 旁路缓存（Cache-Aside），"
                                + "写接口先更新数据库再删除缓存。")
                        .version("v0.2.0"))
                .servers(List.of(new Server()
                        .url("/")
                        .description("相对当前页面地址：经网关打开文档走 9000，直连服务打开文档走 8082")));
    }
}
