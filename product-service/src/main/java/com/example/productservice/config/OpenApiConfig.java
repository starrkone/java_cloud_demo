package com.example.productservice.config;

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
 * 直连服务 —— http://localhost:8083/swagger-ui/index.html
 * 经网关 —— http://localhost:9000/swagger-ui/index.html（右上角下拉框切换到"商品服务"）
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI productServiceOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("商品服务 API")
                        .description("商品维护与库存操作。MySQL 是商品权威数据源，"
                                + "Elasticsearch 只是它的只读副本，交易链路必须读这里。")
                        .version("v0.5.0"))
                .servers(List.of(new Server()
                        .url("/")
                        .description("相对当前页面地址：经网关打开文档走 9000，直连服务打开文档走 8083")));
    }
}