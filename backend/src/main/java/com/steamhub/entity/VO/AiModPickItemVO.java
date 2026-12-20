package com.steamhub.entity.VO;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 找 Mod 的单条候选视图：沿用 NexusModVO 的展示字段，并追加推荐理由。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "AI 推荐的 Mod 候选")
public class AiModPickItemVO extends NexusModVO {

    /** 推荐理由，由 AI 生成或按匹配方式给出，禁止当作事实信息 */
    @Schema(description = "推荐理由")
    private String reason;
}
