package com.example.userservice.controller;

import com.example.userservice.entity.User;
import com.example.userservice.mapper.UserMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 用户服务对外接口。
 *
 * 返回值里特意带上 serverPort —— 这样从订单服务调过来时，
 * 能一眼看出是哪一台 user-service 实例响应的（验证负载均衡）。
 */
@RestController
@RequestMapping("/api/user")
public class UserController {

    private final UserMapper userMapper;

    @Value("${server.port}")
    private int serverPort;

    public UserController(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @GetMapping("/{id}")
    public Map<String, Object> getById(@PathVariable("id") Long id) {
        // 真正的数据来源：查 cloud_user.t_user
        User user = userMapper.selectById(id);

        Map<String, Object> result = new LinkedHashMap<>();
        if (user == null) {
            result.put("id", id);
            result.put("error", "用户不存在");
        } else {
            result.put("id", user.getId());
            result.put("name", user.getName());
            result.put("level", user.getLevel());
            result.put("age", user.getAge());
        }
        // 下面三个是运行时生成的可观测字段，不是数据库字段，必须保留
        result.put("threadName", Thread.currentThread().getName());
        result.put("servedBy", "user-service:" + serverPort);
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }
}