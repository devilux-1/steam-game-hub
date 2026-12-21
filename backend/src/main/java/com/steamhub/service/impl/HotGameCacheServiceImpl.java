package com.steamhub.service.impl;

import com.steamhub.common.PageResult;
import com.steamhub.entity.VO.GameVO;
import com.steamhub.service.HotGameCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 热门游戏列表的 Redis 缓存实现：值为分页结果 JSON，键带 2 分钟过期时间。
 * Redis 读写异常一律降级为未命中，保证缓存故障不影响列表查询。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HotGameCacheServiceImpl implements HotGameCacheService {

    /** 缓存键前缀，后接每页条数，键形如 hot:games:1:24 */
    private static final String KEY_PREFIX = "hot:games:1:";

    /** 缓存有效期：2 分钟；后台写操作会主动删除缓存，TTL 只是兜底 */
    private static final Duration TTL = Duration.ofMinutes(2);

    /** 单次 SCAN 的提示条数，避免一次遍历过多键长时间占用 Redis */
    private static final long SCAN_COUNT = 200L;

    /** Redis 字符串模板，键和值都按字符串读写 */
    private final StringRedisTemplate stringRedisTemplate;

    /** JSON 序列化器，复用 Spring Boot 自动配置的实例，与接口返回格式一致 */
    private final ObjectMapper objectMapper;

    /**
     * 按每页条数读取缓存的热门列表。
     *
     * @param size 每页条数，正整数
     * @return 缓存的分页结果；未命中、数据损坏或 Redis 不可用时返回 null
     */
    @Override
    public PageResult<GameVO> get(int size) {
        try {
            String json = stringRedisTemplate.opsForValue().get(key(size));
            if (json == null || json.isBlank()) {
                return null;
            }
            return objectMapper.readValue(json, new TypeReference<PageResult<GameVO>>() {
            });
        } catch (Exception e) {
            // Redis 故障或缓存内容损坏都按未命中处理，由调用方回源 MySQL 并覆盖旧值
            log.warn("读取热门列表缓存失败，回退数据库：{}", e.getMessage());
            return null;
        }
    }

    /**
     * 写入热门列表缓存并设置 2 分钟过期时间。
     *
     * @param size   每页条数，正整数
     * @param result 分页结果，非空
     */
    @Override
    public void put(int size, PageResult<GameVO> result) {
        try {
            stringRedisTemplate.opsForValue().set(key(size), objectMapper.writeValueAsString(result), TTL);
        } catch (Exception e) {
            // 写缓存失败不影响本次查询结果，下次请求重新回源即可
            log.warn("写入热门列表缓存失败：{}", e.getMessage());
        }
    }

    /**
     * 用 SCAN 找出并删除全部热门列表缓存键；删除失败时等待 TTL 自动过期。
     */
    @Override
    public void clearAll() {
        try {
            List<String> keys = new ArrayList<>();
            ScanOptions options = ScanOptions.scanOptions().match(KEY_PREFIX + "*").count(SCAN_COUNT).build();
            try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
                cursor.forEachRemaining(keys::add);
            }
            if (!keys.isEmpty()) {
                stringRedisTemplate.delete(keys);
            }
        } catch (Exception e) {
            // 清理失败时旧缓存最多再保留一个 TTL，随后自然过期
            log.warn("清理热门列表缓存失败：{}", e.getMessage());
        }
    }

    /**
     * 生成某页大小的缓存键。
     *
     * @param size 每页条数，正整数
     * @return 形如 hot:games:1:24 的缓存键
     */
    private String key(int size) {
        return KEY_PREFIX + size;
    }
}