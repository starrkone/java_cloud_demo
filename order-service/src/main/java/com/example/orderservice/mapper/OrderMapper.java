package com.example.orderservice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.orderservice.entity.Order;

import org.apache.ibatis.annotations.Mapper;

/**
 * 继承 BaseMapper 即可获得单表 CRUD，无需手写 XML。
 * 复杂查询再在 resources/mapper/OrderMapper.xml 里补充。
 */
@Mapper
public interface OrderMapper extends BaseMapper<Order> {
}