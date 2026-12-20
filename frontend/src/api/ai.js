// AI 找 Mod 接口：把带游戏名的自然语言问题交给后端，从已同步的 Nexus Mod 中挑选。
import http from './http'

/**
 * 提交一句找 Mod 的问题。
 * 请求参数：query —— 带游戏名的自然语言问题，非空且不超过 100 字
 * 返回参数：Promise，解析为 { status, gameId, gameName, message, picks, gameOptions, aiUsed, degraded }；
 *          请求失败或触发限流时抛出异常，由首页展示内联错误
 */
export function pickMods(query) {
  return http.post('/api/ai/mod-pick', { query }, { timeout: 15000, silent: true })
}
