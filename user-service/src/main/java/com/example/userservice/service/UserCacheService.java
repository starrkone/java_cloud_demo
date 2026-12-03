package com.example.userservice.service;

import com.example.userservice.entity.User;
import com.example.userservice.mapper.UserMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Cache-Aside（旁路缓存）实现。
 *
 * 读：先查 Redis，命中直接返回；未命中查库，然后把结果抄一份进 Redis。
 * 写：先更新数据库，再删除缓存（顺序不能反，反了会让旧值被回填成长期脏数据）。
 *
 * 缓存只是抄本，数据库才是原件 —— 所以缓存可以随时删、随时过期，数据不会丢。
 */
@Service
public class UserCacheService {

    private static final Logger log = LoggerFactory.getLogger(UserCacheService.class);

    private static final String KEY_PREFIX = "user:info:";

    /** 空值标记：查库为 null 时也缓存，但 TTL 很短，用于防缓存穿透 */
    private static final String NULL_MARKER = "__NULL__";

    /** 基础 TTL 30 分钟，再叠加 0~300 秒随机抖动，防止大量 key 同一时刻集体失效（缓存雪崩） */
    private static final Duration BASE_TTL = Duration.ofMinutes(30);
    private static final int TTL_JITTER_SECONDS = 300;

    /** 空值只缓存 60 秒：避免用户刚注册却被缓存成"不存在"太久 */
    private static final Duration NULL_TTL = Duration.ofSeconds(60);

    private final RedisTemplate<String, Object> redisTemplate;
    private final UserMapper userMapper;

    @Value("${server.port}")
    private int serverPort;

    public UserCacheService(RedisTemplate<String, Object> redisTemplate, UserMapper userMapper) {
        this.redisTemplate = redisTemplate;
        this.userMapper = userMapper;
    }

    /**
     * 读侧：Cache-Aside 的"翻抄本，没有就去档案室抄一份"。
     * 返回的 servedBy 会带来源标记，末尾 _redis 表示这份数据来自缓存。
     */
    public UserView getById(Long id) {
        String key = KEY_PREFIX + id;

        Object cached = redisTemplate.opsForValue().get(key);
        if (cached != null) {
            // 命中空值标记：说明之前查过、库里确实没有，直接返回，不再打数据库
            if (NULL_MARKER.equals(cached)) {
                log.info("缓存命中空值标记 id={}，直接返回不查库（防穿透生效）", id);
                return new UserView(notFoundFields(id), servedBy(true), true);
            }
            if (cached instanceof Map<?, ?> cachedMap) {
                log.info("缓存命中 id={}", id);
                Map<String, Object> fields = new LinkedHashMap<>();
                fields.put("id", cachedMap.get("id"));
                fields.put("name", cachedMap.get("name"));
                fields.put("level", cachedMap.get("level"));
                fields.put("age", cachedMap.get("age"));
                // servedBy 绝不从缓存里读：它标识的是"当前这台机器响应了本次请求"，
                // 一旦被缓存就冻结成当初写缓存的那台机器，多副本下会指认错误的实例
                return new UserView(fields, servedBy(true), true);
            }
        }

        log.info("缓存未命中 id={}，回源数据库", id);
        User user = userMapper.selectById(id);
        if (user == null) {
            // 穿透防护：不存在的数据也缓存一个短 TTL 标记
            redisTemplate.opsForValue().set(key, NULL_MARKER, NULL_TTL);
            log.info("用户不存在，缓存空值标记 id={} ttl={}s", id, NULL_TTL.toSeconds());
            return new UserView(notFoundFields(id), servedBy(false), false);
        }

        // 缓存里只放业务字段；servedBy / threadName / time 这类运行时字段一律不入缓存
        Map<String, Object> fields = toFields(user);
        Duration ttl = ttlWithJitter();
        redisTemplate.opsForValue().set(key, fields, ttl);
        log.info("回填缓存 id={} ttl={}s（含 0~{}s 抖动）", id, ttl.toSeconds(), TTL_JITTER_SECONDS);

        return new UserView(fields, servedBy(false), false);
    }

    /** 写侧：更库之后删缓存，绝不能反过来 */
    public void evict(Long id) {
        redisTemplate.delete(KEY_PREFIX + id);
        log.info("删除缓存 id={}，下次读取会重新回填最新值", id);
    }

    private Map<String, Object> toFields(User user) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", user.getId());
        fields.put("name", user.getName());
        fields.put("level", user.getLevel());
        fields.put("age", user.getAge());
        return fields;
    }

    private Map<String, Object> notFoundFields(Long id) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("id", id);
        fields.put("error", "用户不存在");
        return fields;
    }

    /**
     * 实例标识必须每次请求现算：端口取自本进程，_redis 后缀表示本次数据来自缓存。
     * 绝不能把它写进缓存，否则多副本时会谎报成写缓存的那台机器。
     */
    private String servedBy(boolean cacheHit) {
        return "user-service:" + serverPort + (cacheHit ? "_redis" : "");
    }

    private Duration ttlWithJitter() {
        return BASE_TTL.plusSeconds(ThreadLocalRandom.current().nextInt(TTL_JITTER_SECONDS + 1));
    }

    /**
     * 一次查询的结果：业务字段 + 数据来源标记 + 是否命中缓存。
     */
    public record UserView(Map<String, Object> fields, String servedBy, boolean cacheHit) {
    }
}