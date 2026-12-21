package com.steamhub.service.impl;

import com.steamhub.client.SteamStoreClient;
import com.steamhub.entity.VO.StoreGameVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Steam 商店信息缓存服务单元测试：验证 Redis 命中、回源写缓存、失败占位值与 Redis 异常降级，不访问真实 Redis 和 Steam。
 */
class SteamStoreServiceImplTest {

    /** 测试用 Steam AppID */
    private static final int APPID = 413150;

    /** 对应 AppID 的缓存键 */
    private static final String CACHE_KEY = "steam:store:413150";

    /** 拉取失败时约定的占位值，与实现中的缓存格式保持一致 */
    private static final String NULL_PLACEHOLDER = "__NULL__";

    /** SteamStoreClient 模拟对象 */
    private SteamStoreClient steamStoreClient;

    /** StringRedisTemplate 模拟对象 */
    private StringRedisTemplate stringRedisTemplate;

    /** Redis 字符串操作模拟对象 */
    private ValueOperations<String, String> valueOperations;

    /** 真实 JSON 序列化器，用于验证缓存值的实际格式 */
    private ObjectMapper objectMapper;

    /** 被测服务 */
    private SteamStoreServiceImpl steamStoreService;

    /**
     * 为每个测试创建独立的 Mock 依赖和被测服务。
     * 请求参数：无
     * 返回参数：无
     */
    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        steamStoreClient = mock(SteamStoreClient.class);
        stringRedisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        objectMapper = JsonMapper.builder().build();
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        steamStoreService = new SteamStoreServiceImpl(steamStoreClient, stringRedisTemplate, objectMapper);
    }

    /**
     * 非法 AppID 直接返回 null，不访问 Redis 也不请求 Steam。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getReturnsNullForInvalidAppidWithoutTouchingCacheOrSteam() {
        assertThat(steamStoreService.get(null)).isNull();
        assertThat(steamStoreService.get(0)).isNull();
        assertThat(steamStoreService.get(-1)).isNull();

        verify(stringRedisTemplate, never()).opsForValue();
        verifyNoInteractions(steamStoreClient);
    }

    /**
     * Redis 命中时直接反序列化返回，不再请求 Steam，也不重写缓存。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getReturnsCachedStoreInfoOnRedisHit() {
        StoreGameVO expected = sampleStoreInfo();
        when(valueOperations.get(CACHE_KEY)).thenReturn(objectMapper.writeValueAsString(expected));

        StoreGameVO result = steamStoreService.get(APPID);

        assertThat(result).usingRecursiveComparison().isEqualTo(expected);
        verify(steamStoreClient, never()).fetch(any());
        verify(valueOperations, never()).set(anyString(), anyString(), any(Duration.class));
    }

    /**
     * Redis 未命中时回源 Steam，并把成功结果按 JSON 写入缓存、TTL 为 24 小时。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getFetchesFromSteamAndCachesSuccessForOneDayOnMiss() {
        StoreGameVO expected = sampleStoreInfo();
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(steamStoreClient.fetch(APPID)).thenReturn(expected);

        StoreGameVO result = steamStoreService.get(APPID);

        assertThat(result).isSameAs(expected);
        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq(CACHE_KEY), jsonCaptor.capture(), eq(Duration.ofHours(24)));
        assertThat(objectMapper.readValue(jsonCaptor.getValue(), StoreGameVO.class))
                .usingRecursiveComparison().isEqualTo(expected);
    }

    /**
     * 命中失败占位值时直接返回 null，不再回源 Steam。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getReturnsNullWithoutFetchingSteamWhenFailureMarkerCached() {
        when(valueOperations.get(CACHE_KEY)).thenReturn(NULL_PLACEHOLDER);

        assertThat(steamStoreService.get(APPID)).isNull();

        verify(steamStoreClient, never()).fetch(any());
        verify(valueOperations, never()).set(anyString(), anyString(), any(Duration.class));
    }

    /**
     * Steam 拉取失败时写入占位值，TTL 为 10 分钟，避免每次请求都重试慢接口。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getCachesFailureMarkerForTenMinutesWhenSteamReturnsNull() {
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(steamStoreClient.fetch(APPID)).thenReturn(null);

        assertThat(steamStoreService.get(APPID)).isNull();

        verify(valueOperations).set(CACHE_KEY, NULL_PLACEHOLDER, Duration.ofMinutes(10));
    }

    /**
     * 缓存内容损坏时按未命中处理：回源 Steam 并用新结果覆盖旧值。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getFallsBackToSteamAndOverwritesCorruptedCacheValue() {
        StoreGameVO expected = sampleStoreInfo();
        when(valueOperations.get(CACHE_KEY)).thenReturn("{broken-json");
        when(steamStoreClient.fetch(APPID)).thenReturn(expected);

        StoreGameVO result = steamStoreService.get(APPID);

        assertThat(result).isSameAs(expected);
        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(eq(CACHE_KEY), jsonCaptor.capture(), eq(Duration.ofHours(24)));
        assertThat(objectMapper.readValue(jsonCaptor.getValue(), StoreGameVO.class))
                .usingRecursiveComparison().isEqualTo(expected);
    }

    /**
     * Redis 读取抛异常时降级为回源 Steam，仍返回商店信息并尝试写回缓存。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getFallsBackToSteamWhenRedisReadFails() {
        StoreGameVO expected = sampleStoreInfo();
        when(valueOperations.get(CACHE_KEY)).thenThrow(new RedisConnectionFailureException("redis down"));
        when(steamStoreClient.fetch(APPID)).thenReturn(expected);

        StoreGameVO result = steamStoreService.get(APPID);

        assertThat(result).isSameAs(expected);
        verify(valueOperations).set(eq(CACHE_KEY), anyString(), eq(Duration.ofHours(24)));
    }

    /**
     * Redis 写入抛异常时不影响本次结果，仍返回从 Steam 拉到的商店信息。
     * 请求参数：无
     * 返回参数：无
     */
    @Test
    void getStillReturnsSteamDataWhenRedisWriteFails() {
        StoreGameVO expected = sampleStoreInfo();
        when(valueOperations.get(CACHE_KEY)).thenReturn(null);
        when(steamStoreClient.fetch(APPID)).thenReturn(expected);
        doThrow(new RedisConnectionFailureException("redis down"))
                .when(valueOperations).set(eq(CACHE_KEY), anyString(), any(Duration.class));

        assertThat(steamStoreService.get(APPID)).isSameAs(expected);
    }

    /**
     * 构造一份字段齐全的商店信息样本，用于验证 JSON 序列化往返。
     * 请求参数：无
     * 返回参数：商店信息对象，包含名称、简介、头图、开发商、类型、发售日期与商店地址
     */
    private StoreGameVO sampleStoreInfo() {
        StoreGameVO vo = new StoreGameVO();
        vo.setName("Stardew Valley");
        vo.setShortDescription("你继承了一块老旧农场，用旧工具和几枚硬币开始新生活。");
        vo.setHeaderImage("https://cdn.cloudflare.steamstatic.com/steam/apps/413150/header.jpg");
        vo.setDevelopers("ConcernedApe");
        vo.setGenres(List.of("独立", "角色扮演"));
        vo.setReleaseDate("2016 年 2 月 26 日");
        vo.setStoreUrl("https://store.steampowered.com/app/413150");
        return vo;
    }
}
