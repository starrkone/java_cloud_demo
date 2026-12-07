package com.example.searchservice.service;

import com.example.searchservice.client.ProductClient;
import com.example.searchservice.document.ProductDoc;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductSearchServiceCdcTest {

    private ElasticsearchOperations operations;
    private IndexOperations indexOperations;
    private ProductSearchService productSearchService;

    @BeforeEach
    void setUp() {
        operations = mock(ElasticsearchOperations.class);
        indexOperations = mock(IndexOperations.class);
        when(operations.indexOps(ProductDoc.class)).thenReturn(indexOperations);
        when(indexOperations.exists()).thenReturn(true);

        productSearchService = new ProductSearchService(operations, mock(ProductClient.class));
    }

    @Test
    void deleteFromCdcPropagatesElasticsearchFailure() {
        when(operations.delete("1", ProductDoc.class))
                .thenThrow(new IllegalStateException("Elasticsearch unavailable"));

        assertThrows(IllegalStateException.class,
                () -> productSearchService.deleteFromCdc(1L));
    }

    @Test
    void deleteFromCdcCallsElasticsearchDelete() {
        productSearchService.deleteFromCdc(1L);

        verify(operations).delete("1", ProductDoc.class);
    }
}
