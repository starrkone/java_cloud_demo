package com.example.searchservice.listener;

import com.example.searchservice.exception.CdcProcessingException;
import com.example.searchservice.exception.InvalidCdcEventException;
import com.example.searchservice.service.ProductSearchService;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class ProductCdcListenerTest {

    private ProductSearchService productSearchService;
    private ProductCdcListener listener;

    @BeforeEach
    void setUp() {
        productSearchService = mock(ProductSearchService.class);
        listener = new ProductCdcListener(new ObjectMapper(), productSearchService);
    }

    @Test
    void validUpsertWritesElasticsearchIndex() {
        listener.onMessage(record("""
                {
                  "id": 1,
                  "product_no": "P1",
                  "name": "小米14",
                  "status": 1,
                  "deleted": 0
                }
                """));

        verify(productSearchService).indexFromCdc(anyMap());
    }

    @Test
    void logicalDeleteRemovesElasticsearchDocument() {
        listener.onMessage(record("""
                {
                  "id": 1,
                  "product_no": "P1",
                  "name": "小米14",
                  "status": 1,
                  "deleted": 1
                }
                """));

        verify(productSearchService).deleteFromCdc(1L);
    }

    @Test
    void malformedJsonIsInvalidAndNotRetried() {
        InvalidCdcEventException exception = assertThrows(
                InvalidCdcEventException.class,
                () -> listener.onMessage(record("{not-json")));

        assertInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class,
                exception.getCause());
    }

    @Test
    void missingIdIsInvalidAndNotRetried() {
        InvalidCdcEventException exception = assertThrows(
                InvalidCdcEventException.class,
                () -> listener.onMessage(record("""
                        {
                          "product_no": "P1",
                          "name": "小米14"
                        }
                        """)));

        assertTrue(exception.getMessage().contains("主键"));
    }

    @Test
    void elasticsearchFailureIsWrappedAsRetryableException() {
        doThrow(new IllegalStateException("Elasticsearch unavailable"))
                .when(productSearchService)
                .indexFromCdc(anyMap());

        CdcProcessingException exception = assertThrows(
                CdcProcessingException.class,
                () -> listener.onMessage(record("""
                        {
                          "id": 1,
                          "product_no": "P1",
                          "name": "小米14",
                          "status": 1,
                          "deleted": 0
                        }
                        """)));

        assertInstanceOf(IllegalStateException.class, exception.getCause());
    }

    private ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("clouddb.cloud_product.t_product", 0, 1L, "1", value);
    }
}
