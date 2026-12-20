package com.steamhub.controller;

import com.steamhub.common.BizException;
import com.steamhub.common.ErrorCode;
import com.steamhub.common.Result;
import com.steamhub.entity.DTO.AiModPickRequestDTO;
import com.steamhub.entity.VO.AiModPickVO;
import com.steamhub.service.AiModPickService;
import com.steamhub.util.InMemoryRateLimiter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;

/**
 * AI 找 Mod 公开接口：一次提问返回直接跳转、候选列表或说明，不要求登录。
 */
@RestController
@RequestMapping("/ai")
@Tag(name = "AI 找 Mod")
@RequiredArgsConstructor
public class AiModPickController {

    /** 同一来源每分钟最多允许的 AI 提问次数 */
    private static final int MAX_QUERIES_PER_MINUTE = 10;

    /** 限流窗口长度（毫秒） */
    private static final long RATE_WINDOW_MILLIS = 60_000L;

    /** AI 找 Mod 业务服务 */
    private final AiModPickService aiModPickService;

    /** 进程内按来源限流，避免公开接口被反复调用消耗模型额度 */
    private final InMemoryRateLimiter rateLimiter = new InMemoryRateLimiter(
            MAX_QUERIES_PER_MINUTE, RATE_WINDOW_MILLIS, Clock.systemUTC());

    /**
     * 按自然语言问题从站内已同步的 Nexus 精选 Mod 中挑选结果。
     *
     * @param request     提问请求，非空；query 不能为空白且不超过 100 字
     * @param httpRequest 原始 HTTP 请求，用于取来源地址做限流
     * @return 统一结果，data 为 AI 找 Mod 结果；触发限流时抛出业务异常（错误码 429）
     */
    @PostMapping("/mod-pick")
    @Operation(summary = "AI 帮选 Mod")
    public Result<AiModPickVO> pick(@RequestBody @Valid AiModPickRequestDTO request, HttpServletRequest httpRequest) {
        if (!rateLimiter.tryAcquire(resolveClientKey(httpRequest))) {
            throw new BizException(ErrorCode.RATE_LIMITED, ErrorCode.RATE_LIMITED.getMessage());
        }
        return Result.success(aiModPickService.pick(request.getQuery()));
    }

    /**
     * 取限流使用的来源标识：优先反代传入的 X-Forwarded-For 第一段，其次 X-Real-IP，最后 remoteAddr。
     *
     * @param request HTTP 请求，非空
     * @return 来源标识，可能为空串（限流器会归并为 unknown）
     */
    private String resolveClientKey(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
