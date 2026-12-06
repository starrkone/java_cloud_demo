// ============================================================================
// Phase 2「双写」出站客户端 —— Phase 3 起停用，整体注释保留作参考。
//
// 双写是过渡方案，固有缺陷：写库成功但调 ES 失败、或中间进程崩溃，
// 两边就不一致，且没有共同事务可以强一致。Phase 3 改用 CDC 后，
// 本客户端不再需要，索引变更由 binlog 事件驱动。
// ============================================================================

//package com.example.productservice.client;
//
//import org.springframework.cloud.openfeign.FeignClient;
//import org.springframework.web.bind.annotation.DeleteMapping;
//import org.springframework.web.bind.annotation.PathVariable;
//import org.springframework.web.bind.annotation.PostMapping;
//import org.springframework.web.bind.annotation.RequestBody;
//
//import java.util.Map;
//
///**
// * 调用 search-service 的客户端，用于「双写」：MySQL 写完顺手把 ES 索引也更新掉。
// *
// * 本服务对双写失败的策略是：记日志告警，绝不回滚已经提交的 MySQL 写 ——
// * 权威数据永远以 MySQL 为准，ES 落后一点可以接受，商品写失败不可接受。
// */
//@FeignClient(name = "search-service", fallback = SearchClientFallback.class)
//public interface SearchClient {
//
//    @PostMapping("/api/search/index")
//    Map<String, Object> index(@RequestBody Map<String, Object> body);
//
//    @DeleteMapping("/api/search/{id}")
//    Map<String, Object> delete(@PathVariable("id") Long id);
//}