<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { showConfirmDialog, showFailToast, showToast } from 'vant'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { imageUrl } from '../utils/bridge'
import { catChefImg } from '../utils/illustrations'
import { getFinishCookingQuote, getStartCookingQuote } from '../utils/warmQuotes'
import { useAppStore } from '../stores/app'
import JournalNavBar from '../components/JournalNavBar.vue'

const router = useRouter()
const store = useAppStore()
const loading = ref(true)
const savingProgress = ref(false)
const finishDialogVisible = ref(false)
const celebrationVisible = ref(false)
const celebrationQuote = ref('')
const celebrationRecipeTitle = ref('')
const celebrationCount = ref(1)
const celebrationTargetRoute = ref('/')
const recordCount = ref(true)
const reviewNote = ref('')
const finishing = ref(false)
const startCookingQuote = ref('')
const quoteVisible = ref(true)

const cooking = computed(() => store.state.activeCooking)
const detail = computed(() => cooking.value?.recipeDetail || null)
const recipe = computed(() => detail.value?.recipe || null)
const checkedIngredientIds = computed(() => cooking.value?.checkedIngredientIds || [])
const completedStepIds = computed(() => cooking.value?.completedStepIds || [])
const activeTimer = computed(() => store.state.activeTimer)
const hasActiveTimer = computed(() => activeTimer.value && activeTimer.value.status !== 'completed')
const hasTimerNotice = computed(() => Boolean(activeTimer.value))

const totalIngredients = computed(() => detail.value?.ingredients?.length || 0)
const totalSteps = computed(() => detail.value?.steps?.length || 0)
const doneIngredientsCount = computed(() => {
  const validIds = new Set((detail.value?.ingredients || []).map((item) => Number(item.id)))
  return checkedIngredientIds.value.filter((id) => validIds.has(Number(id))).length
})
const doneStepsCount = computed(() => {
  const validIds = new Set((detail.value?.steps || []).map((item) => Number(item.id)))
  return completedStepIds.value.filter((id) => validIds.has(Number(id))).length
})
const cookingProgressPercent = computed(() => {
  const total = totalIngredients.value + totalSteps.value
  if (!total) return 0
  return Math.min(100, Math.round((doneIngredientsCount.value + doneStepsCount.value) / total * 100))
})
const timerProgressPercent = computed(() => {
  const durationMillis = Number(activeTimer.value?.durationSeconds || 0) * 1000
  if (!durationMillis) return 0
  const remaining = Math.max(0, Number(store.state.timerRemainingMillis || 0))
  return Math.min(100, Math.max(0, Math.round((durationMillis - remaining) / durationMillis * 100)))
})

let stateTimer = null

function includesId(ids, id) {
  return ids.map(Number).includes(Number(id))
}

function formatClock(milliseconds) {
  const totalSeconds = Math.max(0, Math.ceil(Number(milliseconds || 0) / 1000))
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  const minuteText = String(minutes).padStart(2, '0')
  const secondText = String(seconds).padStart(2, '0')
  return hours ? `${String(hours).padStart(2, '0')}:${minuteText}:${secondText}` : `${minuteText}:${secondText}`
}

function formatPreset(seconds) {
  const total = Number(seconds || 0)
  const minutes = Math.floor(total / 60)
  const remain = total % 60
  if (!minutes) return `${remain} 秒`
  return remain ? `${minutes} 分 ${remain} 秒` : `${minutes} 分钟`
}

function refreshQuote() {
  let next = getStartCookingQuote()
  if (next === startCookingQuote.value) next = getStartCookingQuote()
  startCookingQuote.value = next
}

async function refreshCooking() {
  try {
    const payload = await store.getCookingState()
    if (!payload.session && !celebrationVisible.value) router.replace('/')
  } catch (error) {
    showFailToast(error.message || '读取制作状态失败')
  }
}

async function saveProgress(ingredients, steps) {
  if (savingProgress.value) return
  savingProgress.value = true
  try {
    await store.updateCookingProgress(ingredients, steps)
  } catch (error) {
    showFailToast(error.message || '保存进度失败')
  } finally {
    savingProgress.value = false
  }
}

function toggleIngredient(id) {
  const next = checkedIngredientIds.value.slice()
  const index = next.map(Number).indexOf(Number(id))
  if (index >= 0) next.splice(index, 1)
  else next.push(id)
  saveProgress(next, completedStepIds.value)
}

function toggleStep(id) {
  const next = completedStepIds.value.slice()
  const index = next.map(Number).indexOf(Number(id))
  if (index >= 0) next.splice(index, 1)
  else next.push(id)
  saveProgress(checkedIngredientIds.value, next)
}

async function startStepTimer(step) {
  if (!recipe.value || !step.timerSeconds) return
  try {
    if (!store.state.timerPermissions?.notificationGranted || !store.state.timerPermissions?.exactAlarmGranted) {
      await showConfirmDialog({ title: '需要计时权限', message: '启动倒计时需要通知与精确闹钟权限，请在系统设置中授权。', confirmButtonText: '去授权' })
      await store.requestTimerPermissions()
      return
    }
    if (hasActiveTimer.value) {
      await showConfirmDialog({ title: '替换倒计时', message: '启动新计时将取消当前倒计时。', confirmButtonText: '替换' })
    }
    await store.startTimer({
      recipeId: recipe.value.id,
      stepId: step.id,
      label: `第${step.stepNumber}步计时`,
      durationSeconds: step.timerSeconds
    })
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
}

function requestFinishCooking() {
  recordCount.value = true
  reviewNote.value = ''
  finishDialogVisible.value = true
}

async function finishCooking() {
  if (finishing.value) return
  finishing.value = true
  try {
    const recipeId = recipe.value?.id
    const recipeTitle = recipe.value?.title || '这道菜'
    const nextCookCount = Number(recipe.value?.cookCount || 0) + 1
    const shouldRecord = recordCount.value
    const target = recipeId ? `/recipe/${recipeId}` : '/'
    await store.finishCooking(shouldRecord, reviewNote.value)
    await store.setKeepScreenOn(false)
    finishDialogVisible.value = false
    if (shouldRecord) {
      celebrationRecipeTitle.value = recipeTitle
      celebrationCount.value = nextCookCount
      celebrationQuote.value = getFinishCookingQuote(recipeTitle, nextCookCount)
      celebrationTargetRoute.value = target
      celebrationVisible.value = true
      return
    }
    router.replace(target)
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    finishing.value = false
  }
}

function closeCelebration() {
  celebrationVisible.value = false
  router.replace(celebrationTargetRoute.value || '/')
}

async function toggleTimer() {
  try {
    if (activeTimer.value?.status === 'running') await store.pauseTimer()
    else await store.resumeTimer()
  } catch (error) {
    showFailToast(error.message || '倒计时操作失败')
  }
}

async function cancelTimer() {
  try {
    await store.cancelTimer()
    showToast('倒计时已取消')
  } catch (error) {
    showFailToast(error.message || '取消倒计时失败')
  }
}

async function acknowledgeTimer() {
  try {
    await store.cancelTimer()
  } catch (error) {
    showFailToast(error.message || '关闭完成提示失败')
  }
}

onMounted(async () => {
  startCookingQuote.value = getStartCookingQuote()
  try {
    await store.setKeepScreenOn(true)
    await refreshCooking()
  } finally {
    loading.value = false
  }
  stateTimer = window.setInterval(refreshCooking, 1000)
})

onBeforeUnmount(() => {
  if (stateTimer) window.clearInterval(stateTimer)
  store.setKeepScreenOn(false).catch(() => {})
})

onBeforeRouteLeave(async () => {
  if (activeTimer.value?.status === 'completed') {
    try {
      await store.cancelTimer()
    } catch (error) {
      // 离开制作页不应因停止提醒失败而阻断导航。
    }
  }
})
</script>

<template>
  <section class="page cooking-page">
    <JournalNavBar :title="recipe?.title || '制作中'" @back="router.back()">
      <template #right>
        <button class="finish-pill" type="button" @click="requestFinishCooking">结束制作</button>
      </template>
    </JournalNavBar>

    <van-loading v-if="loading" class="page-loading" vertical>正在准备制作页</van-loading>
    <template v-else-if="detail">
      <section v-if="quoteVisible && startCookingQuote" class="chef-companion-card">
        <div class="chef-avatar">
          <img :src="catChefImg" alt="橘猫主厨">
        </div>
        <button class="companion-copy" type="button" title="换一句鼓励" @click="refreshQuote">
          <small>橘猫主厨陪你下厨 · 点击换一句</small>
          <p>{{ startCookingQuote }}</p>
        </button>
        <button class="companion-close" type="button" aria-label="关闭暖心提示" @click="quoteVisible = false">
          <van-icon name="cross" size="13" />
        </button>
      </section>

      <section class="progress-card">
        <div class="progress-meta">
          <span>备料 {{ doneIngredientsCount }}/{{ totalIngredients }} · 步骤 {{ doneStepsCount }}/{{ totalSteps }}</span>
          <strong>{{ cookingProgressPercent }}%</strong>
        </div>
        <div class="progress-track">
          <div class="progress-fill" :style="{ width: `${cookingProgressPercent}%` }"></div>
        </div>
      </section>

      <section v-if="detail.ingredients.length" class="cooking-section ingredients-card washi-tape">
        <h2>备料核对</h2>
        <button
          v-for="ingredient in detail.ingredients"
          :key="ingredient.id"
          class="check-row"
          :class="{ checked: includesId(checkedIngredientIds, ingredient.id) }"
          type="button"
          @click="toggleIngredient(ingredient.id)"
        >
          <span class="check-mark" :class="{ done: includesId(checkedIngredientIds, ingredient.id) }"><van-icon :name="includesId(checkedIngredientIds, ingredient.id) ? 'success' : ''" /></span>
          <span>{{ ingredient.name }}</span><i></i><small>{{ ingredient.amount || '适量' }}</small>
        </button>
      </section>

      <section class="cooking-section">
        <h2>烹饪步骤</h2>
        <article v-for="step in detail.steps" :key="step.id" class="cooking-step" :class="{ completed: includesId(completedStepIds, step.id) }">
          <button class="step-state" :class="{ done: includesId(completedStepIds, step.id) }" type="button" @click="toggleStep(step.id)">
            <van-icon v-if="includesId(completedStepIds, step.id)" name="success" />
            <span v-else>{{ String(step.stepNumber).padStart(2, '0') }}</span>
          </button>
          <div class="step-body">
            <p>{{ step.description }}</p>
            <img v-if="step.stepImage" :src="imageUrl(step.stepImage)" :alt="`第${step.stepNumber}步图片`">
            <button v-if="step.timerSeconds" class="start-timer" type="button" @click="startStepTimer(step)">
              <van-icon name="clock-o" /> {{ formatPreset(step.timerSeconds) }}
            </button>
          </div>
        </article>
      </section>
    </template>

    <footer v-if="hasTimerNotice" class="timer-control safe-area-bottom" :class="{ completed: activeTimer.status === 'completed' }">
      <div v-if="activeTimer.status !== 'completed' && activeTimer.durationSeconds" class="timer-bar-track">
        <div class="timer-bar-fill" :style="{ width: `${timerProgressPercent}%` }"></div>
      </div>
      <template v-if="activeTimer.status === 'completed'">
        <strong class="timer-complete">【{{ activeTimer.label || '倒计时' }}】已完成</strong>
        <van-button block type="primary" @click="acknowledgeTimer">知道了</van-button>
      </template>
      <template v-else>
        <span class="timer-label">{{ activeTimer.label || '倒计时' }}</span>
        <strong>{{ formatClock(store.state.timerRemainingMillis) }}</strong>
        <div>
          <van-button type="primary" @click="toggleTimer">{{ activeTimer.status === 'running' ? '暂停' : '继续' }}</van-button>
          <van-button plain type="primary" @click="cancelTimer">取消</van-button>
        </div>
      </template>
    </footer>

    <van-dialog v-model:show="finishDialogVisible" title="结束制作" show-cancel-button confirm-button-text="结束制作" :confirm-button-loading="finishing" :close-on-click-overlay="false" @confirm="finishCooking">
      <section class="finish-dialog-content">
        <p>结束后会清空本次勾选进度与倒计时。</p>
        <p class="finish-thanks">辛苦啦，完成这一餐后也别忘了给自己留一份热乎的。</p>
        <van-checkbox v-model="recordCount" checked-color="var(--brand-color)">本次已完成烹饪（做菜次数 +1）</van-checkbox>
        <van-field v-model="reviewNote" type="textarea" rows="3" maxlength="200" show-word-limit label="下厨复盘" placeholder="一句话下厨复盘（选填，如：少放半勺盐刚刚好）" />
      </section>
    </van-dialog>

    <van-popup v-model:show="celebrationVisible" round :close-on-click-overlay="false">
      <section class="celebration-card">
        <div class="celebration-stamp">今日大厨</div>
        <div class="celebration-cat">
          <img :src="catChefImg" alt="橘猫主厨点赞">
        </div>
        <h2>《{{ celebrationRecipeTitle }}》出锅啦！</h2>
        <span class="milestone-pill">第 {{ celebrationCount }} 次下厨打卡</span>
        <p>{{ celebrationQuote }}</p>
        <van-button block type="primary" @click="closeCelebration">收下夸奖</van-button>
      </section>
    </van-popup>
  </section>
</template>

<style scoped>
.cooking-page {
  padding-bottom: 164px;
}

.finish-pill {
  padding: 5px 11px;
  border: 1.5px solid #d48947;
  border-radius: 999px;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
  font-size: 12.5px;
  font-weight: 700;
  white-space: nowrap;
  box-shadow: 0 2px 6px rgba(214, 132, 63, 0.25);
}

.chef-companion-card {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin: 12px 18px 0;
  padding: 11px 12px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 16px;
  background: linear-gradient(135deg, #fffdf8 0%, #fdf0dc 100%);
  box-shadow: var(--card-shadow);
}

.chef-avatar {
  display: flex;
  width: 46px;
  height: 46px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border: 1.5px solid #dab690;
  border-radius: 50%;
  background: #fdecd2;
}

.chef-avatar img {
  width: 44px;
  height: 44px;
  object-fit: contain;
}

.companion-copy {
  flex: 1;
  min-width: 0;
  padding: 0;
  border: 0;
  background: transparent;
  text-align: left;
}

.companion-copy small {
  display: block;
  color: var(--brand-dark);
  font-size: 11px;
  font-weight: 700;
}

.companion-copy p {
  margin: 3px 0 0;
  color: var(--text-primary);
  font-size: 13px;
  line-height: 1.55;
}

.companion-close {
  display: inline-flex;
  width: 24px;
  height: 24px;
  flex: 0 0 auto;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: #fae6cc;
  color: #8c6239;
}

.progress-card {
  margin: 12px 18px 0;
  padding: 12px 14px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.progress-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  color: var(--text-secondary);
  font-size: 12.5px;
  font-weight: 600;
}

.progress-meta strong {
  color: var(--brand-dark);
  font-size: 13.5px;
}

.progress-track {
  height: 8px;
  overflow: hidden;
  border-radius: 999px;
  background: #f5e5cf;
}

.progress-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ebb073 0%, #dc8e4a 100%);
  transition: width 0.28s ease;
}

.cooking-section {
  margin: 16px 18px;
}

.cooking-section h2 {
  margin: 0 0 10px;
  color: var(--text-primary);
  font-size: 17px;
  font-weight: 700;
}

.ingredients-card {
  padding: 16px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 16px;
  background: var(--card-warm);
  box-shadow: var(--card-shadow);
}

.check-row {
  display: flex;
  width: 100%;
  min-height: 44px;
  align-items: center;
  gap: 9px;
  padding: 0;
  border: 0;
  border-bottom: 1px dashed #dfcbb0;
  background: transparent;
  color: var(--text-primary);
  text-align: left;
}

.check-row:last-child {
  border-bottom: 0;
}

.check-row i {
  flex: 1;
  border-bottom: 1px dashed #d8c2a6;
}

.check-row small {
  color: var(--text-secondary);
  font-size: 13px;
}

.check-mark,
.step-state {
  display: inline-flex;
  width: 24px;
  height: 24px;
  align-items: center;
  justify-content: center;
  border: 1.5px solid var(--brand-color);
  border-radius: 7px;
  color: var(--brand-color);
}

.check-row.checked {
  color: var(--text-secondary);
}

.check-row.checked > span:not(.check-mark) {
  text-decoration: line-through;
}

.check-row.checked .check-mark,
.step-state.done {
  border-color: #7d9d5c;
  background: #8ca870;
  color: #ffffff;
}

.cooking-step {
  display: grid;
  grid-template-columns: 38px minmax(0, 1fr);
  gap: 12px;
  margin-bottom: 14px;
  padding: 14px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 16px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.step-state {
  width: 38px;
  height: 32px;
  border: 0;
  border-radius: 10px;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
  font-weight: 700;
}

.cooking-step.completed {
  border-color: var(--matcha-border);
  background: #f9fbf4;
}

.cooking-step.completed .step-state {
  background: #8ca870;
}

.cooking-step.completed .step-body > p {
  color: var(--text-secondary);
  text-decoration: line-through;
}

.step-body p {
  margin: 4px 0 11px;
  color: var(--text-primary);
  line-height: 1.65;
  white-space: pre-wrap;
}

.step-body img {
  display: block;
  width: 100%;
  max-height: 230px;
  margin: 0 0 10px;
  border-radius: 10px;
  object-fit: cover;
}

.start-timer {
  padding: 6px 11px;
  border: 1px solid #e0be96;
  border-radius: 999px;
  background: var(--wood-soft);
  color: #8b5426;
  font-size: 12.5px;
  font-weight: 600;
}

.timer-control {
  position: fixed;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 3;
  padding: 12px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px));
  border-top: 1.5px solid var(--hairline-border);
  background: var(--card-background);
  text-align: center;
  box-shadow: 0 -4px 16px rgba(145, 95, 45, 0.1);
}

.timer-bar-track {
  height: 4px;
  margin-bottom: 10px;
  overflow: hidden;
  border-radius: 999px;
  background: #f5e5cf;
}

.timer-bar-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ebb073 0%, #dc8e4a 100%);
  transition: width 0.5s linear;
}

.timer-label {
  display: block;
  overflow: hidden;
  color: var(--text-secondary);
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.timer-control strong {
  display: block;
  margin: 4px 0 10px;
  color: var(--text-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 34px;
  letter-spacing: 1px;
}

.timer-control .timer-complete {
  padding: 4px 0 12px;
  color: #9a6539;
  font-family: inherit;
  font-size: 17px;
}

.timer-control > div {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.timer-control :deep(.van-button) {
  height: 44px;
  border-radius: 22px;
}

.finish-dialog-content {
  padding: 0 20px 20px;
}

.finish-dialog-content p {
  margin: 0 0 13px;
  color: var(--text-secondary);
  font-size: 13px;
}

.finish-dialog-content .finish-thanks {
  padding: 8px 10px;
  border-radius: 10px;
  background: var(--wood-soft);
  color: #9a6539;
  line-height: 1.55;
}

.finish-dialog-content :deep(.van-checkbox) {
  margin-bottom: 13px;
  color: var(--text-primary);
  font-size: 14px;
}

.finish-dialog-content :deep(.van-field) {
  padding: 10px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 10px;
  background: var(--page-background);
}

.celebration-card {
  position: relative;
  width: min(84vw, 330px);
  padding: 24px 20px 20px;
  background: linear-gradient(180deg, #fffdf8 0%, #fdecd4 100%);
  text-align: center;
}

.celebration-stamp {
  position: absolute;
  top: 14px;
  right: 14px;
  padding: 3px 10px;
  transform: rotate(8deg);
  border: 2px solid #d47c38;
  border-radius: 8px;
  color: #c56724;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 1px;
  background: rgba(255, 250, 240, 0.85);
}

.celebration-cat {
  display: flex;
  width: 96px;
  height: 96px;
  margin: 0 auto 10px;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: radial-gradient(circle, #fff9ef 25%, #fbe1bc 100%);
}

.celebration-cat img {
  width: 86px;
  height: 86px;
  object-fit: contain;
}

.celebration-card h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 18px;
  font-weight: 800;
}

.milestone-pill {
  display: inline-block;
  margin-top: 8px;
  padding: 3px 11px;
  border-radius: 999px;
  background: var(--matcha-bg);
  color: #536e36;
  font-size: 12px;
  font-weight: 700;
}

.celebration-card p {
  margin: 12px 0 18px;
  color: var(--text-secondary);
  font-size: 13.5px;
  line-height: 1.65;
}

.celebration-card :deep(.van-button) {
  height: 44px;
  border-radius: 22px;
  font-weight: 700;
}
</style>
