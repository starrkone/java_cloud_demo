package com.example.userservice.controller;

import com.example.userservice.entity.User;
import com.example.userservice.mapper.UserMapper;
import com.example.userservice.service.UserCacheService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 用户服务对外接口。
 *
 * 读接口走 Cache-Aside：先查 Redis，未命中再查库并回填。
 * 写接口先更库、再删缓存，保证缓存不会长期停留在旧值。
 *
 * 返回值里的 servedBy 特意带上实例端口 —— 多副本时能看出是哪台机器响应的；
 * 若 servedBy 末尾出现 _redis，说明这次数据直接来自缓存，没有打到数据库。
 */
@RestController
@RequestMapping("/api/user")
public class UserController {

    private final UserMapper userMapper;
    private final UserCacheService userCacheService;

    @Value("${server.port}")
    private int serverPort;

    public UserController(UserMapper userMapper, UserCacheService userCacheService) {
        this.userMapper = userMapper;
        this.userCacheService = userCacheService;
    }

    /**
     * 查用户：cacheHit=false 表示走了数据库，true 表示命中缓存。
     */
    @GetMapping("/{id}")
    public Map<String, Object> getById(@PathVariable("id") Long id) {
        UserCacheService.UserView view = userCacheService.getById(id);

        Map<String, Object> result = new LinkedHashMap<>(view.fields());
        result.put("threadName", Thread.currentThread().getName());
        result.put("servedBy", view.servedBy());
        result.put("cacheHit", view.cacheHit());
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }

    /**
     * 改用户：先更库，再删缓存。删完缓存后下一次读会重新回填最新值。
     * 请求体只需给要改的字段，如 {"name":"张三","level":"VIP"}。
     */
    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable("id") Long id, @RequestBody User body) {
        User user = userMapper.selectById(id);

        Map<String, Object> result = new LinkedHashMap<>();
        if (user == null) {
            result.put("id", id);
            result.put("error", "用户不存在，更新失败");
            result.put("threadName", Thread.currentThread().getName());
            result.put("servedBy", "user-service:" + serverPort);
            result.put("time", LocalTime.now().withNano(0).toString());
            return result;
        }

        if (body.getName() != null) {
            user.setName(body.getName());
        }
        if (body.getLevel() != null) {
            user.setLevel(body.getLevel());
        }
        if (body.getAge() != null) {
            user.setAge(body.getAge());
        }

        // 第一步：先改原件
        userMapper.updateById(user);
        // 第二步：再撕抄本。顺序反了会让旧值被回填进缓存，形成长期脏数据
        userCacheService.evict(id);

        result.put("id", user.getId());
        result.put("name", user.getName());
        result.put("level", user.getLevel());
        result.put("age", user.getAge());
        result.put("cacheEvicted", true);
        result.put("threadName", Thread.currentThread().getName());
        result.put("servedBy", "user-service:" + serverPort);
        result.put("time", LocalTime.now().withNano(0).toString());
        return result;
    }
}
