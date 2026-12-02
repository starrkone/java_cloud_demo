# cloud-demo — Spring Cloud 最小可跑 Demo（Nacos + OpenFeign）

两个服务 + 一个注册中心，验证 Spring Cloud 最核心的三件事：**服务注册发现**、**声明式远程调用**、**客户端负载均衡**。

## 版本

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 21 | |
| Spring Boot | 3.2.5 | |
| Spring Cloud | 2023.0.3 (Leyton) | 对应 Boot 3.2.x / 3.3.x |
| Spring Cloud Alibaba | 2023.0.3.2 | 提供 Nacos 集成 |
| Nacos Server | 2.4.3 | Docker 镜像，有 arm64 版本 |

> ⚠️ 版本必须成套：Boot 3.2.5 → Cloud 2023.0.x；Cloud 4.x 或 Cloud 2024.0.x 都会启动报错。

## 架构

```
                    ┌──────────────────────────┐
                    │      Nacos :8848         │  注册中心（通讯录）
                    │  user-service / order-service 都登记在这
                    └───────┬──────────┬───────┘
                            │ 注册      │ 查询实例列表
                    ┌───────▼──────┐   │
  浏览器 ──────────▶│ order-service│───┘
  :8081             │   :8081      │
                    │  @FeignClient│
                    └───────┬──────┘
                            │ 负载均衡选一台，发 HTTP
                ┌───────────▼───────────┐
                │  user-service 集群    │
                │  :8082  /  :8083      │
                └───────────────────────┘
```

## 目录

```
cloud-demo/
├── docker-compose.yml                          # Nacos 单机
├── user-service/                               # 服务提供者 :8082
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/userservice/
│       │   ├── UserServiceApplication.java     # @EnableDiscoveryClient
│       │   └── controller/UserController.java  # /api/user/{id}
│       └── resources/application.yml           # 服务名 + Nacos 地址
└── order-service/                              # 服务消费者 :8081
    ├── pom.xml
    └── src/main/
        ├── java/com/example/orderservice/
        │   ├── OrderServiceApplication.java     # @EnableFeignClients
        │   ├── client/UserClient.java           # @FeignClient，无实现类
        │   └── controller/OrderController.java  # /api/order/{userId} 等
        └── resources/application.yml
```

## 启动（三步）

**1. 起 Nacos**

```bash
cd /Users/starrk/work/java/cloud-demo
docker compose up -d
# 控制台：http://localhost:8848/nacos  默认账号密码 nacos / nacos
```

**2. 起 user-service（服务提供者）**

```bash
cd user-service
mvn spring-boot:run
# 日志出现：nacos registry, DEFAULT_GROUP user-service 192.168.x.x:8082 register finished
```

**3. 起 order-service（服务消费者）**

```bash
cd order-service
mvn spring-boot:run
```

**（可选）再起一台 user-service，验证负载均衡**

```bash
cd user-service
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8083
```

## 验证接口

| 接口 | 作用 | 实测结果 |
|---|---|---|
| `GET :8081/api/order/1` | 下单：跨服务调 user-service | 返回订单 + 用户信息，`servedBy` 显示是哪台实例响应 |
| `GET :8081/api/order/proxy-info` | 看 Feign 客户端真实类型 | `jdk.proxy2.$Proxy88`，`isProxy: true` |
| `GET :8081/api/order/instances` | 从注册中心查实例列表 | 返回 2 个实例（8082/8083） |

实测输出：

```json
// 1) 跨服务调用
{
  "orderId": "ORD1795930154370",
  "user": { "id": 1, "name": "用户1", "level": "普通", "servedBy": "user-service:8082" },
  "amount": 99.0
}

// 2) Feign 就是个动态代理
{"beanClass":"jdk.proxy2.$Proxy88","isProxy":true,
 "interfaces":"[interface com.example.orderservice.client.UserClient]",
 "invocationHandler":"feign.ReflectiveFeign$FeignInvocationHandler"}

// 3) 连续 8 次调用的 servedBy（轮询）
8082 → 8083 → 8082 → 8083 → 8082 → 8083 → 8082 → 8083
```

## 三个关键点

### 1. 注册：只写服务名，不写 IP

```yaml
spring:
  application:
    name: user-service      # 这个名字就是别处调用的依据
  cloud:
    nacos:
      discovery:
        server-addr: 127.0.0.1:8848
```

启动日志里的 `nacos registry, DEFAULT_GROUP user-service 192.168.31.161:8082 register finished` 就是注册成功的证据。

### 2. 调用：Feign 接口没有实现类

```java
@FeignClient(name = "user-service")
public interface UserClient {
    @GetMapping("/api/user/{id}")
    Map<String, Object> getById(@PathVariable("id") Long id);
}
```

运行时这个接口被 JDK 动态代理实现，代理内部：**查 Nacos 拿实例列表 → LoadBalancer 选一台 → 发 HTTP → JSON 反序列化**。
这就是上次聊的「动态代理」，和 AOP、MyBatis Mapper 是同一套机制。

### 3. 负载均衡：默认轮询

`spring-cloud-starter-loadbalancer` 提供 `RoundRobinLoadBalancer`，无需配置。

## 踩坑记录

1. **Nacos 2.x 必须映射 9848 端口**，只开 8848 会注册失败（客户端走 gRPC 9848）。
2. **实例列表有 35 秒缓存**：新起一台实例后，调用方不会立刻感知，等 `spring.cloud.loadbalancer.cache.ttl`（默认 35s）过期才生效。实测就是等 40 秒后才开始轮询。
3. **必须显式引入 `spring-cloud-starter-loadbalancer`**，否则 Feign 报 `No Feign Client for loadBalancing defined`（Ribbon 移除后的经典报错）。
4. **Nacos 镜像在 Apple Silicon 上**：`v2.3.2` 没有 arm64 manifest，要用 `v2.4.3` 及以上，或 `--platform linux/amd64` 走模拟。
5. **本地关鉴权**：`NACOS_AUTH_ENABLE=false`，否则要配 token 才能注册。

## 停止

```bash
# 停 Java 服务：各自终端 Ctrl+C
docker compose down          # 停 Nacos
```
