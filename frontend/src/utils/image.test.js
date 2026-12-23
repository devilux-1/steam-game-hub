// 封面本地化与加载失败回退的单元测试。
import test from 'node:test'
import assert from 'node:assert/strict'
import {
  coverFallbackSrc,
  coverSrc,
  coverSrcSet,
  hideBrokenImage,
  markBrokenCover
} from './image.js'

const OLD_STEAM_COVER =
  'https://cdn.cloudflare.steamstatic.com/steam/apps/2183900/header.jpg'
const NEW_STEAM_COVER =
  'https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/3527290/31bac6b2eccf09b368f5e95ce510bae2baf3cfcd/header.jpg?t=1792684718'

/**
 * 创建满足回退处理器所需字段的图片替身。
 * 请求参数：fallbackSrc —— data-fallback-src 的初始值，可为空
 * 返回参数：记录 DOM 操作结果的图片替身对象
 */
function makeImage(fallbackSrc = '') {
  const removed = []
  const added = []
  return {
    src: '/images/covers/2183900-360.webp',
    dataset: { fallbackSrc },
    style: {},
    removed,
    added,
    removeAttribute(name) {
      removed.push(name)
    },
    classList: {
      add(name) {
        added.push(name)
      }
    }
  }
}

test('旧版和新版 Steam 封面地址都会优先走服务器本地 WebP', () => {
  assert.equal(coverSrc(OLD_STEAM_COVER, 2183900, 'card'), '/images/covers/2183900-360.webp')
  assert.equal(coverSrc(NEW_STEAM_COVER, 3527290, 'detail'), '/images/covers/3527290-460.webp')
  assert.equal(coverSrc(OLD_STEAM_COVER, '2183900', 'thumb'), '/images/covers/2183900-192.webp')
  assert.equal(
    coverSrcSet(OLD_STEAM_COVER, 2183900),
    '/images/covers/2183900-192.webp 192w, /images/covers/2183900-360.webp 360w, /images/covers/2183900-460.webp 460w'
  )
  assert.equal(coverFallbackSrc(OLD_STEAM_COVER, 2183900), OLD_STEAM_COVER)
})

test('非 Steam 图床、AppID 不匹配或缺 AppID 时保留原始封面地址', () => {
  assert.equal(coverSrc('https://example.com/cover.jpg', 2183900, 'card'), 'https://example.com/cover.jpg')
  assert.equal(coverSrc(OLD_STEAM_COVER, 275850, 'card'), OLD_STEAM_COVER)
  assert.equal(coverSrc(OLD_STEAM_COVER, null, 'card'), OLD_STEAM_COVER)
  assert.equal(coverSrc('', 2183900, 'card'), '')
  assert.equal(coverSrcSet(OLD_STEAM_COVER, 275850), undefined)
  assert.equal(coverFallbackSrc('https://example.com/cover.jpg', 2183900), '')
})

test('本地封面失败时先切回远程原图，远程也失败才隐藏', () => {
  const img = makeImage(OLD_STEAM_COVER)
  hideBrokenImage({ target: img })

  assert.equal(img.src, OLD_STEAM_COVER)
  assert.deepEqual(img.removed, ['srcset', 'sizes'])
  assert.equal(img.dataset.fallbackSrc, undefined)
  assert.equal(img.style.visibility, undefined)

  hideBrokenImage({ target: img })
  assert.equal(img.style.visibility, 'hidden')
})

test('库列表本地封面失败时回退远程，最终失败才添加空态类', () => {
  const img = makeImage(OLD_STEAM_COVER)
  markBrokenCover({ target: img })
  assert.equal(img.src, OLD_STEAM_COVER)
  assert.deepEqual(img.added, [])

  markBrokenCover({ target: img })
  assert.deepEqual(img.added, ['library-item__cover--empty'])
})
