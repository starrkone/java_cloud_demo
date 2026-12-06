package com.example.searchservice.document;

import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

/**
 * 商品索引文档（ES 里的 product 索引）。
 *
 * createIndex = false 是刻意的：索引的创建/重建统一由 ProductSyncService 控制。
 * 若交给 Spring Data 在启动时自动建，ES 一旦没启动，search-service 连启动都会失败 ——
 * 而这个服务在设计上就是要「ES 挂了也能降级工作」。
 *
 * 字段类型选择说明：
 *   - name / subtitle 用 Text（会分词，可模糊匹配）
 *   - categoryName / brand / productNo 用 Keyword（精确过滤/聚合，不分词）
 *   - price 用 Double 而不是 BigDecimal：ES 没有 decimal 类型，价格精度要靠
 *     scaled_float 或者干脆存「分」的整数。这里只是检索展示，精确金额仍以 MySQL 为准。
 *
 * 注意：默认 standard 分词器对中文是按「单字」切的，搜「小米」会被拆成「小」「米」。
 * 所以查询里用 operator=AND 要求所有词都命中，避免噪音。生产环境应装 IK 分词插件。
 */
@Document(indexName = "product", createIndex = false)
public class ProductDoc {

    @Id
    private Long id;

    @Field(type = FieldType.Keyword)
    private String productNo;

    @Field(type = FieldType.Text)
    private String name;

    @Field(type = FieldType.Text)
    private String subtitle;

    @Field(type = FieldType.Long)
    private Long categoryId;

    @Field(type = FieldType.Keyword)
    private String categoryName;

    @Field(type = FieldType.Keyword)
    private String brand;

    @Field(type = FieldType.Double)
    private Double price;

    @Field(type = FieldType.Integer)
    private Integer stock;

    @Field(type = FieldType.Integer)
    private Integer status;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getProductNo() {
        return productNo;
    }

    public void setProductNo(String productNo) {
        this.productNo = productNo;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSubtitle() {
        return subtitle;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public Double getPrice() {
        return price;
    }

    public void setPrice(Double price) {
        this.price = price;
    }

    public Integer getStock() {
        return stock;
    }

    public void setStock(Integer stock) {
        this.stock = stock;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }
}