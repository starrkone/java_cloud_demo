package com.example.searchservice.config;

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
 * 直连服务 —— http://localhost:8084/swagger-ui/index.html
 * 经网关 —— http://localhost:9000/swagger-ui/index.html（右上角下拉框切换到"检索服务"）
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI searchServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("检索服务 API")
                        .description("商品检索的读侧。数据来自 Elasticsearch；ES 不可用时自动降级回 MySQL，"
                                + "返回体会标明 source 与 degraded，便于观察降级是否生效。")
                        .version("v0.6.0"))
                .servers(List.of(new Server()
                        .url("/")
                        .description("相对当前页面地址：经网关打开文档走 9000，直连服务打开文档走 8084")));
    }
}