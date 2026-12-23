// 封面本地化与加载兜底：Steam 封面优先走站内 WebP，本地缺失时回退原图，彻底失败后隐藏破图。
// 两种兜底策略按容器形态区分——卡片/详情页的 img 在独立容器里，隐藏即可；
// 库列表的 img 自己就是容器，改用空态样式类，保持占位块尺寸一致。

// 与服务器同步脚本一致的三档封面宽度：192 供库列表，360 供卡片，460 供详情。
const COVER_WIDTHS = Object.freeze({ thumb: 192, card: 360, detail: 460 })

// 只信任 Steam 官方图床，避免把后台可编辑的任意封面地址映射到站内路径。
const STEAM_STATIC_HOST_PATTERN = /(^|\.)steamstatic\.com$/i
const LEGACY_STEAM_HOST = 'steamcdn-a.akamaihd.net'

/**
 * 判断封面是否可由站内 WebP 承接：必须是匹配该 AppID 的 Steam 官方图床地址。
 * 请求参数：coverUrl —— 封面原始地址，可为空；steamAppId —— Steam AppID，可为数字、数字字符串、空值
 * 返回参数：可映射到本地封面路径时为 true，否则为 false
 */
export function canUseLocalCover(coverUrl, steamAppId) {
  if (typeof coverUrl !== 'string' || !coverUrl) return false
  const rawAppId = String(steamAppId ?? '').trim()
  if (!/^\d+$/.test(rawAppId) || Number(rawAppId) <= 0) return false
  try {
    const parsed = new URL(coverUrl)
    if (parsed.protocol !== 'https:') return false
    const host = parsed.hostname.toLowerCase()
    const trustedHost = STEAM_STATIC_HOST_PATTERN.test(host) || host === LEGACY_STEAM_HOST
    return trustedHost && parsed.pathname.includes(`/steam/apps/${rawAppId}/`)
  } catch {
    return false
  }
}

/**
 * 拼接站内封面路径。
 * 请求参数：steamAppId —— Steam AppID，非空；width —— 目标宽度，取 192 / 360 / 460
 * 返回参数：以 /images/covers/ 开头的本地 WebP 路径
 */
function localCoverPath(steamAppId, width) {
  return `/images/covers/${Number(steamAppId)}-${width}.webp`
}

/**
 * 取页面最终使用的封面地址：可本地化时返回本地 WebP，否则原样返回远程地址。
 * 请求参数：coverUrl —— 原始封面地址，可为空；steamAppId —— Steam AppID，可空；variant —— thumb / card / detail，默认 card
 * 返回参数：封面 URL 字符串；coverUrl 为空时返回空串
 */
export function coverSrc(coverUrl, steamAppId, variant = 'card') {
  if (!coverUrl) return ''
  if (!canUseLocalCover(coverUrl, steamAppId)) return coverUrl
  const width = COVER_WIDTHS[variant] ?? COVER_WIDTHS.card
  return localCoverPath(steamAppId, width)
}

/**
 * 生成卡片封面的本地 srcset，让浏览器按屏幕宽度和像素密度挑选档位。
 * 请求参数：coverUrl —— 原始封面地址，可为空；steamAppId —— Steam AppID，可空
 * 返回参数：本地三档 srcset 字符串；不可本地化时返回 undefined，让 Vue 省略该属性
 */
export function coverSrcSet(coverUrl, steamAppId) {
  if (!canUseLocalCover(coverUrl, steamAppId)) return undefined
  return [192, 360, 460]
    .map((width) => `${localCoverPath(steamAppId, width)} ${width}w`)
    .join(', ')
}

/**
 * 取本地封面加载失败时的远程兜底地址。
 * 请求参数：coverUrl —— 原始封面地址，可为空；steamAppId —— Steam AppID，可空
 * 返回参数：使用本地封面时返回原始远程地址，否则返回空串
 */
export function coverFallbackSrc(coverUrl, steamAppId) {
  return canUseLocalCover(coverUrl, steamAppId) ? coverUrl : ''
}

/**
 * 尝试把加载失败的本地封面切回远程原图，并清掉数据属性避免无限重试。
 * 请求参数：img —— 触发 error 的 img 元素，可为空
 * 返回参数：已切换到远程兜底地址时为 true，否则为 false
 */
function tryRemoteFallback(img) {
  const fallback = img?.dataset?.fallbackSrc
  if (!fallback) return false
  img.removeAttribute('srcset')
  img.removeAttribute('sizes')
  delete img.dataset.fallbackSrc
  img.src = fallback
  return true
}

/**
 * 处理卡片/详情封面的加载失败：先回退远程原图，远程也失败时隐藏图片露出父容器底色。
 * 参数：event —— img 的 error 事件对象，取其 target
 * 返回参数：无
 */
export function hideBrokenImage(event) {
  const img = event?.target
  if (!img || tryRemoteFallback(img)) return
  img.style.visibility = 'hidden'
}

/**
 * 处理库列表封面加载失败：先回退远程原图，远程也失败时套上空态样式并保留原占位尺寸。
 * 参数：event —— img 的 error 事件对象，取其 target
 * 返回参数：无
 */
export function markBrokenCover(event) {
  const img = event?.target
  if (!img || tryRemoteFallback(img)) return
  img.classList.add('library-item__cover--empty')
}
