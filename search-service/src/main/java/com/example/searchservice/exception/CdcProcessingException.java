package com.example.searchservice.exception;

/**
 * CDC 消息格式正确，但处理过程中出现可重试故障，例如 Elasticsearch 超时或暂时不可用。
 */
public class CdcProcessingException extends RuntimeException {

    public CdcProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
