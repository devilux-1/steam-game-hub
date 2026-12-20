package com.steamhub.entity.DTO;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * AI 找 Mod 请求对象：用户用一句话描述想找哪款游戏的什么 Mod。
 */
@Data
@Schema(description = "AI 找 Mod 请求")
public class AiModPickRequestDTO {

    /** 自然语言问题，需包含游戏名或别名，最长 100 字 */
    @NotBlank(message = "问题不能为空")
    @Size(max = 100, message = "问题不能超过 100 个字符")
    @Schema(description = "带游戏名的自然语言问题，最长 100 字", example = "艾尔登法环中诚实商人的mod", maxLength = 100)
    private String query;
}
