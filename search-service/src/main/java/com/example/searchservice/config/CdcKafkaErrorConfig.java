package com.example.searchservice.config;

import com.example.searchservice.exception.InvalidCdcEventException;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * CDC 消费异常处理：临时故障有限重试，最终进入 DLT；非法消息直接进入 DLT。
 *
 * <p>监听器成功返回后，容器才会提交 offset。若监听器抛出异常，错误处理器负责
 * 重试或恢复，不会把失败消息静默记为消费成功。</p>
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "cdc.enabled", havingValue = "true", matchIfMissing = true)
public class CdcKafkaErrorConfig {

    private static final Logger log = LoggerFactory.getLogger(CdcKafkaErrorConfig.class);

    private static final long RETRY_INTERVAL_MS = 2_000L;
    private static final long MAX_RETRIES = 5L;

    @Bean
    @ConditionalOnMissingBean(CommonErrorHandler.class)
    public CommonErrorHandler cdcCommonErrorHandler(
            KafkaTemplate<?, ?> kafkaTemplate,
            @Value("${cdc.dlt-topic}") String dltTopic) {

        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) -> new TopicPartition(dltTopic, -1));

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(
                recoverer,
                new FixedBackOff(RETRY_INTERVAL_MS, MAX_RETRIES));

        // 格式错误、缺少主键等消息重试也不会成功，直接进入 DLT。
        errorHandler.addNotRetryableExceptions(InvalidCdcEventException.class);

        errorHandler.setRetryListeners((record, exception, attempt) ->
                log.warn("CDC 消费失败，准备重试 topic={} partition={} offset={} attempt={} reason={}",
                        record.topic(),
                        record.partition(),
                        record.offset(),
                        attempt,
                        exception.toString()));

        log.info("CDC Kafka 错误处理已启用：间隔 {}ms，最多重试 {} 次，DLT={}",
                RETRY_INTERVAL_MS, MAX_RETRIES, dltTopic);
        return errorHandler;
    }
}
