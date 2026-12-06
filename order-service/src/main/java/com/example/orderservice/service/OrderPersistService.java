package com.example.orderservice.service;

import com.example.orderservice.dto.PricedItem;
import com.example.orderservice.entity.Order;
import com.example.orderservice.entity.OrderItem;
import com.example.orderservice.mapper.OrderItemMapper;
import com.example.orderservice.mapper.OrderMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * 订单落库服务：只负责本地事务内的写库，不做任何远程调用。
 *
 * 为什么单独拆一个类：@Transactional 靠代理生效，同类内部方法自调用（this.xxx()）
 * 不会经过代理，事务会静默失效。把「写库」独立成 Bean，由 OrderService 从外部调用，
 * 才能保证 t_order 与 t_order_item 在同一个事务里，要么都成功要么都失败。
 *
 * 另外，远程调用（Feign）绝不能放在事务里 —— 那会让数据库连接被网络等待长时间占住。
 */
@Service
public class OrderPersistService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;

    public OrderPersistService(OrderMapper orderMapper, OrderItemMapper orderItemMapper) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public Order save(Long userId, List<PricedItem> items, BigDecimal total) {
        Order order = new Order();
        order.setOrderNo("ORD" + System.currentTimeMillis());
        order.setUserId(userId);
        order.setAmount(total);
        order.setStatus(0);
        orderMapper.insert(order);

        for (PricedItem item : items) {
            OrderItem entity = new OrderItem();
            entity.setOrderId(order.getId());
            entity.setProductId(item.productId());
            entity.setProductName(item.productName());
            entity.setUnitPrice(item.unitPrice());
            entity.setQuantity(item.quantity());
            entity.setAmount(item.amount());
            orderItemMapper.insert(entity);
        }

        return orderMapper.selectById(order.getId());
    }
}