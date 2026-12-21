package com.steamhub.service;

import com.steamhub.common.PageResult;
import com.steamhub.entity.VO.GameVO;

/**
 * 热门游戏列表缓存：缓存无关键词的第一页查询结果，多实例共用同一份 Redis 数据。
 */
public interface HotGameCacheService {

    /**
     * 按每页条数读取缓存的热门列表。
     *
     * @param size 每页条数，正整数
     * @return 缓存的分页结果；未命中、数据损坏或 Redis 不可用时返回 null
     */
    PageResult<GameVO> get(int size);

    /**
     * 写入热门列表缓存并设置过期时间。
     *
     * @param size   每页条数，正整数
     * @param result 分页结果，非空
     */
    void put(int size, PageResult<GameVO> result);

    /**
     * 清空全部热门列表缓存，在游戏或资源发生增删改后调用。
     */
    void clearAll();
}