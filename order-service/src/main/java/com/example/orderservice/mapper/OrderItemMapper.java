package com.example.orderservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.orderservice.entity.OrderItem;

import org.apache.ibatis.annotations.Mapper;

/**
 * 订单明细表 CRUD，继承 BaseMapper 即可。
 */
@Mapper
public interface OrderItemMapper extends BaseMapper<OrderItem> {
}