package com.example.searchservice.exception;

/**
 * CDC 消息本身不可恢复，例如 JSON 非法、缺少业务主键或无法转换成商品行。
 *
 * <p>这类消息不应反复重试，Kafka 错误处理器会直接把它投递到 DLT。</p>
 */
public class InvalidCdcEventException extends RuntimeException {

    public InvalidCdcEventException(String message) {
        super(message);
    }

    public InvalidCdcEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
