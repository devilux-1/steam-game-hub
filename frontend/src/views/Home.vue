<!-- 首页：AI 找 Mod 主入口、站内统计、AI 结果、按名搜索游戏结果与热门游戏列表。 -->
<template>
  <div class="page home-page">
    <section class="hero">
      <div class="hero__content">
        <h1 class="hero__title">一个游戏，<span class="hero__title-accent">一页</span>找齐。</h1>
        <p class="hero__desc">
          Nexus Mod、汉化补丁、风灵月影修改器按游戏聚合。直接说出想找的 Mod，AI 从站内已同步的 Nexus 精选里帮你挑。
        </p>

        <form class="hero-search" role="search" @submit.prevent="submitAiSearch">
          <el-input
            ref="aiInputRef"
            v-model="aiQuery"
            class="hero-search__input"
            size="large"
            maxlength="100"
            placeholder="带上游戏名提问，如：艾尔登法环 诚实商人 Mod"
            clearable
            aria-label="用一句话找 Mod"
          >
            <template #prefix>
              <svg class="hero-search__icon" viewBox="0 0 20 20" fill="none" aria-hidden="true">
                <!-- deslop-ignore-next-line 24: 放大镜是标准两笔图标，非手绘装饰 -->
                <circle cx="8.8" cy="8.8" r="5.6" stroke="currentColor" stroke-width="1.5" />
                <path d="m13.2 13.2 3.4 3.4" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" />
              </svg>
            </template>
          </el-input>
          <button type="submit" class="btn btn--primary hero-search__button" :disabled="aiLoading">
            <svg v-if="!aiLoading" class="hero-search__spark" viewBox="0 0 20 20" fill="none" aria-hidden="true">
              <path
                d="M10 2.5 11.7 7l4.5 1.7-4.5 1.7L10 15l-1.7-4.6L3.8 8.7 8.3 7 10 2.5Z"
                stroke="currentColor"
                stroke-width="1.4"
                stroke-linejoin="round"
              />
              <path d="m15.6 13.2.7 1.8 1.8.7-1.8.7-.7 1.8-.7-1.8-1.8-.7 1.8-.7.7-1.8Z" fill="currentColor" />
            </svg>
            <span>{{ aiLoading ? '正在找…' : 'AI搜索 Mod' }}</span>
          </button>
        </form>

        <p class="hero-ai-hint">
          从站内已同步的 Nexus 精选里挑 Mod，支持游戏简称，如：寂静岭mod、战锤3mod。试试
          <button type="button" class="hero-ai-hint__example" @click="useExample('艾尔登法环 诚实商人 Mod')">
            艾尔登法环 诚实商人 Mod
          </button>
        </p>

        <ul class="hero__points">
          <li>按游戏聚合</li>
          <li>外链直达来源站</li>
        </ul>

        <AuthorSocialLinks class="hero__author" />
      </div>
    </section>

    <!-- AI 找 Mod 结果区：紧贴 Hero 展示加载、失败、候选与说明，不遮挡统计和热门列表。 -->
    <section v-if="showAiPanel" class="ai-result" aria-live="polite" aria-label="AI 找 Mod 结果">
      <div v-if="aiLoading" class="ai-result__loading" role="status">
        <span class="ai-result__pulse" aria-hidden="true"></span>
        <div>
          <p class="ai-result__loading-title">AI 正在帮你翻 Mod…</p>
          <p class="ai-result__loading-desc">正在从站内已同步的 Nexus 精选里挑选，通常几秒就好。</p>
        </div>
      </div>

      <template v-else-if="aiError">
        <header class="ai-result__head">
          <div class="ai-result__heading">
            <span class="ai-result__eyebrow">AI 找 Mod</span>
            <h2 class="section-title">这次没能帮你找到 Mod</h2>
          </div>
        </header>
        <p class="ai-result__message">{{ aiError }}</p>
        <div class="ai-result__actions">
          <button type="button" class="btn btn--ghost" @click="submitAiSearch">重试</button>
          <button type="button" class="btn btn--ghost" @click="focusSearch">换个问题</button>
        </div>
      </template>

      <template v-else-if="aiResult">
        <header class="ai-result__head">
          <div class="ai-result__heading">
            <span class="ai-result__eyebrow">AI 找 Mod</span>
            <h2 class="section-title">{{ aiPanelTitle }}</h2>
          </div>
          <p class="ai-result__meta">来自站内已同步的 Nexus 精选</p>
        </header>

        <p v-if="aiResult.degraded" class="ai-result__degraded">
          AI 暂时不可用，下面按 Mod 名称关键词为你匹配。
        </p>

        <p v-if="!aiPicks.length" class="ai-result__message">{{ aiResult.message }}</p>

        <div v-if="aiPicks.length" class="ai-pick-list">
          <router-link
            v-for="pick in aiPicks"
            :key="pick.modId"
            class="ai-pick"
            :to="pickLink(pick)"
          >
            <div class="ai-pick__main">
              <h3 class="ai-pick__title">{{ pick.displayName || '未命名 Mod' }}</h3>
              <p v-if="pick.name && pick.name !== pick.displayName" class="ai-pick__en">{{ pick.name }}</p>
              <p v-if="pick.displaySummary" class="ai-pick__desc">{{ pick.displaySummary }}</p>
              <p v-if="pick.reason" class="ai-pick__reason">
                <span class="ai-pick__reason-label">推荐理由</span>{{ pick.reason }}
              </p>
            </div>
            <div class="ai-pick__aside">
              <span class="ai-pick__stat">赞 {{ formatNexusCount(pick.endorsements) }}</span>
              <span class="ai-pick__go">去游戏页查看 →</span>
            </div>
          </router-link>
        </div>

        <div v-if="aiResult.gameOptions.length" class="ai-result__games">
          <p class="ai-result__games-label">你找的可能在这几款游戏里，点一个去游戏页看看：</p>
          <div class="ai-result__game-links">
            <router-link
              v-for="option in aiResult.gameOptions"
              :key="option.id"
              class="ai-result__game-link"
              :to="{ name: 'game-detail', params: { id: option.id } }"
            >
              {{ option.nameCn || option.nameEn || `游戏 #${option.id}` }}
            </router-link>
          </div>
        </div>

        <div v-if="!aiPicks.length" class="ai-result__actions">
          <router-link
            v-if="aiResult.gameId"
            class="btn btn--ghost"
            :to="{ name: 'game-detail', params: { id: aiResult.gameId } }"
          >
            去《{{ aiResult.gameName }}》看看全部资源
          </router-link>
          <button type="button" class="btn btn--ghost" @click="focusSearch">换个问题</button>
        </div>
      </template>
    </section>

    <section class="stats-bar" aria-label="站内统计">
      <div class="stats-bar__item">
        <p class="stats-bar__label">收录游戏</p>
        <p class="stats-bar__number">{{ formatStat(stats.gameCount) }}<span>款</span></p>
        <p class="stats-bar__hint">支持中英文名与别名检索</p>
      </div>
      <div class="stats-bar__item">
        <p class="stats-bar__label">资源条目</p>
        <p class="stats-bar__number">{{ formatStat(stats.resourceCount) }}<span>条</span></p>
        <p class="stats-bar__hint">Nexus / 汉化 / 修改器</p>
      </div>
      <div class="stats-bar__item">
        <p class="stats-bar__label">资源类型</p>
        <p class="stats-bar__number">3<span>类</span></p>
        <p class="stats-bar__hint">Nexus Mod · 汉化补丁 · 风灵月影</p>
      </div>
    </section>

    <!-- 搜索结果区：有搜索词时替换热门列表，区分加载中、接口失败与确实无结果。 -->
    <section v-if="searched" class="section">
      <header class="section-head">
        <div>
          <h2 class="section-title">「{{ keyword }}」的搜索结果</h2>
        </div>
        <p v-if="!searching && !searchError" class="section-meta">共 {{ searchResult.total }} 条</p>
      </header>

      <div v-if="searching" class="search-loading" aria-label="搜索中">
        <div v-for="row in 3" :key="row" class="search-loading__row"></div>
      </div>

      <EmptyState
        v-else-if="searchError"
        tag="接口异常"
        title="搜索服务暂不可用"
        description="与后端的连接尚未建立，或接口返回异常。确认后端已启动后，重新提交搜索即可。"
      >
        <template #actions>
          <button type="button" class="btn btn--ghost" @click="runSearch(keyword)">重新搜索</button>
        </template>
      </EmptyState>

      <div v-else-if="resultGames.length" class="game-grid">
        <router-link v-for="item in resultGames" :key="item.id" :to="`/games/${item.id}`" class="game-card">
          <div class="game-card__cover">
            <span class="game-card__count">{{ item.resourceCount }} 资源</span>
            <img
              v-if="item.coverUrl"
              :src="coverSrc(item.coverUrl, item.steamAppId, 'card')"
              :srcset="coverSrcSet(item.coverUrl, item.steamAppId)"
              sizes="(max-width: 480px) 46vw, (max-width: 760px) 24vw, 190px"
              :data-fallback-src="coverFallbackSrc(item.coverUrl, item.steamAppId)"
              :alt="item.nameCn || item.nameEn"
              loading="lazy"
              decoding="async"
              @error="hideBrokenImage"
            />
            <svg v-else viewBox="0 0 64 64" fill="none" aria-hidden="true">
              <rect x="13" y="19" width="38" height="27" rx="9" stroke="currentColor" stroke-width="1.6" />
              <path d="M23 32.5h5M25.5 30v5M39 30.5h.2M44 34h.2" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
            </svg>
          </div>
          <div class="game-card__body">
            <h3 class="game-card__title">{{ item.nameCn || item.nameEn || '未命名游戏' }}</h3>
            <p class="game-card__en">{{ item.nameEn || 'NO ENGLISH TITLE' }}</p>
            <p class="game-card__tag">{{ item.summary || '暂无简介' }}</p>
          </div>
        </router-link>
      </div>

      <EmptyState
        v-else
        tag="暂无结果"
        :title="`没有找到「${keyword}」`"
        description="试试更换中文名、英文名，或只输入关键词的一部分。站内游戏库会持续补充。"
      />
    </section>

    <!-- 热门游戏：进页面即拉取第一页游戏，后端按资源数排序。 -->
    <section v-else class="section">
      <header class="section-head">
        <div>
          <h2 class="section-title">热门游戏</h2>
        </div>
        <div class="section-head__aside">
          <p class="section-meta">
            <template v-if="hotLoading">加载中…</template>
            <template v-else-if="hotError">接口异常</template>
            <template v-else>按资源数排序 · 共 {{ hotTotal }} 款</template>
          </p>
          <router-link class="section-more" to="/games">更多 ›</router-link>
        </div>
      </header>

      <div v-if="hotLoading" class="game-grid" aria-label="热门游戏加载中">
        <div v-for="row in 6" :key="row" class="game-card game-card--skeleton" aria-hidden="true">
          <div class="game-card__cover"></div>
          <div class="game-card__body">
            <span class="skeleton-line skeleton-line--title"></span>
            <span class="skeleton-line"></span>
            <span class="skeleton-line skeleton-line--short"></span>
          </div>
        </div>
      </div>

      <EmptyState
        v-else-if="hotError"
        tag="接口异常"
        title="热门游戏加载失败"
        description="与后端的连接尚未建立，或接口返回异常。确认后端已启动后可重新加载。"
      >
        <template #actions>
          <button type="button" class="btn btn--ghost" @click="loadHotGames">重新加载</button>
        </template>
      </EmptyState>

      <div v-else-if="hotGames.length" class="game-grid">
        <router-link v-for="(item, index) in hotGames" :key="item.id" :to="`/games/${item.id}`" class="game-card">
          <div class="game-card__cover">
            <span class="game-card__count">{{ item.resourceCount }} 资源</span>
            <img
              v-if="item.coverUrl"
              :src="coverSrc(item.coverUrl, item.steamAppId, 'card')"
              :srcset="coverSrcSet(item.coverUrl, item.steamAppId)"
              sizes="(max-width: 480px) 46vw, (max-width: 760px) 24vw, 190px"
              :data-fallback-src="coverFallbackSrc(item.coverUrl, item.steamAppId)"
              :alt="item.nameCn || item.nameEn"
              :loading="index < 6 ? 'eager' : 'lazy'"
              :fetchpriority="index < 6 ? 'high' : 'auto'"
              decoding="async"
              @error="hideBrokenImage"
            />
            <svg v-else viewBox="0 0 64 64" fill="none" aria-hidden="true">
              <rect x="13" y="19" width="38" height="27" rx="9" stroke="currentColor" stroke-width="1.6" />
              <path d="M23 32.5h5M25.5 30v5M39 30.5h.2M44 34h.2" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
            </svg>
          </div>
          <div class="game-card__body">
            <h3 class="game-card__title">{{ item.nameCn || item.nameEn || '未命名游戏' }}</h3>
            <p class="game-card__en">{{ item.nameEn || 'NO ENGLISH TITLE' }}</p>
            <p class="game-card__tag">{{ item.summary || '暂无简介' }}</p>
          </div>
        </router-link>
      </div>

      <EmptyState
        v-else
        tag="暂无收录"
        title="站内还没有收录游戏"
        description="后台录入游戏与资源后，热门榜会自动出现在这里。"
      />
    </section>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { pickMods } from '@/api/ai'
import { searchGames } from '@/api/games'
import { getStatsOverview } from '@/api/stats'
import { normalizeGame } from '@/utils/game'
import { coverFallbackSrc, coverSrc, coverSrcSet, hideBrokenImage } from '@/utils/image'
import { normalizeNexusMod, formatNexusCount } from '@/utils/nexus'
import EmptyState from '@/components/EmptyState.vue'
import AuthorSocialLinks from '@/components/AuthorSocialLinks.vue'

const route = useRoute()
const router = useRouter()

// 按游戏名搜索的地址栏关键词；顶部导航搜索仍走这条原来的结果链路。
const keyword = ref('')
const searching = ref(false)
const searched = ref(false)
const searchError = ref(false)
const searchResult = ref({ items: [], total: 0 })

// AI 找 Mod 的输入、请求状态与结果；结果不写进地址栏或数据库，刷新首页即恢复默认。
const aiInputRef = ref(null)
const aiQuery = ref('')
const aiLoading = ref(false)
const aiError = ref('')
const aiResult = ref(null)

// AI 请求序号：每次新提问、编辑输入或切换到按名搜索都会递增，用来丢弃过期响应。
let aiSeq = 0

// 统计数字：接口失败时保持 null，模板统一显示「--」。
const stats = reactive({ gameCount: null, resourceCount: null })

// 热门游戏取搜索接口无关键词的第一页，后端按资源数排序。
const hotGames = ref([])
const hotTotal = ref(0)
const hotLoading = ref(false)
const hotError = ref(false)

/**
 * 搜索结果中可展示的游戏列表。
 * 请求参数：无（读取 searchResult）
 * 返回参数：归一化后的游戏对象数组
 */
const resultGames = computed(() => searchResult.value.items.map(normalizeGame))

/**
 * 当前是否有按游戏名搜索的地址栏关键词，有值时展示原游戏搜索结果并隐藏 AI 结果区。
 * 请求参数：无（读取 route.query.keyword）
 * 返回参数：关键词为非空字符串时为 true
 */
const hasGameSearch = computed(() => {
  const value = route.query.keyword
  return typeof value === 'string' && value.trim() !== ''
})

/**
 * AI 结果区中可展示的候选列表。
 * 请求参数：无（读取 aiResult）
 * 返回参数：归一化后的候选数组；没有结果时为空数组
 */
const aiPicks = computed(() => aiResult.value?.picks ?? [])

/**
 * 是否展示 AI 找 Mod 结果区：加载中、失败说明或有结果时展示，且不与按名搜索结果同时出现。
 * 请求参数：无（读取 aiLoading / aiError / aiResult / hasGameSearch）
 * 返回参数：需要展示时为 true
 */
const showAiPanel = computed(
  () => !hasGameSearch.value && (aiLoading.value || Boolean(aiError.value) || Boolean(aiResult.value))
)

/**
 * 按结果状态生成结果区标题，直接说明是直接定位、候选还是没找到。
 * 请求参数：无（读取 aiResult 与 aiPicks）
 * 返回参数：非空标题文案；无结果时返回空串
 */
const aiPanelTitle = computed(() => {
  const result = aiResult.value
  if (!result) return ''
  const name = result.gameName
  const gameLabel = name ? `《${name}》` : '这个游戏'
  if (result.status === 'CHOICES') {
    const count = aiPicks.value.length
    if (result.degraded) return `按名称在${gameLabel}里找到 ${count} 条 Mod`
    if (result.aiUsed) return `在${gameLabel}里为你挑了 ${count} 条 Mod`
    return `没提具体要求，先看看${gameLabel}的热门 Mod`
  }
  if (result.status === 'NO_MATCH') return `在${gameLabel}里没找到匹配的 Mod`
  if (result.status === 'NEED_GAME') {
    return result.gameOptions.length ? '匹配到多款游戏，请确认是哪一款' : '没认出你想找的游戏'
  }
  return 'AI 找 Mod 结果'
})

/**
 * 把统计值格式化为展示文本。
 * 请求参数：value —— 接口返回的数字，可为 null
 * 返回参数：千分位字符串；无有效数字时返回「--」，避免页面出现 0 误导数据
 */
function formatStat(value) {
  return typeof value === 'number' ? value.toLocaleString('zh-CN') : '--'
}

/**
 * 从统计对象中按候选字段名取第一个有效数字。
 * 请求参数：source —— 统计接口返回对象，可能为空；keys —— 候选字段名数组，按优先级排列
 * 返回参数：命中的非负数字；全部缺失时返回 null
 */
function pickNumber(source, keys) {
  if (!source || typeof source !== 'object') return null
  for (const key of keys) {
    const raw = source[key]
    // 后端可能返回 null / 空串表示暂缺，这类值不能当成数字 0。
    if (raw === null || raw === undefined || raw === '') continue
    const value = Number(raw)
    if (Number.isFinite(value) && value >= 0) return value
  }
  return null
}

/**
 * 加载站内统计数字；失败时保持 null，由页面显示「--」。
 * 请求参数：无
 * 返回参数：无
 */
async function loadStats() {
  try {
    const data = await getStatsOverview()
    stats.gameCount = pickNumber(data, ['gameCount', 'gameTotal', 'games'])
    stats.resourceCount = pickNumber(data, ['resourceCount', 'resourceTotal', 'resources'])
  } catch {
    // 统计接口不可用属于可降级场景：保留占位符，不影响首页其它内容。
    stats.gameCount = null
    stats.resourceCount = null
  }
}

/**
 * 加载热门游戏列表（无关键词的第一页数据）。
 * 请求参数：无
 * 返回参数：无；失败时标记 hotError，由页面展示接口异常状态
 */
async function loadHotGames() {
  hotLoading.value = true
  hotError.value = false
  try {
    const { items, total } = await searchGames({ keyword: '', page: 1, size: 12 })
    hotGames.value = items.map(normalizeGame).filter((item) => item.id !== '')
    hotTotal.value = total
  } catch {
    hotError.value = true
    hotGames.value = []
    hotTotal.value = 0
  } finally {
    hotLoading.value = false
  }
}

/**
 * 按关键词执行搜索并刷新结果区。
 * 请求参数：rawKeyword —— 搜索词，允许为空；空串时清空结果并回到热门展示
 * 返回参数：无
 */
async function runSearch(rawKeyword) {
  const value = rawKeyword.trim()
  keyword.value = value
  if (!value) {
    searched.value = false
    searchError.value = false
    searchResult.value = { items: [], total: 0 }
    return
  }

  searching.value = true
  searched.value = true
  searchError.value = false
  try {
    searchResult.value = await searchGames({ keyword: value, page: 1, size: 12 })
  } catch {
    // 「接口不可用」与「确实没有结果」对用户含义不同，这里分开标记以便展示不同空状态。
    searchError.value = true
    searchResult.value = { items: [], total: 0 }
  } finally {
    searching.value = false
  }
}

/**
 * 把后端 AI 找 Mod 响应整理成页面固定结构，兼容候选缺字段与异常空值。
 * 请求参数：data —— 后端 data 字段，可为空
 * 返回参数：{ status, gameId, gameName, message, picks, gameOptions, aiUsed, degraded }；
 *          picks 每项复用 normalizeNexusMod 并追加 reason，缺失字段为空串、null 或空数组
 */
function normalizeAiResult(data) {
  const raw = data && typeof data === 'object' ? data : {}
  const picks = (Array.isArray(raw.picks) ? raw.picks : [])
    .filter((item) => item && typeof item === 'object')
    .map((item) => ({
      ...normalizeNexusMod(item),
      reason: typeof item.reason === 'string' ? item.reason.trim() : ''
    }))
    .filter((item) => item.modId !== '' && item.modId !== null && item.modId !== undefined)
  const gameOptions = (Array.isArray(raw.gameOptions) ? raw.gameOptions : [])
    .filter((item) => item && item.id !== null && item.id !== undefined && item.id !== '')
    .map((item) => ({
      id: item.id,
      nameCn: typeof item.nameCn === 'string' ? item.nameCn : '',
      nameEn: typeof item.nameEn === 'string' ? item.nameEn : ''
    }))
  return {
    status: typeof raw.status === 'string' ? raw.status : 'NO_MATCH',
    gameId: raw.gameId ?? null,
    gameName: typeof raw.gameName === 'string' ? raw.gameName : '',
    message: typeof raw.message === 'string' ? raw.message : '',
    picks,
    gameOptions,
    aiUsed: raw.aiUsed === true,
    degraded: raw.degraded === true
  }
}

/**
 * 清空 AI 找 Mod 的面板状态并作废仍在途的请求。
 * 请求参数：无
 * 返回参数：无
 */
function resetAiResult() {
  aiSeq += 1
  aiLoading.value = false
  aiError.value = ''
  aiResult.value = null
}

/**
 * 点击示例问题：填入输入框并清掉旧结果，只聚焦不自动提交。
 * 请求参数：example —— 示例问题，非空字符串
 * 返回参数：无
 */
function useExample(example) {
  aiQuery.value = example
  resetAiResult()
  nextTick(() => aiInputRef.value?.focus())
}

/**
 * 收起当前结果并聚焦输入框，保留原问题方便用户修改。
 * 请求参数：无
 * 返回参数：无
 */
function focusSearch() {
  resetAiResult()
  nextTick(() => aiInputRef.value?.focus())
}

/**
 * 把请求异常整理成适合内联展示的文案，优先使用后端返回的业务提示。
 * 请求参数：error —— pickMods 抛出的异常对象，可为空
 * 返回参数：非空错误文案
 */
function resolveAiErrorMessage(error) {
  const backendMessage = error?.response?.data?.message
  if (typeof backendMessage === 'string' && backendMessage.trim()) return backendMessage.trim()
  if (error?.code === 'ECONNABORTED') return 'AI 找 Mod 等得有点久，请稍后重试。'
  return 'AI 找 Mod 暂时不可用，请稍后重试，或先通过顶部搜索按游戏名查找。'
}

/**
 * 生成候选卡片到详情页的跳转目标，并把 AI 理由放进历史状态供详情页说明选中原因。
 * 请求参数：pick —— 归一化后的候选对象，需含 modId 与 reason；游戏 ID 读取 aiResult.gameId
 * 返回参数：Vue Router 位置对象，含详情路径、modId 查询参数与历史状态 reason
 */
function pickLink(pick) {
  return {
    name: 'game-detail',
    params: { id: aiResult.value?.gameId },
    query: { modId: String(pick.modId) },
    state: { aiModId: pick.modId, aiModReason: pick.reason || '' }
  }
}

/**
 * 提交 AI 找 Mod 问题：唯一命中且有具体需求时直接跳到详情页定位，其它结果留在结果区展示。
 * 请求参数：无（读取 aiQuery）
 * 返回参数：无；加载中重复提交直接忽略，网络与业务错误转为内联错误文案
 */
async function submitAiSearch() {
  if (aiLoading.value) return
  const value = aiQuery.value.trim()
  if (hasGameSearch.value) {
    // 顶部搜索留下的关键词会让首页显示游戏结果，发起 AI 提问前先清掉，避免两个结果区同时出现。
    router.replace({ name: 'home' }).catch(() => {})
  }
  if (!value) {
    aiSeq += 1
    aiResult.value = null
    aiError.value = '先说说你想找哪款游戏的什么 Mod，例如：艾尔登法环 诚实商人 Mod'
    return
  }
  if (value.length > 100) {
    aiSeq += 1
    aiResult.value = null
    aiError.value = '问题请控制在 100 个字以内。'
    return
  }

  const seq = ++aiSeq
  aiLoading.value = true
  aiError.value = ''
  aiResult.value = null
  try {
    const data = await pickMods(value)
    if (seq !== aiSeq) return
    const result = normalizeAiResult(data)
    const firstPick = result.picks[0]
    if (result.status === 'DIRECT' && result.gameId && result.picks.length === 1 && firstPick) {
      await router.push({
        name: 'game-detail',
        params: { id: result.gameId },
        query: { modId: String(firstPick.modId) },
        state: { aiModId: firstPick.modId, aiModReason: firstPick.reason || '' }
      })
      return
    }
    aiResult.value = result
  } catch (error) {
    if (seq !== aiSeq) return
    aiError.value = resolveAiErrorMessage(error)
  } finally {
    if (seq === aiSeq) aiLoading.value = false
  }
}

// 用户修改输入时收起旧结果并丢弃在途响应，避免旧答案留在新问题下面。
watch(aiQuery, () => {
  if (aiLoading.value || aiError.value || aiResult.value) {
    resetAiResult()
  }
})

// 监听地址栏搜索词：顶部导航搜索、浏览器前进后退都通过这里走同一套查询逻辑；有关键词时收起 AI 结果。
watch(
  () => route.query.keyword,
  (value) => {
    const kw = typeof value === 'string' ? value : ''
    if (kw.trim()) resetAiResult()
    runSearch(kw)
  },
  { immediate: true }
)

// 首页挂载时并行拉取统计与热门游戏；任一接口不可用都不阻塞页面渲染。
onMounted(() => {
  loadStats()
  loadHotGames()
})
</script>

<style scoped>
/* 作者署名行：接在首屏卖点列表之后，落在 Hero 左下角。 */
.hero__author {
  margin-top: 16px;
}

/* Hero 内的 AI 说明与示例：沿用搜索框宽度，不挤占右侧标语留白 */
.hero-ai-hint {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 2px 6px;
  max-width: 680px;
  margin-top: 12px;
  color: var(--text-dim);
  font-size: 12.5px;
  line-height: 1.7;
}

.hero-ai-hint__example {
  padding: 0;
  border: 0;
  background: none;
  color: var(--accent);
  font: inherit;
  cursor: pointer;
  text-decoration: underline dotted;
  text-underline-offset: 3px;
}

.hero-ai-hint__example:hover {
  color: var(--accent-bright);
}

.hero-search__button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  white-space: nowrap;
}

.hero-search__button:disabled {
  cursor: wait;
}

.hero-search__spark {
  flex: none;
  width: 17px;
  height: 17px;
}

/* AI 找 Mod 结果面板：与 Hero 分离的独立面板，候选纵向排列，窄屏改为上下结构 */
.ai-result {
  margin-top: 22px;
  padding: 22px 24px;
  border: 1px solid var(--line);
  border-radius: var(--radius-lg);
  background: var(--surface);
  box-shadow: var(--shadow-card);
}

.ai-result__loading {
  display: flex;
  align-items: center;
  gap: 14px;
}

.ai-result__pulse {
  flex: none;
  width: 32px;
  height: 32px;
  border: 2px solid var(--accent-line);
  border-top-color: var(--accent);
  border-radius: 50%;
  animation: ai-result-spin 0.9s linear infinite;
}

@keyframes ai-result-spin {
  to {
    transform: rotate(360deg);
  }
}

.ai-result__loading-title {
  font-size: 15px;
  font-weight: 600;
}

.ai-result__loading-desc {
  margin-top: 4px;
  color: var(--text-dim);
  font-size: 12.5px;
  line-height: 1.7;
}

.ai-result__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.ai-result__heading {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 7px;
}

.ai-result__eyebrow {
  padding: 2px 9px;
  border: 1px solid var(--accent-line);
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.08em;
}

.ai-result__meta {
  color: var(--text-dim);
  font-size: 12px;
  white-space: nowrap;
}

.ai-result__degraded {
  margin-bottom: 14px;
  padding: 9px 12px;
  border: 1px dashed var(--accent-line);
  border-radius: var(--radius-sm);
  color: var(--text-soft);
  font-size: 12.5px;
  line-height: 1.7;
}

.ai-result__message {
  color: var(--text-soft);
  font-size: 13.5px;
  line-height: 1.9;
}

.ai-pick-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.ai-pick {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  padding: 15px 18px;
  border: 1px solid var(--line);
  border-radius: var(--radius-md);
  background: var(--surface-raised);
  transition:
    transform 0.2s ease,
    border-color 0.2s ease,
    background-color 0.2s ease;
}

.ai-pick:hover,
.ai-pick:focus-visible {
  border-color: var(--accent-line);
  background: var(--bg-soft);
  transform: translateY(-1px);
}

.ai-pick__main {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 4px;
}

.ai-pick__title {
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
}

.ai-pick__en {
  color: var(--text-dim);
  font-family: var(--font-display);
  font-size: 11.5px;
  letter-spacing: 0.04em;
  line-height: 1.5;
}

.ai-pick__desc {
  display: -webkit-box;
  overflow: hidden;
  color: var(--text-soft);
  font-size: 12.5px;
  line-height: 1.7;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.ai-pick__reason {
  margin-top: 4px;
  color: var(--text);
  font-size: 12.5px;
  line-height: 1.7;
}

.ai-pick__reason-label {
  display: inline-block;
  margin-right: 8px;
  padding: 1px 7px;
  border-radius: 4px;
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 11px;
  font-weight: 600;
}

.ai-pick__aside {
  display: flex;
  flex: none;
  flex-direction: column;
  align-items: flex-end;
  gap: 10px;
}

.ai-pick__stat {
  color: var(--text-dim);
  font-size: 11.5px;
  font-variant-numeric: tabular-nums;
}

.ai-pick__go {
  color: var(--accent);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
}

.ai-result__games {
  margin-top: 14px;
}

.ai-result__games-label {
  margin-bottom: 8px;
  color: var(--text-dim);
  font-size: 12.5px;
  line-height: 1.7;
}

.ai-result__game-links {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.ai-result__game-link {
  padding: 6px 12px;
  border: 1px solid var(--line-strong);
  border-radius: 999px;
  color: var(--text-soft);
  font-size: 12.5px;
  transition:
    border-color 0.2s ease,
    background-color 0.2s ease,
    color 0.2s ease;
}

.ai-result__game-link:hover {
  border-color: var(--accent-line);
  background: var(--accent-soft);
  color: var(--text);
}

.ai-result__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 16px;
}

/* 区块头右侧：统计文案与「更多」入口并排，不挤压左侧标题 */
.section-head__aside {
  display: flex;
  align-items: center;
  gap: 14px;
}

.section-more {
  color: var(--text-soft);
  font-size: 13px;
  text-decoration: none;
  white-space: nowrap;
}

.section-more:hover {
  color: var(--accent);
}

@media (max-width: 760px) {
  .ai-result {
    padding: 18px 16px;
  }

  .ai-result__head {
    flex-direction: column;
    align-items: flex-start;
    gap: 6px;
  }

  .ai-result__meta {
    white-space: normal;
  }

  .ai-pick {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }

  .ai-pick__aside {
    flex-direction: row;
    align-items: center;
    justify-content: space-between;
    width: 100%;
  }
}

@media (prefers-reduced-motion: reduce) {
  .ai-result__pulse {
    animation: none;
  }

  .ai-pick {
    transition: none;
  }
}
</style>
