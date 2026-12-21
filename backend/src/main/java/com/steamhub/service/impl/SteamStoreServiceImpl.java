package com.steamhub.service.impl;

import com.steamhub.client.SteamStoreClient;
import com.steamhub.entity.VO.StoreGameVO;
import com.steamhub.service.SteamStoreService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;

/**
 * Steam 商店信息缓存服务：把商店信息以 JSON 存入 Redis，供多实例共享。
 * 成功结果缓存 24 小时、失败结果缓存 10 分钟；Redis 读写异常一律降级，不影响详情页展示。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SteamStoreServiceImpl implements SteamStoreService {

    /** 缓存键前缀，后接 Steam AppID，键形如 steam:store:570 */
    private static final String KEY_PREFIX = "steam:store:";

    /** 拉取失败时写入的占位值：Redis 不能存 null，用占位值让失败结果也能在 TTL 内直接返回 */
    private static final String NULL_PLACEHOLDER = "__NULL__";

    /** 成功结果的缓存时长 */
    private static final Duration SUCCESS_TTL = Duration.ofHours(24);

    /** 失败结果的缓存时长，防止外网异常时被反复重试拖慢页面 */
    private static final Duration FAILURE_TTL = Duration.ofMinutes(10);

    /** 商店接口客户端 */
    private final SteamStoreClient steamStoreClient;

    /** Redis 字符串模板，键和值都按字符串读写 */
    private final StringRedisTemplate stringRedisTemplate;

    /** JSON 序列化器，复用 Spring Boot 自动配置的实例 */
    private final ObjectMapper objectMapper;

    /**
     * 读取商店信息，优先读 Redis 缓存，未命中时回源 Steam 并写回缓存。
     * 请求参数：appid —— Steam AppID，可空
     * 返回参数：商店信息；拿不到时返回 null（失败结果也会在缓存中保留 10 分钟）
     */
    @Override
    public StoreGameVO get(Integer appid) {
        if (appid == null || appid <= 0) {
            return null;
        }
        String key = KEY_PREFIX + appid;
        String cached = null;
        try {
            cached = stringRedisTemplate.opsForValue().get(key);
        } catch (RuntimeException e) {
            // Redis 不可用时按未命中处理，直接回源 Steam，保证详情页仍能展示
            log.warn("读取 Steam 商店缓存失败，回源 Steam：appid={}，{}", appid, e.getMessage());
        }
        if (NULL_PLACEHOLDER.equals(cached)) {
            return null;
        }
        if (cached != null && !cached.isBlank()) {
            try {
                StoreGameVO cachedData = objectMapper.readValue(cached, StoreGameVO.class);
                if (cachedData != null) {
                    return cachedData;
                }
            } catch (RuntimeException e) {
                // 缓存内容损坏或格式过旧时忽略旧值，回源后用新结果覆盖
                log.warn("解析 Steam 商店缓存失败，回源 Steam：appid={}，{}", appid, e.getMessage());
            }
        }

        StoreGameVO data = steamStoreClient.fetch(appid);
        try {
            String value = data == null ? NULL_PLACEHOLDER : objectMapper.writeValueAsString(data);
            Duration ttl = data == null ? FAILURE_TTL : SUCCESS_TTL;
            stringRedisTemplate.opsForValue().set(key, value, ttl);
        } catch (RuntimeException e) {
            // 写缓存失败不影响本次结果，下次请求按未命中重新回源
            log.warn("写入 Steam 商店缓存失败：appid={}，{}", appid, e.getMessage());
        }
        return data;
    }
}
