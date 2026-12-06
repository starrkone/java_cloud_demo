package com.example.searchservice.listener;

import com.example.searchservice.service.ProductSearchService;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * CDC 消费端：订阅 Debezium 从 MySQL binlog 解析出来的商品变更事件，把变更落到 ES 索引。
 *
 * 相比 Phase 2 的「双写」，这条链路的本质区别是数据源变了：
 *   双写：业务代码在事务提交后主动推索引 —— 漏推、进程崩溃、忘记调用都会导致索引不一致
 *   CDC ：数据库自己把已提交的事务写进 binlog，Debezium 再翻译成事件 —— 业务代码零感知，
 *         只要事务提交成功就一定有事件，索引不可能「漏一条」
 *
 * 事件有两种形态，这里都兼容：
 *   1. 原始信封 {before, after, op} —— op: c=新增 u=更新 d=删除 r=快照读
 *   2. connector 配了 ExtractNewRecordState 后拍平的「纯行」—— 删除靠 __deleted=true 标记
 */
@Component
@ConditionalOnProperty(name = "cdc.enabled", havingValue = "true", matchIfMissing = true)
public class ProductCdcListener {

    private static final Logger log = LoggerFactory.getLogger(ProductCdcListener.class);

    private static final TypeReference<Map<String, Object>> ROW_TYPE = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;
    private final ProductSearchService productSearchService;

    public ProductCdcListener(ObjectMapper objectMapper, ProductSearchService productSearchService) {
        this.objectMapper = objectMapper;
        this.productSearchService = productSearchService;
    }

    @KafkaListener(topics = "${cdc.topic}")
    public void onMessage(ConsumerRecord<String, String> record) {
        String message = record.value();
        if (message == null || message.isBlank()) {
            // tombstone（key 对应的空值消息），ExtractNewRecordState 已配 drop.tombstones，
            // 正常不会出现，兜底忽略
            return;
        }

        try {
            JsonNode root = objectMapper.readTree(message);
            JsonNode payload = root.path("payload").isObject() ? root.get("payload") : root;

            JsonNode after = payload.get("after");
            JsonNode before = payload.get("before");
            JsonNode row;
            boolean deleted;

            if (after != null || before != null || payload.has("op")) {
                String op = payload.path("op").asText("");
                deleted = "d".equals(op) || after == null || after.isNull() || markedDeleted(after);
                row = deleted ? before : after;
            } else {
                deleted = markedDeleted(payload);
                row = payload;
            }

            if (row == null || row.isNull()) {
                log.warn("CDC 事件缺少行数据，跳过 partition={} offset={}", record.partition(), record.offset());
                return;
            }

            JsonNode idNode = row.get("id");
            if (idNode == null || idNode.isNull()) {
                log.warn("CDC 事件缺少主键 id，跳过 partition={} offset={}", record.partition(), record.offset());
                return;
            }
            Long id = idNode.asLong();

            if (deleted) {
                productSearchService.deleteFromCdc(id);
            } else {
                Map<String, Object> rowMap = objectMapper.convertValue(row, ROW_TYPE);
                productSearchService.indexFromCdc(rowMap);
            }

            log.info("CDC 事件处理完成 op={} id={} partition={} offset={}",
                    deleted ? "delete" : "upsert", id, record.partition(), record.offset());
        } catch (Exception e) {
            // 不抛出：抛出会触发容器反复重投，索引写入又失败只会阻塞整个分区。
            // 索引是「可以重建」的派生数据，记错后由全量同步兜底修复即可。
            log.error("CDC 事件处理失败 partition={} offset={} 原因={} 原文={}",
                    record.partition(), record.offset(), e.toString(), message);
        }
    }

    /**
     * 判断这行是否代表「已删除」。
     *   - 逻辑删除：商品表用 deleted=1 标记，binlog 里是一条 UPDATE，必须当成删除处理
     *   - 物理删除：ExtractNewRecordState 会在拍平后的行上打 __deleted=true
     */
    private boolean markedDeleted(JsonNode row) {
        if (row == null || row.isNull()) {
            return true;
        }
        JsonNode flag = row.get("__deleted");
        if (flag != null && "true".equalsIgnoreCase(flag.asText())) {
            return true;
        }
        JsonNode deleted = row.get("deleted");
        return deleted != null && !deleted.isNull() && deleted.asInt(0) == 1;
    }
}