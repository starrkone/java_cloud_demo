package com.example.productservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.productservice.entity.Product;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 商品表 CRUD。
 *
 * 扣减/回补库存必须手写 SQL，不能走 MyBatis-Plus 的 updateById：
 *   - 条件扣减 stock >= quantity 把「校验」和「扣减」合成一条原子 SQL，
 *     并发下不会出现「都通过了校验、都扣成负数」的超卖
 *   - 手写 SQL 不经过逻辑删除拦截器，所以要显式带上 deleted = 0
 */
@Mapper
public interface ProductMapper extends BaseMapper<Product> {

    @Update("UPDATE t_product SET stock = stock - #{quantity} "
            + "WHERE id = #{id} AND deleted = 0 AND status = 1 AND stock >= #{quantity}")
    int deductStock(@Param("id") Long id, @Param("quantity") Integer quantity);

    @Update("UPDATE t_product SET stock = stock + #{quantity} "
            + "WHERE id = #{id} AND deleted = 0")
    int restoreStock(@Param("id") Long id, @Param("quantity") Integer quantity);
}