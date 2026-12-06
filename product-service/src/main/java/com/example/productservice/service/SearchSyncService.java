// ============================================================================
// Phase 2「双写」实现 —— Phase 3 起停用，整体注释保留作参考与回滚依据。
//
// 停用原因：索引改由 CDC 维护（MySQL binlog → Debezium → Kafka → search-service）。
//   CDC 在数据库层捕获变更，事务一提交就产生事件，任何写路径（接口、定时任务、
//   手工 SQL、其他服务）都不会漏；而双写靠业务代码主动推送，漏推、进程崩溃、
//   忘记调用都会导致索引不一致。
//
// 如需回退：取消本文件与 SearchClient / SearchClientFallback / FeignTraceConfig 的注释，
//   并把 product-service 的 search.dual-write.enabled 置为 true。
// ============================================================================

//package com.example.productservice.service;
//
//import com.example.productservice.client.SearchClient;
//import com.example.productservice.entity.Product;
//
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.beans.factory.annotation.Value;
//import org.springframework.stereotype.Service;
//
//import java.util.LinkedHashMap;
//import java.util.Map;
//
///**
// * 双写编排：MySQL 写成功后，把变更推给 search-service 更新 ES 索引。
// *
// * 三个原则：
// *   1. 只做「尽力而为」—— 失败只告警，绝不抛出、绝不回滚已提交的 MySQL 写
// *   2. 一定在本地事务提交之后调用 —— 若在事务里调，事务回滚了但 ES 已经写了，脏数据更麻烦
// *   3. 吞异常要打足够的信息（商品 ID、操作类型），便于事后按全量同步修复
// */
//@Service
//public class SearchSyncService {
//
//    private static final Logger log = LoggerFactory.getLogger(SearchSyncService.class);
//
//    private final SearchClient searchClient;
//
//    /** 双写总开关：置 true 才推送索引 */
//    @Value("${search.dual-write.enabled:false}")
//    private boolean dualWriteEnabled;
//
//    public SearchSyncService(SearchClient searchClient) {
//        this.searchClient = searchClient;
//    }
//
//    public void index(Product product) {
//        if (!dualWriteEnabled) {
//            return;
//        }
//        try {
//            Map<String, Object> body = toDoc(product);
//            Map<String, Object> resp = searchClient.index(body);
//            if (resp != null && Boolean.TRUE.equals(resp.get("degraded"))) {
//                log.warn("双写未生效（search-service 已降级）productId={}，需全量同步修复", product.getId());
//            } else {
//                log.info("双写成功 productId={} name={}", product.getId(), product.getName());
//            }
//        } catch (Exception e) {
//            log.warn("双写异常 productId={} 原因={}，MySQL 已提交，ES 稍后由全量同步修复",
//                    product.getId(), e.toString());
//        }
//    }
//
//    public void delete(Long id) {
//        if (!dualWriteEnabled) {
//            return;
//        }
//        try {
//            Map<String, Object> resp = searchClient.delete(id);
//            if (resp != null && Boolean.TRUE.equals(resp.get("degraded"))) {
//                log.warn("双写删除未生效（search-service 已降级）productId={}，需全量同步修复", id);
//            } else {
//                log.info("双写删除成功 productId={}", id);
//            }
//        } catch (Exception e) {
//            log.warn("双写删除异常 productId={} 原因={}，MySQL 已提交，ES 稍后由全量同步修复",
//                    id, e.toString());
//        }
//    }
//
//    private Map<String, Object> toDoc(Product p) {
//        Map<String, Object> m = new LinkedHashMap<>();
//        m.put("id", p.getId());
//        m.put("productNo", p.getProductNo());
//        m.put("name", p.getName());
//        m.put("subtitle", p.getSubtitle());
//        m.put("categoryId", p.getCategoryId());
//        m.put("categoryName", p.getCategoryName());
//        m.put("brand", p.getBrand());
//        m.put("price", p.getPrice());
//        m.put("stock", p.getStock());
//        m.put("status", p.getStatus());
//        return m;
//    }
//}