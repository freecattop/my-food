<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { showConfirmDialog, showFailToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'
import {
  cardBanquetImg,
  cardBlindboxImg,
  cardFridgeImg,
  catChefImg,
  getRecipeCoverUrl,
  getRecipeFlavorDescription
} from '../utils/illustrations'
import { getStartCookingQuote } from '../utils/warmQuotes'
import CatEmptyState from '../components/CatEmptyState.vue'

const router = useRouter()
const store = useAppStore()
const keyword = ref('')
const categoryId = ref(0)
const recipes = ref([])
const searching = ref(false)
const timerPopupVisible = ref(false)
const timerBusy = ref(false)
const customMinutes = ref('')
const fridgeItemCount = ref(0)
const chefQuoteVisible = ref(false)
const chefQuote = ref('')
let searchTimer = null
let searchSequence = 0

const difficultyLabels = ['简单', '较易', '普通', '较难', '困难']
const timerPresets = [
  { label: '30 秒', durationSeconds: 30 },
  { label: '1 分钟', durationSeconds: 60 },
  { label: '3 分钟', durationSeconds: 180 },
  { label: '5 分钟', durationSeconds: 300 },
  { label: '10 分钟', durationSeconds: 600 },
  { label: '15 分钟', durationSeconds: 900 },
  { label: '20 分钟', durationSeconds: 1200 },
  { label: '30 分钟', durationSeconds: 1800 }
]
const currentPlan = computed(() => store.currentPlan.value)
const activeCooking = computed(() => store.state.activeCooking)
const activeTimer = computed(() => store.state.activeTimer)
const standaloneTimer = computed(() => activeTimer.value && Number(activeTimer.value.recipeId) === 0)
const hasRunningTimer = computed(() => activeTimer.value && activeTimer.value.status !== 'completed')
const license = computed(() => store.state.license)
const licenseText = computed(() => {
  if (license.value?.clockTampered) return '时间异常 · 仅查看/导出'
  if (license.value?.permanent) return '永久正式版 · 已激活'
  if (license.value?.activated) return '已激活'
  if (license.value?.status === 'trial') {
    const minutes = Number(license.value.remainingMinutes || 0)
    return minutes < 1440 ? `试用版 · 剩余 ${minutes} 分钟` : `试用版 · 剩余 ${license.value.remainingDays} 天`
  }
  return '已到期 · 仅查看/导出'
})
const orderedCategories = computed(() => [
  ...store.state.categories.filter((category) => !category.system),
  ...store.state.categories.filter((category) => category.system)
])

async function guardWriteAccess() {
  if (!store.state.license?.readOnly && !store.state.license?.clockTampered) return true
  try {
    await showConfirmDialog({
      title: '当前为只读模式',
      message: '试用期已结束，当前为只读模式（仍可正常查看与导出备份）。是否前往输入激活码解锁全部功能？',
      confirmButtonText: '去输入激活码',
      cancelButtonText: '暂不'
    })
    router.push('/license')
  } catch {
    // 用户取消前往授权页。
  }
  return false
}

function categoryName(categoryIdValue) {
  return store.state.categories.find((category) => category.id === categoryIdValue)?.name || '未分类'
}

function difficultyLabel(difficulty) {
  return difficultyLabels[(difficulty || 3) - 1] || '普通'
}

function difficultyLevel(difficulty) {
  const value = Number(difficulty || 2)
  if (value <= 1) return 1
  if (value <= 3) return 2
  return 3
}

function recipeSubtitle(recipe) {
  return getRecipeFlavorDescription(recipe, categoryName(recipe.categoryId))
}

function toggleChefQuote() {
  if (!chefQuoteVisible.value) {
    chefQuote.value = getStartCookingQuote()
    chefQuoteVisible.value = true
    return
  }
  chefQuoteVisible.value = false
}

function nextChefQuote() {
  let next = getStartCookingQuote()
  if (next === chefQuote.value) next = getStartCookingQuote()
  chefQuote.value = next
}

function scheduleSearch() {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(runSearch, 250)
}

async function runSearch() {
  const requestId = ++searchSequence
  if (!store.state.selectedPlanId) {
    recipes.value = []
    return
  }
  searching.value = true
  try {
    const result = await store.searchRecipes(categoryId.value, keyword.value)
    if (requestId === searchSequence) recipes.value = result
  } catch (error) {
    if (requestId === searchSequence) showFailToast(error.message || '搜索失败')
  } finally {
    if (requestId === searchSequence) searching.value = false
  }
}

async function openRecipeEditor() {
  if (!await guardWriteAccess()) return
  const query = categoryId.value > 0 ? { categoryId: String(categoryId.value) } : undefined
  router.push({ path: '/recipe/new', query })
}

async function openSmartPasteRecipeEditor() {
  if (!await guardWriteAccess()) return
  const query = { smartPaste: '1' }
  if (categoryId.value > 0) query.categoryId = String(categoryId.value)
  router.push({ path: '/recipe/new', query })
}

function formatRemaining(milliseconds) {
  const totalSeconds = Math.max(0, Math.ceil(Number(milliseconds || 0) / 1000))
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  return hours
    ? `${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
    : `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

async function openTimerPopup() {
  try {
    await store.getCookingState()
    timerPopupVisible.value = true
  } catch (error) {
    showFailToast(error.message || '读取倒计时失败')
  }
}

async function loadFridgeCount() {
  if (!store.state.selectedPlanId) return
  try {
    fridgeItemCount.value = (await store.listFridgeItems()).length
  } catch {
    fridgeItemCount.value = 0
  }
}

async function requestTimerPermissionsIfNeeded() {
  const permissions = store.state.timerPermissions
  if (permissions?.notificationGranted && permissions?.exactAlarmGranted) return true
  try {
    await showConfirmDialog({
      title: '需要计时权限',
      message: '启动倒计时需要通知与精确闹钟权限，请在系统设置中授权。',
      confirmButtonText: '去授权'
    })
    await store.requestTimerPermissions()
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
  return false
}

async function startStandaloneTimer(durationSeconds, label) {
  if (timerBusy.value) return
  if (!await guardWriteAccess()) return
  const normalizedSeconds = Number(durationSeconds)
  if (!Number.isInteger(normalizedSeconds) || normalizedSeconds < 1 || normalizedSeconds > 86400) {
    showFailToast('计时需在1秒至24小时之间')
    return
  }
  if (!await requestTimerPermissionsIfNeeded()) return
  try {
    if (hasRunningTimer.value) {
      await showConfirmDialog({
        title: '替换倒计时',
        message: `启动 ${label}倒计时将替换当前“${activeTimer.value.label || '倒计时'}”。`,
        confirmButtonText: '替换'
      })
    }
    timerBusy.value = true
    await store.startStandaloneTimer(normalizedSeconds, `做菜倒计时 · ${label}`)
    customMinutes.value = ''
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    timerBusy.value = false
  }
}

async function toggleStandaloneTimer() {
  if (!activeTimer.value || timerBusy.value) return
  timerBusy.value = true
  try {
    if (activeTimer.value.status === 'running') await store.pauseTimer()
    else await store.resumeTimer()
  } catch (error) {
    showFailToast(error.message || '倒计时操作失败')
  } finally {
    timerBusy.value = false
  }
}

async function cancelStandaloneTimer() {
  if (timerBusy.value) return
  timerBusy.value = true
  try {
    await store.cancelTimer()
  } catch (error) {
    showFailToast(error.message || '取消倒计时失败')
  } finally {
    timerBusy.value = false
  }
}

async function acknowledgeStandaloneTimer() {
  await cancelStandaloneTimer()
  timerPopupVisible.value = false
}

async function closeTimerPopup() {
  if (activeTimer.value?.status === 'completed') {
    await acknowledgeStandaloneTimer()
    return
  }
  timerPopupVisible.value = false
}

let cookingTimer = null

onMounted(() => {
  cookingTimer = window.setInterval(() => {
    if (store.state.activeCooking || store.state.activeTimer) store.getCookingState().catch(() => {})
  }, 1000)
  loadFridgeCount()
})

watch(() => store.state.selectedPlanId, () => {
  categoryId.value = 0
  loadFridgeCount()
})

watch([() => store.state.selectedPlanId, categoryId, keyword], scheduleSearch, { immediate: true })

onBeforeUnmount(() => {
  if (searchTimer) clearTimeout(searchTimer)
  if (cookingTimer) window.clearInterval(cookingTimer)
})
</script>

<template>
  <section class="page home-page">
    <header class="home-header">
      <div class="hero-stage">
        <div class="brand-center">
          <div class="brand-title-row">
            <h1>蓝味食笺</h1>
            <svg class="pot-icon" viewBox="0 0 42 38" fill="none" aria-hidden="true">
              <path d="M16 9C15.4 6.8 17 5.5 16.4 3.5" stroke="#C58B5B" stroke-width="1.6" stroke-linecap="round" />
              <path d="M21 8C20.4 5.8 22 4.5 21.4 2.5" stroke="#C58B5B" stroke-width="1.6" stroke-linecap="round" />
              <path d="M26 9.5C25.5 7.5 27 6.3 26.4 4.5" stroke="#C58B5B" stroke-width="1.5" stroke-linecap="round" />
              <circle cx="21" cy="13.5" r="2.2" fill="#E39759" stroke="#7A4C2C" stroke-width="1.6" />
              <path d="M11 19.5C11.5 15.5 15.5 14 21 14C26.5 14 30.5 15.5 31 19.5H11Z" fill="#E8A267" stroke="#7A4C2C" stroke-width="1.6" stroke-linejoin="round" />
              <path d="M7.5 21.5H10.5M31.5 21.5H34.5" stroke="#7A4C2C" stroke-width="2" stroke-linecap="round" />
              <path d="M10.5 19.5H31.5L30.2 28.5C29.7 31.4 27 33.5 23.8 33.5H18.2C15 33.5 12.3 31.4 11.8 28.5L10.5 19.5Z" fill="#D98348" stroke="#7A4C2C" stroke-width="1.6" stroke-linejoin="round" />
              <path d="M14 24.5H28" stroke="#F8D2A7" stroke-width="1.4" stroke-linecap="round" opacity="0.8" />
            </svg>
          </div>
          <button
            class="license-entry"
            :class="{ expired: license?.readOnly || license?.clockTampered }"
            type="button"
            @click="router.push('/license')"
          >
            <svg class="license-seal" viewBox="0 0 18 18" fill="none" aria-hidden="true">
              <circle cx="9" cy="9" r="7.5" fill="#DF8E49" />
              <path d="M5.7 9.2L7.9 11.4L12.5 6.8" stroke="#FFF9EE" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
            <span>{{ licenseText }}</span>
          </button>
        </div>
        <button
          class="cat-chef-trigger"
          type="button"
          title="点橘猫主厨看今日暖心签语"
          aria-label="点橘猫主厨看今日暖心签语"
          @click="toggleChefQuote"
        >
          <img class="cat-chef-art" :src="catChefImg" alt="橘猫主厨">
          <span class="cat-tap-hint" aria-hidden="true">喵?</span>
        </button>
      </div>

      <transition name="bubble-pop">
        <div v-if="chefQuoteVisible" class="chef-quote-bubble" role="status">
          <button class="chef-quote-copy" type="button" title="换一句暖心签语" @click="nextChefQuote">
            <strong>橘猫主厨今日签语 · 点我换一句</strong>
            <span>{{ chefQuote }}</span>
          </button>
          <button class="chef-quote-close" type="button" aria-label="收起签语" @click="chefQuoteVisible = false">
            <van-icon name="cross" size="13" />
          </button>
        </div>
      </transition>

      <svg class="header-wave" viewBox="0 0 390 16" preserveAspectRatio="none" aria-hidden="true">
        <path d="M0 9C65 3 130 14 195 9C260 4 325 13 390 8" fill="none" stroke="#DDBB98" stroke-width="1.5" stroke-linecap="round" />
      </svg>

      <div class="home-toolbar">
        <button class="plan-selector" type="button" @click="router.push('/plans')">
          <span>{{ currentPlan?.name || '方案一' }}</span>
          <svg class="caret-icon" viewBox="0 0 12 12" fill="none" aria-hidden="true">
            <path d="M3 4.5L6 8L9 4.5H3Z" fill="#7D4F2D" />
          </svg>
        </button>
        <div class="home-actions">
          <button class="data-button" type="button" title="下厨统计" aria-label="下厨统计" @click="router.push('/stats')">
            <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <rect x="5" y="4" width="14" height="16" rx="2.5" fill="#F8D9B4" stroke="#7E4F2C" stroke-width="1.7" />
              <path d="M9 9.5H15M9 13H15M9 16.5H12.5" stroke="#7E4F2C" stroke-width="1.6" stroke-linecap="round" />
            </svg>
          </button>
          <button class="data-button" :class="{ 'timer-active': hasRunningTimer }" type="button" title="做菜倒计时" aria-label="做菜倒计时" @click="openTimerPopup">
            <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <circle cx="12" cy="13" r="7" fill="#F8D9B4" stroke="#7E4F2C" stroke-width="1.7" />
              <path d="M9.5 3.8H14.5M12 13V9.5M12 13L14.8 14.6" stroke="#7E4F2C" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
          </button>
          <button class="data-button" type="button" title="管理分类" aria-label="管理分类" @click="router.push('/categories')">
            <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <rect x="4.5" y="5.5" width="15" height="14" rx="2.5" fill="#F8D9B4" stroke="#7E4F2C" stroke-width="1.7" />
              <path d="M8 3.8V7M16 3.8V7M4.5 9.8H19.5" stroke="#7E4F2C" stroke-width="1.6" stroke-linecap="round" />
              <path d="M9.5 14.3L11.2 16L14.8 12.4" stroke="#7E4F2C" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" />
            </svg>
          </button>
          <button class="data-button" type="button" title="使用指南" aria-label="使用指南" @click="router.push('/guide')">
            <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <path d="M12 4.5L14.2 9L19.2 9.7L15.6 13.2L16.5 18.2L12 15.8L7.5 18.2L8.4 13.2L4.8 9.7L9.8 9L12 4.5Z" fill="#F6C88F" stroke="#7E4F2C" stroke-width="1.6" stroke-linejoin="round" />
            </svg>
          </button>
          <button class="data-button" type="button" title="数据与分享" aria-label="数据与分享" @click="router.push('/data-share')">
            <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <circle cx="12" cy="12" r="3" fill="#FFF7EA" stroke="#7E4F2C" stroke-width="1.7" />
              <path d="M12 4.5V6.6M12 17.4V19.5M4.5 12H6.6M17.4 12H19.5M6.7 6.7L8.2 8.2M15.8 15.8L17.3 17.3M17.3 6.7L15.8 8.2M8.2 15.8L6.7 17.3" stroke="#7E4F2C" stroke-width="1.8" stroke-linecap="round" />
            </svg>
          </button>
        </div>
      </div>
    </header>

    <div class="home-content">
      <div class="search-wrap">
        <div class="home-search-box">
          <svg class="fish-icon" viewBox="0 0 28 20" fill="none" aria-hidden="true">
            <path d="M6.5 10C9.5 5 16.5 4.2 21 8.4L25.5 5.4V14.6L21 11.6C16.5 15.8 9.5 15 6.5 10Z" fill="#F5BC84" stroke="#85522E" stroke-width="1.5" stroke-linejoin="round" />
            <path d="M4.5 10C5.3 9 6 8.5 6.5 10C6 11.5 5.3 11 4.5 10Z" fill="#85522E" />
            <circle cx="11" cy="9.2" r="1.2" fill="#6F4120" />
            <path d="M14.5 7.8C15.5 9.2 15.5 10.8 14.5 12.2" stroke="#85522E" stroke-width="1.2" stroke-linecap="round" />
          </svg>
          <input
            v-model="keyword"
            class="home-search-input"
            type="search"
            placeholder="搜索菜名或食材"
            aria-label="搜索菜名或食材"
          >
          <button v-if="keyword" class="search-clear-btn" type="button" aria-label="清空搜索" @click="keyword = ''">
            <van-icon name="cross" size="13" />
          </button>
          <button class="search-submit-btn" type="button" aria-label="搜索" @click="runSearch">
            <svg viewBox="0 0 20 20" fill="none" aria-hidden="true">
              <circle cx="9" cy="9" r="5.2" stroke="#7E4F2C" stroke-width="1.8" />
              <path d="M13 13L16.5 16.5" stroke="#7E4F2C" stroke-width="1.9" stroke-linecap="round" />
            </svg>
          </button>
        </div>
      </div>

      <section class="feature-shortcuts" aria-label="厨房快捷功能">
        <button class="shortcut-card shortcut-fridge" type="button" @click="router.push('/fridge')">
          <div class="shortcut-head">
            <strong>我的冰箱</strong>
            <small>({{ fridgeItemCount }} 样食材)</small>
          </div>
          <img class="shortcut-art" :src="cardFridgeImg" alt="" aria-hidden="true">
        </button>
        <button class="shortcut-card shortcut-blindbox" type="button" @click="router.push('/blind-box')">
          <div class="shortcut-head">
            <strong>菜品盲盒</strong>
            <small>(今天吃什么)</small>
          </div>
          <img class="shortcut-art" :src="cardBlindboxImg" alt="" aria-hidden="true">
        </button>
        <button class="shortcut-card shortcut-banquet" type="button" @click="router.push('/banquet')">
          <div class="shortcut-head">
            <strong>聚餐配菜</strong>
            <small>(一键生成菜单)</small>
          </div>
          <img class="shortcut-art shortcut-art-wide" :src="cardBanquetImg" alt="" aria-hidden="true">
        </button>
      </section>

      <button v-if="standaloneTimer" class="standalone-timer-banner" type="button" @click="openTimerPopup">
        <span><van-icon name="clock-o" /> {{ activeTimer.label || '做菜倒计时' }}</span>
        <strong v-if="activeTimer.status === 'completed'">已完成</strong>
        <strong v-else>{{ formatRemaining(store.state.timerRemainingMillis) }}</strong>
        <van-icon name="arrow" />
      </button>

      <button v-if="activeCooking" class="cooking-banner" type="button" @click="router.push('/cooking')">
        <span>正在制作：《{{ activeCooking.recipeDetail?.recipe?.title || '菜谱' }}》</span>
        <strong v-if="store.state.activeTimer && store.state.activeTimer.status !== 'completed'">{{ formatRemaining(store.state.timerRemainingMillis) }}</strong>
        <van-icon name="arrow" />
      </button>

      <section class="recipe-browser">
        <aside class="category-column" role="tablist" aria-label="分类筛选" aria-orientation="vertical">
          <button class="category-chip" :class="{ active: categoryId === 0 }" type="button" @click="categoryId = 0">
            <span>全部</span>
            <svg v-if="categoryId === 0" class="paw-icon" viewBox="0 0 20 20" fill="none" aria-hidden="true">
              <ellipse cx="10" cy="12.8" rx="4.2" ry="3.3" fill="#DC8E4A" />
              <circle cx="5.2" cy="8.2" r="1.7" fill="#DC8E4A" />
              <circle cx="8.4" cy="5.8" r="1.7" fill="#DC8E4A" />
              <circle cx="11.9" cy="5.8" r="1.7" fill="#DC8E4A" />
              <circle cx="15" cy="8.2" r="1.7" fill="#DC8E4A" />
            </svg>
          </button>
          <button
            v-for="category in orderedCategories"
            :key="category.id"
            class="category-chip"
            :class="{ active: categoryId === category.id }"
            type="button"
            @click="categoryId = category.id"
          >
            <span>{{ category.name }}</span>
            <svg v-if="categoryId === category.id" class="paw-icon" viewBox="0 0 20 20" fill="none" aria-hidden="true">
              <ellipse cx="10" cy="12.8" rx="4.2" ry="3.3" fill="#DC8E4A" />
              <circle cx="5.2" cy="8.2" r="1.7" fill="#DC8E4A" />
              <circle cx="8.4" cy="5.8" r="1.7" fill="#DC8E4A" />
              <circle cx="11.9" cy="5.8" r="1.7" fill="#DC8E4A" />
              <circle cx="15" cy="8.2" r="1.7" fill="#DC8E4A" />
            </svg>
          </button>
        </aside>

        <div class="recipe-panel">
          <section v-if="recipes.length" class="recipe-list" aria-label="菜谱列表">
            <article
              v-for="recipe in recipes"
              :key="recipe.id"
              class="recipe-card"
              role="button"
              tabindex="0"
              @click="router.push(`/recipe/${recipe.id}`)"
              @keydown.enter="router.push(`/recipe/${recipe.id}`)"
            >
              <svg class="card-peeking-cat" viewBox="0 0 56 24" fill="none" aria-hidden="true">
                <path d="M12 22V13L15.5 3.5L23.5 9.5C26.5 8.8 29.5 8.8 32.5 9.5L40.5 3.5L44 13V22" fill="#FFFDF7" stroke="#CFA986" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" />
                <circle cx="22.5" cy="15.2" r="1.3" fill="#A87E5B" />
                <circle cx="33.5" cy="15.2" r="1.3" fill="#A87E5B" />
                <path d="M26.2 16.5C27 17.4 28 17.4 28 16.2C28 17.4 29 17.4 29.8 16.5" stroke="#A87E5B" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round" />
                <path d="M7.5 15.5H13.5M6.5 18.5H13M42.5 15.5H48.5M43 18.5H49.5" stroke="#CFA986" stroke-width="1.2" stroke-linecap="round" />
              </svg>

              <div class="recipe-thumb-frame">
                <img class="recipe-cover-image" :src="getRecipeCoverUrl(recipe)" :alt="recipe.title">
              </div>

              <div class="recipe-copy">
                <h2>{{ recipe.title }}</h2>
                <p class="recipe-subtitle">{{ recipeSubtitle(recipe) }}</p>
                <div class="recipe-pills">
                  <span v-if="recipe.cookTime" class="meta-pill">
                    <van-icon name="clock-o" />{{ recipe.cookTime }}分钟
                  </span>
                  <span class="meta-pill">
                    <span class="level-bars" aria-hidden="true">
                      <i :class="{ lit: difficultyLevel(recipe.difficulty) >= 1 }"></i>
                      <i :class="{ lit: difficultyLevel(recipe.difficulty) >= 2 }"></i>
                      <i :class="{ lit: difficultyLevel(recipe.difficulty) >= 3 }"></i>
                    </span>
                    {{ difficultyLabel(recipe.difficulty) }}
                  </span>
                  <span v-if="recipe.cookCount > 0" class="meta-pill meta-pill-warm">
                    做过 {{ recipe.cookCount }} 次
                  </span>
                  <span v-else class="meta-pill meta-pill-tag">
                    {{ categoryName(recipe.categoryId) }}
                  </span>
                </div>
              </div>
            </article>
          </section>
          <section v-else class="empty-state-wrap">
            <van-loading v-if="searching" class="empty-loading" size="24" vertical>正在翻找菜谱</van-loading>
            <CatEmptyState
              v-else
              compact
              :title="keyword ? '没有找到匹配的菜谱' : '还没有菜谱'"
              :description="keyword ? '换个关键词试试，或新建一道拿手菜' : '点击右下角，记下第一道温暖好味道'"
            />
          </section>
        </div>
      </section>
    </div>

    <div class="recipe-create-actions">
      <button class="fab-pill fab-paste" type="button" @click="openSmartPasteRecipeEditor">
        <van-icon name="description-o" size="15" />
        <span>粘贴识别</span>
      </button>
      <button class="fab-pill fab-create" type="button" @click="openRecipeEditor">
        <van-icon name="plus" size="15" />
        <span>新建菜谱</span>
      </button>
    </div>

    <van-popup v-model:show="timerPopupVisible" position="right" class="timer-popup" :close-on-click-overlay="false" :style="{ width: '100%', height: '100%' }">
      <section class="timer-sheet safe-area-bottom">
        <header class="timer-sheet-header">
          <div><van-icon name="clock-o" size="21" /><h2>做菜倒计时</h2></div>
          <button type="button" aria-label="关闭倒计时" @click="closeTimerPopup"><van-icon name="cross" size="20" /></button>
        </header>
        <template v-if="activeTimer && activeTimer.status !== 'completed'">
          <p class="timer-label">{{ activeTimer.label || '做菜倒计时' }}</p>
          <strong class="timer-clock">{{ formatRemaining(store.state.timerRemainingMillis) }}</strong>
          <div class="timer-controls">
            <van-button block type="primary" :loading="timerBusy" @click="toggleStandaloneTimer">{{ activeTimer.status === 'running' ? '暂停' : '继续' }}</van-button>
            <van-button block plain type="primary" :disabled="timerBusy" @click="cancelStandaloneTimer">取消</van-button>
          </div>
        </template>
        <template v-else-if="activeTimer?.status === 'completed'">
          <p class="timer-complete">【{{ activeTimer.label || '做菜倒计时' }}】已完成</p>
          <van-button block type="primary" :loading="timerBusy" @click="acknowledgeStandaloneTimer">知道了</van-button>
        </template>
        <template v-else>
          <p class="timer-intro">选择预设时长，或输入自定义分钟数后开始计时。</p>
          <div class="timer-presets">
            <van-button v-for="preset in timerPresets" :key="preset.durationSeconds" plain type="primary" :disabled="timerBusy" @click="startStandaloneTimer(preset.durationSeconds, preset.label)">{{ preset.label }}</van-button>
          </div>
          <van-field v-model="customMinutes" type="number" inputmode="numeric" label="自定义" placeholder="输入 1 至 1440 分钟" />
          <van-button block type="primary" :loading="timerBusy" @click="startStandaloneTimer(Number(customMinutes) * 60, `${customMinutes} 分钟`)">开始自定义计时</van-button>
        </template>
      </section>
    </van-popup>
  </section>
</template>

<style scoped>
.home-page {
  padding-top: 0;
  background: var(--page-background);
}

.home-header {
  position: relative;
  padding: 12px 16px 8px;
  background: linear-gradient(180deg, #fde8c8 0%, #fdf1dc 66%, #fff7ea 100%);
}

.hero-stage {
  position: relative;
  display: flex;
  min-height: 92px;
  align-items: center;
  justify-content: center;
  padding: 6px 0 4px;
}

.cat-chef-trigger {
  position: absolute;
  left: 0;
  bottom: -10px;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: pointer;
  outline: none;
  -webkit-tap-highlight-color: transparent;
}

.cat-chef-art {
  display: block;
  width: 96px;
  height: auto;
  max-height: 98px;
  object-fit: contain;
  pointer-events: none;
  user-select: none;
}

.cat-tap-hint {
  position: absolute;
  top: 4px;
  right: -6px;
  padding: 1px 6px;
  border: 1px solid #d9b187;
  border-radius: 999px;
  background: #fff9ef;
  color: #8b542b;
  font-size: 10px;
  font-weight: 700;
  box-shadow: 0 2px 5px rgba(154, 102, 53, 0.14);
}

.chef-quote-bubble {
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 8px 0 6px;
  padding: 10px 11px 10px 13px;
  border: 1.5px solid #dab690;
  border-radius: 14px;
  background: #fffcf5;
  box-shadow: 0 4px 12px rgba(154, 102, 53, 0.12);
  z-index: 5;
}

.chef-quote-bubble::before {
  content: "";
  position: absolute;
  top: -7px;
  left: 40px;
  width: 11px;
  height: 11px;
  transform: rotate(45deg);
  border-top: 1.5px solid #dab690;
  border-left: 1.5px solid #dab690;
  background: #fffcf5;
}

.chef-quote-copy {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 3px;
  padding: 0;
  border: 0;
  background: transparent;
  text-align: left;
}

.chef-quote-copy strong {
  color: #b4692c;
  font-size: 11px;
  font-weight: 700;
}

.chef-quote-copy span {
  color: #543722;
  font-size: 12.5px;
  line-height: 1.55;
}

.chef-quote-close {
  display: inline-flex;
  width: 22px;
  height: 22px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: #fae8d0;
  color: #7e4f2c;
}

.bubble-pop-enter-active,
.bubble-pop-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.bubble-pop-enter-from,
.bubble-pop-leave-to {
  opacity: 0;
  transform: translateY(-6px) scale(0.97);
}

.brand-center {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-left: 34px;
  z-index: 3;
}

.brand-title-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.brand-title-row h1 {
  margin: 0;
  color: #53341f;
  font-size: 27px;
  font-weight: 800;
  letter-spacing: 3px;
  line-height: 1.15;
  text-shadow: 0 1px 0 rgba(255, 250, 240, 0.9);
}

.pot-icon {
  width: 34px;
  height: 31px;
  flex-shrink: 0;
  margin-top: -2px;
}

.license-entry {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-top: 8px;
  padding: 4px 12px 4px 7px;
  border: 1.5px solid #dab691;
  border-radius: 999px;
  background: #fdebd1;
  color: #794d2c;
  font-size: 12px;
  font-weight: 600;
  box-shadow: 0 2px 6px rgba(154, 102, 53, 0.1);
}

.license-entry.expired {
  border-color: #d69887;
  background: #fce6dc;
  color: #a64a38;
}

.license-seal {
  width: 16px;
  height: 16px;
  flex-shrink: 0;
}

.header-wave {
  display: block;
  width: calc(100% + 32px);
  height: 14px;
  margin: -2px -16px 4px;
  pointer-events: none;
}

.home-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 4px;
}

.plan-selector {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 36px;
  max-width: 136px;
  padding: 0 13px;
  border: 1.5px solid #dab793;
  border-radius: 12px;
  background: #fbf0de;
  color: #553722;
  font-size: 14px;
  font-weight: 600;
  box-shadow: 0 2px 5px rgba(154, 102, 53, 0.08);
}

.plan-selector span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.caret-icon {
  width: 11px;
  height: 11px;
  flex-shrink: 0;
}

.home-actions {
  display: flex;
  align-items: center;
  gap: 7px;
}

.data-button {
  display: inline-flex;
  width: 36px;
  height: 36px;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 1.5px solid #d8b38e;
  border-radius: 11px;
  background: #fcead1;
  color: #7e4f2c;
  box-shadow: 0 2px 5px rgba(154, 102, 53, 0.08);
}

.data-button svg {
  width: 20px;
  height: 20px;
}

.data-button.timer-active {
  border-color: var(--brand-color);
  background: #f9d7ad;
  box-shadow: 0 0 0 2px rgba(220, 142, 74, 0.22);
}

.home-content {
  padding-bottom: 132px;
}

.search-wrap {
  padding: 6px 16px 12px;
}

.home-search-box {
  display: flex;
  height: 44px;
  align-items: center;
  gap: 8px;
  padding: 4px 5px 4px 12px;
  border: 1.5px solid #dab793;
  border-radius: 14px;
  background: #fffdf8;
  box-shadow: 0 2px 8px rgba(145, 95, 45, 0.06);
}

.fish-icon {
  width: 24px;
  height: 18px;
  flex-shrink: 0;
}

.home-search-input {
  min-width: 0;
  flex: 1;
  border: 0;
  background: transparent;
  color: var(--text-primary);
  font-size: 14px;
  outline: none;
}

.home-search-input::placeholder {
  color: #a6866a;
}

.search-clear-btn {
  display: inline-flex;
  width: 22px;
  height: 22px;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: #f3e0c8;
  color: #7d5232;
}

.search-submit-btn {
  display: inline-flex;
  width: 38px;
  height: 34px;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 0;
  border-radius: 10px;
  background: #f7d9b4;
}

.search-submit-btn svg {
  width: 18px;
  height: 18px;
}

.feature-shortcuts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 9px;
  margin: 0 16px 14px;
}

.shortcut-card {
  position: relative;
  display: flex;
  min-height: 114px;
  flex-direction: column;
  justify-content: space-between;
  align-items: center;
  overflow: hidden;
  padding: 10px 6px 6px;
  border: 1.5px solid #dab690;
  border-radius: 16px;
  background: linear-gradient(180deg, #fdf3e1 0%, #fce6c5 100%);
  text-align: center;
  box-shadow: 0 3px 10px rgba(154, 102, 53, 0.09);
}

.shortcut-head {
  z-index: 2;
  width: 100%;
}

.shortcut-head strong {
  display: block;
  color: #4f3320;
  font-size: 14px;
  font-weight: 700;
  line-height: 1.25;
}

.shortcut-head small {
  display: block;
  margin-top: 2px;
  overflow: hidden;
  color: #825d3e;
  font-size: 10.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.shortcut-art {
  width: 68px;
  height: 58px;
  margin-top: 4px;
  object-fit: contain;
  mix-blend-mode: multiply;
  pointer-events: none;
  user-select: none;
}

.shortcut-art-wide {
  width: 86px;
  height: 58px;
}

.cooking-banner,
.standalone-timer-banner {
  display: flex;
  width: calc(100% - 32px);
  min-height: 42px;
  margin: 0 16px 12px;
  padding: 0 13px;
  align-items: center;
  gap: 8px;
  border: 1.5px solid #dab690;
  border-radius: 13px;
  background: var(--brand-soft);
  color: var(--text-primary);
  text-align: left;
  box-shadow: 0 2px 6px rgba(154, 102, 53, 0.07);
}

.standalone-timer-banner span,
.cooking-banner span {
  display: inline-flex;
  min-width: 0;
  flex: 1;
  align-items: center;
  gap: 6px;
  overflow: hidden;
  font-size: 13px;
  font-weight: 500;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.standalone-timer-banner strong,
.cooking-banner strong {
  color: var(--brand-dark);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 13.5px;
}

.recipe-browser {
  display: grid;
  grid-template-columns: 100px minmax(0, 1fr);
  gap: 10px;
  align-items: start;
  padding: 4px 16px 0 0;
}

.category-column {
  position: sticky;
  top: 8px;
  display: flex;
  max-height: calc(100vh - 150px);
  flex-direction: column;
  gap: 8px;
  overflow-y: auto;
  padding: 8px 6px 16px 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  scrollbar-width: none;
}

.category-column::-webkit-scrollbar {
  display: none;
}

.category-chip {
  display: flex;
  width: calc(100% - 4px);
  min-height: 38px;
  align-items: center;
  justify-content: space-between;
  gap: 3px;
  padding: 7px 7px 7px 10px;
  border: 1px dashed rgba(216, 180, 144, 0.58);
  border-left: 0;
  border-radius: 0 12px 12px 0;
  background: rgba(255, 253, 247, 0.56);
  color: #78583c;
  font-size: 12.5px;
  font-weight: 600;
  line-height: 1.3;
  text-align: left;
  word-break: break-word;
  transition: all 0.18s ease;
}

.category-chip:not(.active):hover {
  background: rgba(255, 251, 242, 0.85);
}

.category-chip.active {
  transform: translateX(4px);
  border: 1px solid #d8a878;
  border-left: 3.5px solid #dc8e4a;
  background: rgba(232, 154, 84, 0.2);
  color: #a65218;
  font-weight: 700;
  box-shadow: 0 2px 7px rgba(176, 118, 66, 0.14);
}

.paw-icon {
  width: 14px;
  height: 14px;
  flex-shrink: 0;
}

.recipe-panel {
  min-width: 0;
}

.recipe-list {
  min-width: 0;
  padding-top: 8px;
}

.recipe-card {
  position: relative;
  display: flex;
  min-height: 106px;
  margin-bottom: 18px;
  padding: 11px;
  gap: 11px;
  overflow: visible;
  border: 1.5px solid #dcb996;
  border-radius: 17px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.card-peeking-cat {
  position: absolute;
  top: -15px;
  right: 12px;
  width: 48px;
  height: 21px;
  pointer-events: none;
}

.recipe-thumb-frame {
  width: 82px;
  min-width: 82px;
  height: 82px;
  overflow: hidden;
  border: 1.5px solid #ebd3b8;
  border-radius: 12px;
  background: #f9ebd6;
}

.recipe-cover-image {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.recipe-copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  padding: 2px 0 0;
}

.recipe-copy h2 {
  margin: 0;
  overflow: hidden;
  color: var(--text-primary);
  font-size: 16.5px;
  font-weight: 700;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recipe-subtitle {
  margin: 5px 0 0;
  overflow: hidden;
  color: var(--text-secondary);
  font-size: 12px;
  line-height: 1.4;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recipe-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: auto;
  padding-top: 8px;
}

.meta-pill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 3px 7px;
  border-radius: 8px;
  background: #fbebd6;
  color: #84552f;
  font-size: 11px;
  font-weight: 500;
  line-height: 1.2;
}

.meta-pill-warm {
  background: #f7dfc1;
  color: #9e5a24;
  font-weight: 600;
}

.meta-pill-tag {
  background: #f5ebdc;
  color: #856347;
}

.level-bars {
  display: inline-flex;
  align-items: flex-end;
  gap: 1.5px;
  height: 10px;
}

.level-bars i {
  display: block;
  width: 2.5px;
  border-radius: 1px;
  background: #dfc3a4;
}

.level-bars i:nth-child(1) { height: 4px; }
.level-bars i:nth-child(2) { height: 7px; }
.level-bars i:nth-child(3) { height: 10px; }
.level-bars i.lit { background: #dc8e4a; }

.empty-state-wrap {
  padding: 20px 8px;
}

.empty-loading {
  padding: 46px 12px;
}

.recipe-create-actions {
  position: fixed;
  right: 16px;
  bottom: max(20px, calc(env(safe-area-inset-bottom) + 14px));
  z-index: 15;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 9px;
}

.fab-pill {
  display: inline-flex;
  min-width: 108px;
  height: 37px;
  align-items: center;
  justify-content: center;
  gap: 5px;
  padding: 0 14px;
  border: 1.5px solid #c57835;
  border-radius: 999px;
  color: #ffffff;
  font-size: 13.5px;
  font-weight: 700;
  letter-spacing: 0.4px;
  box-shadow: 0 4px 12px rgba(182, 108, 42, 0.3);
}

.fab-paste {
  background: linear-gradient(180deg, #e8a25f 0%, #db8b44 100%);
}

.fab-create {
  background: linear-gradient(180deg, #e59952 0%, #d37f38 100%);
}

.timer-sheet {
  display: flex;
  min-height: 100dvh;
  flex-direction: column;
  padding: max(20px, env(safe-area-inset-top)) 20px max(20px, calc(env(safe-area-inset-bottom) + 12px));
  background: var(--page-background);
}

.timer-sheet-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.timer-sheet-header > div {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--brand-color);
}

.timer-sheet-header h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 18px;
}

.timer-sheet-header button {
  display: inline-flex;
  width: 36px;
  height: 36px;
  align-items: center;
  justify-content: center;
  border: 0;
  border-radius: 50%;
  background: var(--brand-soft);
  color: var(--text-secondary);
}

.timer-intro {
  margin: auto 0 18px;
  color: var(--text-secondary);
  font-size: 14px;
  line-height: 1.6;
  text-align: center;
}

.timer-presets {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  margin-bottom: 14px;
}

.timer-presets :deep(.van-button) {
  height: 38px;
  padding: 0 4px;
  border-radius: 10px;
  font-size: 13px;
}

.timer-sheet :deep(.van-field) {
  margin: 0 0 12px;
  padding: 10px 12px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 12px;
  background: var(--card-background);
}

.timer-sheet :deep(.van-button--primary) {
  min-height: 44px;
  border-radius: 22px;
}

.timer-label {
  margin: auto 0 0;
  overflow: hidden;
  color: var(--text-secondary);
  font-size: 15px;
  text-align: center;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.timer-clock {
  display: block;
  margin: 10px 0 auto;
  color: var(--text-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 56px;
  letter-spacing: 1px;
  text-align: center;
}

.timer-controls {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.timer-complete {
  margin: auto 0 18px;
  color: var(--wood-color);
  font-size: 18px;
  text-align: center;
}

@media (min-width: 560px) {
  .home-page {
    max-width: 460px;
    margin: 0 auto;
    border-left: 1px solid var(--hairline-soft);
    border-right: 1px solid var(--hairline-soft);
    box-shadow: 0 8px 32px rgba(140, 90, 44, 0.1);
  }

  .recipe-create-actions {
    right: max(16px, calc(50% - 214px));
  }
}
</style>
