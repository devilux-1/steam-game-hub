<!-- 作者署名与社交入口：展示姓名和 GitHub、微信、QQ 图标，微信与 QQ 点击弹出二维码。 -->
<template>
  <div class="author-social" aria-label="作者：汤晓峰 Devilux-1">
    <span class="author-social__name">
      汤晓峰 <span class="author-social__handle">Devilux-1</span>
    </span>
    <span class="author-social__divider" aria-hidden="true"></span>

    <ul class="author-social__links" aria-label="社交链接">
      <li class="author-social__item">
        <a
          class="author-social__link"
          :href="GITHUB_URL"
          target="_blank"
          rel="noopener noreferrer"
          title="GitHub：Devilux-1"
          aria-label="打开 Devilux-1 的 GitHub 主页（新标签页）"
        >
          <svg class="author-social__icon" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
            <path :d="ICON_PATHS.github" />
          </svg>
        </a>
      </li>

      <li class="author-social__item">
        <el-popover
          trigger="click"
          placement="top"
          :persistent="false"
          :width="232"
          :show-arrow="false"
          :offset="10"
          popper-class="author-social-qr-popper"
        >
          <template #reference>
            <button type="button" class="author-social__link" title="微信扫码添加好友" aria-label="查看微信二维码">
              <svg class="author-social__icon" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                <path :d="ICON_PATHS.wechat" />
              </svg>
            </button>
          </template>
          <div class="author-social-qr" role="group" aria-label="微信二维码">
            <p class="author-social-qr__title">微信扫一扫，添加好友</p>
            <img
              class="author-social-qr__img"
              :src="wechatQr"
              alt="微信二维码，扫码添加 Devilux-1 为好友"
              width="200"
              height="200"
            />
            <p class="author-social-qr__hint">微信：{{ WECHAT_ID }}</p>
          </div>
        </el-popover>
      </li>

      <li class="author-social__item">
        <el-popover
          trigger="click"
          placement="top"
          :persistent="false"
          :width="232"
          :show-arrow="false"
          :offset="10"
          popper-class="author-social-qr-popper"
        >
          <template #reference>
            <button type="button" class="author-social__link" title="QQ 扫码添加好友" aria-label="查看 QQ 二维码">
              <svg class="author-social__icon" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                <path :d="ICON_PATHS.qq" />
              </svg>
            </button>
          </template>
          <div class="author-social-qr" role="group" aria-label="QQ 二维码">
            <p class="author-social-qr__title">QQ 扫一扫，添加好友</p>
            <img
              class="author-social-qr__img"
              :src="qqQr"
              alt="QQ 二维码，扫码添加 3259300377 为好友"
              width="200"
              height="200"
            />
            <p class="author-social-qr__hint">QQ：{{ QQ_NUMBER }}</p>
          </div>
        </el-popover>
      </li>
    </ul>
  </div>
</template>

<script setup>
import qqQr from '@/assets/social/qq-qr.png'
import wechatQr from '@/assets/social/wechat-qr.png'

// 作者 GitHub 主页地址，点击图标后在新标签页打开。
const GITHUB_URL = 'https://github.com/devilux-1'

// 社交账号信息取自用户提供的微信与 QQ 二维码截图。
const WECHAT_ID = 'devilux'
const QQ_NUMBER = '3259300377'

// 品牌图标的 24×24 路径来源于 Simple Icons，统一单色填充以贴合参考图的深灰风格。
const ICON_PATHS = {
  github:
    'M12 .297c-6.63 0-12 5.373-12 12 0 5.303 3.438 9.8 8.205 11.385.6.113.82-.258.82-.577 0-.285-.01-1.04-.015-2.04-3.338.724-4.042-1.61-4.042-1.61C4.422 18.07 3.633 17.7 3.633 17.7c-1.087-.744.084-.729.084-.729 1.205.084 1.838 1.236 1.838 1.236 1.07 1.835 2.809 1.305 3.495.998.108-.776.417-1.305.76-1.605-2.665-.3-5.466-1.332-5.466-5.93 0-1.31.465-2.38 1.235-3.22-.135-.303-.54-1.523.105-3.176 0 0 1.005-.322 3.3 1.23.96-.267 1.98-.399 3-.405 1.02.006 2.04.138 3 .405 2.28-1.552 3.285-1.23 3.285-1.23.645 1.653.24 2.873.12 3.176.765.84 1.23 1.91 1.23 3.22 0 4.61-2.805 5.625-5.475 5.92.42.36.81 1.096.81 2.22 0 1.606-.015 2.896-.015 3.286 0 .315.21.69.825.57C20.565 22.092 24 17.592 24 12.297c0-6.627-5.373-12-12-12',
  wechat:
    'M8.691 2.188C3.891 2.188 0 5.476 0 9.53c0 2.212 1.17 4.203 3.002 5.55a.59.59 0 0 1 .213.665l-.39 1.48c-.019.07-.048.141-.048.213 0 .163.13.295.29.295a.326.326 0 0 0 .167-.054l1.903-1.114a.864.864 0 0 1 .717-.098 10.16 10.16 0 0 0 2.837.403c.276 0 .543-.027.811-.05-.857-2.578.157-4.972 1.932-6.446 1.703-1.415 3.882-1.98 5.853-1.838-.576-3.583-4.196-6.348-8.596-6.348zM5.785 5.991c.642 0 1.162.529 1.162 1.18a1.17 1.17 0 0 1-1.162 1.178A1.17 1.17 0 0 1 4.623 7.17c0-.651.52-1.18 1.162-1.18zm5.813 0c.642 0 1.162.529 1.162 1.18a1.17 1.17 0 0 1-1.162 1.178 1.17 1.17 0 0 1-1.162-1.178c0-.651.52-1.18 1.162-1.18zm5.34 2.867c-1.797-.052-3.746.512-5.28 1.786-1.72 1.428-2.687 3.72-1.78 6.22.942 2.453 3.666 4.229 6.884 4.229.826 0 1.622-.12 2.361-.336a.722.722 0 0 1 .598.082l1.584.926a.272.272 0 0 0 .14.047c.134 0 .24-.111.24-.247 0-.06-.023-.12-.038-.177l-.327-1.233a.582.582 0 0 1-.023-.156.49.49 0 0 1 .201-.398C23.024 18.48 24 16.82 24 14.98c0-3.21-2.931-5.837-6.656-6.088V8.89c-.135-.01-.27-.027-.407-.03zm-2.53 3.274c.535 0 .969.44.969.982a.976.976 0 0 1-.969.983.976.976 0 0 1-.969-.983c0-.542.434-.982.97-.982zm4.844 0c.535 0 .969.44.969.982a.976.976 0 0 1-.969.983.976.976 0 0 1-.969-.983c0-.542.434-.982.969-.982z',
  qq: 'M21.395 15.035a40 40 0 0 0-.803-2.264l-1.079-2.695c.001-.032.014-.562.014-.836C19.526 4.632 17.351 0 12 0S4.474 4.632 4.474 9.241c0 .274.013.804.014.836l-1.08 2.695a39 39 0 0 0-.802 2.264c-1.021 3.283-.69 4.643-.438 4.673.54.065 2.103-2.472 2.103-2.472 0 1.469.756 3.387 2.394 4.771-.612.188-1.363.479-1.845.835-.434.32-.379.646-.301.778.343.578 5.883.369 7.482.189 1.6.18 7.14.389 7.483-.189.078-.132.132-.458-.301-.778-.483-.356-1.233-.646-1.846-.836 1.637-1.384 2.393-3.302 2.393-4.771 0 0 1.563 2.537 2.103 2.472.251-.03.581-1.39-.438-4.673'
}
</script>

<style scoped>
/* 署名与图标同排，窄屏允许整体折行，不挤压首屏主搜索框。 */
.author-social {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  color: var(--text-soft);
  font-size: 13px;
  line-height: 1.5;
}

.author-social__name {
  color: var(--text-soft);
  font-weight: 600;
  letter-spacing: 0.02em;
  white-space: nowrap;
}

.author-social__handle {
  color: var(--text-dim);
  font-family: var(--font-display);
  font-weight: 600;
  letter-spacing: 0.03em;
}

.author-social__divider {
  flex: none;
  width: 1px;
  height: 14px;
  background: var(--line-strong);
}

.author-social__links {
  display: flex;
  align-items: center;
  gap: 2px;
}

.author-social__item {
  display: flex;
}

/* 图标沿用参考图的深灰单色，悬停才换成站点宝蓝，避免在首屏抢主按钮注意力。 */
.author-social__link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  padding: 0;
  border: 0;
  border-radius: 9px;
  background: transparent;
  color: #4b5563;
  cursor: pointer;
  transition:
    color 0.2s ease,
    background-color 0.2s ease,
    transform 0.2s ease;
}

.author-social__link:hover {
  background: var(--accent-soft);
  color: var(--accent);
  transform: translateY(-1px);
}

.author-social__icon {
  display: block;
  width: 20px;
  height: 20px;
}

.author-social-qr {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  text-align: center;
}

.author-social-qr__title {
  color: var(--text);
  font-size: 13px;
  font-weight: 600;
  line-height: 1.6;
}

.author-social-qr__img {
  display: block;
  width: 200px;
  height: 200px;
  border-radius: 12px;
  background: #fff;
  object-fit: contain;
}

.author-social-qr__hint {
  color: var(--text-dim);
  font-size: 12px;
  line-height: 1.6;
}

/* 弹层被 teleport 到 body，保留白色底让二维码与参考图一样呈现白底深色图标。 */
:global(.author-social-qr-popper.el-popper.is-light) {
  padding: 14px 14px 12px;
  border: 1px solid rgba(255, 255, 255, 0.95);
  border-radius: 18px;
  background: #fff;
  box-shadow:
    0 24px 48px -24px rgba(35, 55, 85, 0.38),
    0 6px 18px rgba(35, 55, 85, 0.1);
}

@media (prefers-reduced-motion: reduce) {
  .author-social__link {
    transition: none;
  }

  .author-social__link:hover {
    transform: none;
  }
}
</style>
