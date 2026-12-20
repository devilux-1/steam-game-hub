package com.steamhub.entity.DTO;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * AI 选 Mod 的结构化输出对象：模型只能返回候选中的 modId 与对应推荐理由。
 */
@Data
@Schema(description = "AI 选 Mod 的结构化输出")
public class AiModPickAnswerDTO {

    /** 选中的候选 Mod 列表，允许为空数组；为空表示没有相关 Mod */
    @Schema(description = "选中的候选与理由，最多 3 条")
    private List<Pick> picks;

    /**
     * 单条模型选择结果：modId 必须来自候选列表，reason 只写推荐理由。
     */
    @Data
    @Schema(description = "单条 AI 选择结果")
    public static class Pick {

        /** 候选列表中的 Nexus modId */
        @Schema(description = "候选列表中的 Nexus modId")
        private Integer modId;

        /** 中文推荐理由，最长 40 字左右，由服务端再次清理与截断 */
        @Schema(description = "推荐理由")
        private String reason;
    }
}
