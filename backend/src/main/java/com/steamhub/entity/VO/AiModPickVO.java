package com.steamhub.entity.VO;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 找 Mod 的响应视图：给出下一步动作、命中的游戏与候选，找不到也按正常结果返回。
 */
@Data
@Schema(description = "AI 找 Mod 结果")
public class AiModPickVO {

    /** 唯一命中一条且有具体需求，前端应直接跳到该游戏并定位该 Mod */
    public static final String STATUS_DIRECT = "DIRECT";

    /** 已定位游戏并返回候选，由用户在首页挑选后进入游戏页 */
    public static final String STATUS_CHOICES = "CHOICES";

    /** 已定位游戏但没有可匹配的 Mod 或没有已同步的数据 */
    public static final String STATUS_NO_MATCH = "NO_MATCH";

    /** 没认出游戏，或同一名称片段对应多款游戏 */
    public static final String STATUS_NEED_GAME = "NEED_GAME";

    /** 结果状态：DIRECT / CHOICES / NO_MATCH / NEED_GAME */
    @Schema(description = "结果状态：DIRECT 直接跳转，CHOICES 展示候选，NO_MATCH 无匹配，NEED_GAME 需补充游戏名")
    private String status;

    /** 已定位游戏的站内 ID，未定位时为 null */
    @Schema(description = "站内游戏 ID，未定位时为 null")
    private Long gameId;

    /** 已定位游戏的展示名（中文名优先），未定位时为 null */
    @Schema(description = "游戏展示名，未定位时为 null")
    private String gameName;

    /** 可直接展示给用户的说明文案，非空 */
    @Schema(description = "面向用户的说明文案")
    private String message;

    /** 推荐候选，0-3 条，始终为数组 */
    @Schema(description = "推荐候选，0-3 条")
    private List<AiModPickItemVO> picks = new ArrayList<>();

    /** 游戏名有歧义时的可选游戏，始终为数组 */
    @Schema(description = "歧义游戏的候选项，仅 NEED_GAME 时可能有值")
    private List<GameOptionVO> gameOptions = new ArrayList<>();

    /** 本次推荐是否由 AI 选出 */
    @Schema(description = "是否由 AI 选出")
    private boolean aiUsed;

    /** 是否因 AI 未配置或调用失败而改用关键词匹配 */
    @Schema(description = "有具体需求但 AI 不可用、已改用关键词兜底时为 true")
    private boolean degraded;
}
