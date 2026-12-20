package com.steamhub.service;

import com.steamhub.entity.VO.AiModPickVO;

/**
 * AI 找 Mod 服务：从已同步的 Nexus 缓存中按自然语言需求挑选 Mod。
 */
public interface AiModPickService {

    /**
     * 按一句带游戏名的自然语言问题挑选至多 3 条 Mod。
     *
     * @param query 用户问题，非空，最长 100 字，需包含游戏名或别名
     * @return 结果视图；找不到游戏、无缓存或无匹配时也返回结果对象，不抛出业务异常
     */
    AiModPickVO pick(String query);
}
