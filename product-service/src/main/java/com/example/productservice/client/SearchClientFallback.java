// ============================================================================
// Phase 2「双写」兜底实现 —— Phase 3 起停用，整体注释保留作参考。
// ============================================================================

//package com.example.productservice.client;
//
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.stereotype.Component;
//
//import java.util.LinkedHashMap;
//import java.util.Map;
//
///**
// * SearchClient 的兜底实现。
// *
// * search-service 不可用（宕机 / 熔断）时，双写直接失败。
// * 这里只记告警并返回 degraded，不影响商品写主流程 ——
// * 索引落后可以靠全量同步（POST /api/search/sync）修回来，商品写不进去才是真事故。
// */
//@Component
//public class SearchClientFallback implements SearchClient {
//
//    private static final Logger log = LoggerFactory.getLogger(SearchClientFallback.class);
//
//    @Override
//    public Map<String, Object> index(Map<String, Object> body) {
//        log.warn("双写失败：search-service 不可用，索引可能落后 id={}，请稍后调用 /api/search/sync 修复",
//                body == null ? null : body.get("id"));
//        Map<String, Object> fallback = new LinkedHashMap<>();
//        fallback.put("indexed", false);
//        fallback.put("degraded", true);
//        return fallback;
//    }
//
//    @Override
//    public Map<String, Object> delete(Long id) {
//        log.warn("双写删除失败：search-service 不可用，索引里可能残留 id={}", id);
//        Map<String, Object> fallback = new LinkedHashMap<>();
//        fallback.put("deleted", false);
//        fallback.put("degraded", true);
//        return fallback;
//    }
//}