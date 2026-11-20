<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { showConfirmDialog, showFailToast } from 'vant'
import { useRouter } from 'vue-router'
import { imageUrl } from '../utils/bridge'
import { useAppStore } from '../stores/app'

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
      <h1>蓝味食笺</h1>
      <button class="license-entry" :class="{ expired: license?.readOnly || license?.clockTampered }" type="button" @click="router.push('/license')"><van-icon name="shield-o" />{{ licenseText }}</button>
      <div class="home-toolbar">
        <button class="plan-selector" type="button" @click="router.push('/plans')">
          <span>{{ currentPlan?.name || '方案一' }}</span>
          <van-icon name="arrow-down" size="12" />
        </button>
        <div class="home-actions">
          <button class="data-button" type="button" title="下厨统计" aria-label="下厨统计" @click="router.push('/stats')">
            <van-icon name="bar-chart-o" size="21" />
          </button>
          <button class="data-button" :class="{ 'timer-active': hasRunningTimer }" type="button" title="做菜倒计时" aria-label="做菜倒计时" @click="openTimerPopup">
            <van-icon name="clock-o" size="21" />
          </button>
          <button class="data-button" type="button" title="管理分类" aria-label="管理分类" @click="router.push('/categories')">
            <van-icon name="apps-o" size="21" />
          </button>
          <button class="data-button" type="button" title="使用指南" aria-label="使用指南" @click="router.push('/guide')">
            <van-icon name="question-o" size="21" />
          </button>
          <button class="data-button" type="button" title="数据与分享" aria-label="数据与分享" @click="router.push('/data-share')">
            <van-icon name="share-o" size="21" />
          </button>
        </div>
      </div>
    </header>

    <div class="home-content">
      <van-search v-model="keyword" shape="round" placeholder="搜索菜名或食材" />
      <section class="feature-shortcuts" aria-label="厨房快捷功能">
        <button type="button" @click="router.push('/fridge')"><van-icon name="balance-o" /><span>我的冰箱<small>{{ fridgeItemCount }} 样食材</small></span><van-icon name="arrow" /></button>
        <button type="button" @click="router.push('/blind-box')"><van-icon name="gift-o" /><span>菜品盲盒<small>今天吃什么</small></span><van-icon name="arrow" /></button>
        <button type="button" @click="router.push('/banquet')"><van-icon name="friends-o" /><span>聚餐配菜<small>一键生成菜单</small></span><van-icon name="arrow" /></button>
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
          <button class="category-chip" :class="{ active: categoryId === 0 }" type="button" @click="categoryId = 0">全部</button>
          <button
            v-for="category in orderedCategories"
            :key="category.id"
            class="category-chip"
            :class="{ active: categoryId === category.id }"
            type="button"
            @click="categoryId = category.id"
          >
            {{ category.name }}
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
              <img v-if="recipe.coverImage" class="recipe-cover-image" :src="imageUrl(recipe.coverImage)" :alt="recipe.title">
              <div v-else class="recipe-cover-placeholder" aria-hidden="true">
                <span class="utensil-icon">餐</span>
              </div>
              <div class="recipe-copy">
                <h2>{{ recipe.title }}</h2>
                <div class="recipe-tags">
                  <span>{{ categoryName(recipe.categoryId) }}</span>
                </div>
                <div class="recipe-meta">
                  <span v-if="recipe.cookTime"><van-icon name="clock-o" />{{ recipe.cookTime }} 分钟</span>
                  <span><van-icon name="star-o" />{{ difficultyLabel(recipe.difficulty) }}</span>
                  <span v-if="recipe.cookCount > 0" class="cook-count-badge"><van-icon name="fire-o" />做过 {{ recipe.cookCount }} 次</span>
                </div>
              </div>
            </article>
          </section>
          <section v-else class="empty-state">
            <van-loading v-if="searching" size="24" />
            <template v-else>
              <h2>{{ keyword ? '没有找到匹配的菜谱' : '还没有菜谱' }}</h2>
              <p>{{ keyword ? '换一个关键词试试' : '从第一道菜开始记录吧' }}</p>
            </template>
          </section>
        </div>
      </section>
    </div>

    <div class="recipe-create-actions">
      <button class="smart-paste-shortcut" type="button" @click="openSmartPasteRecipeEditor"><van-icon name="description-o" />粘贴识别</button>
      <van-button class="create-recipe" round type="primary" icon="plus" @click="openRecipeEditor">新建菜谱</van-button>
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
  background: var(--page-background);
}

.home-header {
  padding: 16px 20px 10px;
}

.home-header h1 {
  margin: 0;
  color: var(--text-primary);
  font-family: "Songti SC", "STSong", serif;
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 2px;
  text-align: center;
}

.license-entry { display: flex; align-items: center; gap: 5px; margin: 10px auto 0; padding: 5px 10px; border: 0; border-radius: 14px; background: var(--brand-soft); color: var(--brand-color); font-size: 12px; }
.license-entry.expired { background: var(--wood-soft); color: #9a714c; }

.home-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 18px;
}

.home-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.plan-selector,
.data-button,
.category-chip {
  border: 0;
  background: transparent;
}

.plan-selector {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-height: 34px;
  padding: 0 13px;
  border-radius: 20px;
  background: var(--brand-soft);
  color: var(--text-primary);
  font-size: 14px;
}

.data-button {
  display: inline-flex;
  width: 34px;
  height: 34px;
  align-items: center;
  justify-content: center;
  color: var(--brand-color);
}

.data-button.timer-active {
  border-radius: 50%;
  background: var(--brand-soft);
}

.home-content {
  padding-bottom: 86px;
}

.feature-shortcuts { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin: 4px 20px 12px; }
.feature-shortcuts button { display: grid; min-height: 68px; grid-template-columns: 18px minmax(0, 1fr); gap: 5px; align-items: center; padding: 9px; border: 1px solid var(--hairline-border); border-radius: 12px; background: var(--card-background); color: var(--brand-color); text-align: left; }
.feature-shortcuts button > .van-icon:last-child { display: none; }.feature-shortcuts span { min-width: 0; color: var(--text-primary); font-size: 13px; }.feature-shortcuts small { display: block; margin-top: 3px; overflow: hidden; color: var(--text-secondary); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }

.cooking-banner {
  display: flex;
  width: calc(100% - 40px);
  min-height: 42px;
  margin: 2px 20px 10px;
  padding: 0 12px;
  align-items: center;
  gap: 8px;
  border: 1px solid #d9e4e7;
  border-radius: 12px;
  background: var(--brand-soft);
  color: var(--text-primary);
  text-align: left;
}

.standalone-timer-banner {
  display: flex;
  width: calc(100% - 40px);
  min-height: 42px;
  margin: 2px 20px 10px;
  padding: 0 12px;
  align-items: center;
  gap: 8px;
  border: 1px solid #d9e4e7;
  border-radius: 12px;
  background: var(--brand-soft);
  color: var(--text-primary);
  text-align: left;
}

.standalone-timer-banner span { display: inline-flex; min-width: 0; flex: 1; align-items: center; gap: 6px; overflow: hidden; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.standalone-timer-banner strong { color: var(--brand-color); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 14px; }

.cooking-banner span {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cooking-banner strong {
  color: var(--brand-color);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 13px;
}


.recipe-browser {
  display: grid;
  grid-template-columns: 88px minmax(0, 1fr);
  gap: 12px;
  align-items: start;
  padding: 7px 20px 0;
}

.category-column {
  position: sticky;
  top: 8px;
  display: flex;
  max-height: calc(100vh - 170px);
  flex-direction: column;
  gap: 8px;
  overflow-y: auto;
  padding-bottom: 12px;
  scrollbar-width: none;
}

.category-column::-webkit-scrollbar { display: none; }

.category-chip {
  width: 100%;
  min-height: 38px;
  padding: 6px 8px;
  border: 1px solid var(--hairline-border);
  border-radius: 10px;
  background: var(--card-background);
  color: var(--text-secondary);
  font-size: 14px;
  line-height: 1.35;
  text-align: center;
  word-break: break-word;
}

.category-chip.active {
  border-color: var(--brand-color);
  background: var(--brand-color);
  color: #ffffff;
}

.recipe-list {
  min-width: 0;
}

.recipe-card {
  display: flex;
  min-height: 112px;
  margin-bottom: 14px;
  padding: 12px;
  gap: 12px;
  overflow: hidden;
  border: 1px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.recipe-panel { min-width: 0; }

.recipe-panel .empty-state { padding: 46px 12px; }

.recipe-cover-image,
.recipe-cover-placeholder {
  width: 88px;
  min-width: 88px;
  height: 88px;
  border-radius: 10px;
  object-fit: cover;
}

.recipe-cover-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: linear-gradient(145deg, #eef3f5, #e1ebee);
  color: var(--brand-color);
}

.utensil-icon {
  display: flex;
  width: 31px;
  height: 31px;
  align-items: center;
  justify-content: center;
  border: 1px solid currentColor;
  border-radius: 50%;
  font-family: "Songti SC", serif;
  font-size: 15px;
}

.recipe-copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  padding: 2px 0;
}

.recipe-copy h2 {
  margin: 0;
  overflow: hidden;
  color: var(--text-primary);
  font-size: 16px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recipe-tags {
  display: flex;
  flex-wrap: wrap;
  margin-top: 8px;
}

.recipe-tags span {
  padding: 3px 7px;
  border-radius: 10px;
  background: var(--wood-soft);
  color: #9a714c;
  font-size: 12px;
}

.recipe-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: auto;
  color: var(--text-secondary);
  font-size: 12px;
}

.recipe-meta span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.recipe-meta .cook-count-badge {
  padding: 3px 6px;
  border-radius: 10px;
  background: var(--wood-soft);
  color: #9a714c;
}

.recipe-create-actions {
  position: fixed;
  right: 20px;
  bottom: max(24px, calc(env(safe-area-inset-bottom) + 14px));
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 8px;
}

.create-recipe {
  min-width: 112px;
  box-shadow: 0 2px 10px rgba(44, 51, 56, 0.08);
}

.smart-paste-shortcut { display: inline-flex; min-height: 38px; align-items: center; gap: 4px; padding: 0 10px; border: 1px solid var(--hairline-border); border-radius: 19px; background: var(--card-background); color: var(--brand-color); font-size: 12px; box-shadow: var(--card-shadow); }

.timer-sheet { display: flex; min-height: 100dvh; flex-direction: column; padding: max(20px, env(safe-area-inset-top)) 20px max(20px, calc(env(safe-area-inset-bottom) + 12px)); background: var(--page-background); }
.timer-sheet-header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.timer-sheet-header > div { display: flex; align-items: center; gap: 8px; color: var(--brand-color); }
.timer-sheet-header h2 { margin: 0; color: var(--text-primary); font-size: 18px; }
.timer-sheet-header button { display: inline-flex; width: 36px; height: 36px; align-items: center; justify-content: center; border: 0; border-radius: 50%; background: var(--page-background); color: var(--text-secondary); }
.timer-intro { margin: auto 0 18px; color: var(--text-secondary); font-size: 14px; line-height: 1.6; text-align: center; }
.timer-presets { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 8px; margin-bottom: 14px; }
.timer-presets :deep(.van-button) { height: 38px; padding: 0 4px; border-radius: 10px; font-size: 13px; }
.timer-sheet :deep(.van-field) { margin: 0 0 12px; padding: 10px 12px; border: 1px solid var(--hairline-border); border-radius: 10px; background: var(--page-background); }
.timer-sheet :deep(.van-button--primary) { min-height: 44px; border-color: var(--brand-color); border-radius: 22px; background: var(--brand-color); color: #ffffff; }
.timer-sheet :deep(.van-button--primary.van-button--plain) { background: #ffffff; color: var(--brand-color); }
.timer-label { margin: auto 0 0; overflow: hidden; color: var(--text-secondary); font-size: 15px; text-align: center; text-overflow: ellipsis; white-space: nowrap; }
.timer-clock { display: block; margin: 10px 0 auto; color: var(--text-primary); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 56px; letter-spacing: 1px; text-align: center; }
.timer-controls { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.timer-complete { margin: auto 0 18px; color: #9a714c; font-size: 18px; text-align: center; }

</style>
