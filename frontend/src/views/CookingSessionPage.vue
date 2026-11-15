<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { showConfirmDialog, showFailToast, showToast } from 'vant'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { imageUrl } from '../utils/bridge'
import { getFinishCookingQuote, getStartCookingQuote } from '../utils/warmQuotes'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const loading = ref(true)
const savingProgress = ref(false)
const finishDialogVisible = ref(false)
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

async function refreshCooking() {
  try {
    const payload = await store.getCookingState()
    if (!payload.session) router.replace('/')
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
    await store.finishCooking(recordCount.value, reviewNote.value)
    await store.setKeepScreenOn(false)
    if (recordCount.value) {
      showToast({ message: getFinishCookingQuote(recipeTitle, nextCookCount), duration: 3500 })
    }
    finishDialogVisible.value = false
    router.replace(recipeId ? `/recipe/${recipeId}` : '/')
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    finishing.value = false
  }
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
    <van-nav-bar :title="recipe?.title || '制作中'" left-arrow @click-left="router.back()">
      <template #right><button class="finish-link" type="button" @click="requestFinishCooking">结束制作</button></template>
    </van-nav-bar>
    <van-loading v-if="loading" class="page-loading" vertical>正在准备制作页</van-loading>
    <template v-else-if="detail">
      <section v-if="quoteVisible && startCookingQuote" class="warm-quote-card">
        <p>{{ startCookingQuote }}</p>
        <button type="button" aria-label="关闭暖心提示" @click="quoteVisible = false"><van-icon name="cross" /></button>
      </section>
      <section v-if="detail.ingredients.length" class="cooking-section ingredients-card">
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
  </section>
</template>

<style scoped>
.cooking-page { padding-bottom: 156px; }
.finish-link { border: 0; background: transparent; color: #9a714c; font-size: 14px; }
.warm-quote-card { display: flex; margin: 14px 20px 0; padding: 11px 12px; align-items: flex-start; gap: 9px; border: 1px solid #ead9c7; border-radius: 12px; background: #f5efe8; color: #8c6239; }
.warm-quote-card p { flex: 1; margin: 0; font-size: 13px; line-height: 1.65; }
.warm-quote-card button { display: inline-flex; width: 24px; height: 24px; flex: 0 0 auto; align-items: center; justify-content: center; border: 0; border-radius: 50%; background: transparent; color: #8c6239; }
.cooking-section { margin: 16px 20px; }
.cooking-section h2 { margin: 0 0 10px; color: var(--text-primary); font-size: 18px; }
.ingredients-card { padding: 14px; border: 1px solid #ebe3d8; border-radius: 14px; background: #f5f2ec; }
.check-row { display: flex; width: 100%; min-height: 44px; align-items: center; gap: 9px; border: 0; border-bottom: 1px dashed #d8cdbf; background: transparent; color: var(--text-primary); text-align: left; }
.check-row:last-child { border-bottom: 0; }
.check-row i { flex: 1; border-bottom: 1px dashed #cfc5b7; }
.check-row small { color: var(--text-secondary); font-size: 13px; }
.check-mark, .step-state { display: inline-flex; width: 24px; height: 24px; align-items: center; justify-content: center; border: 1px solid var(--brand-color); border-radius: 7px; color: var(--brand-color); }
.check-row.checked { color: var(--text-secondary); }
.check-row.checked > span:not(.check-mark) { text-decoration: line-through; }
.check-row.checked .check-mark, .step-state.done { background: var(--brand-color); color: #fff; }
.cooking-step { display: grid; grid-template-columns: 38px minmax(0, 1fr); gap: 12px; margin-bottom: 14px; padding: 14px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); }
.step-state { width: 38px; height: 32px; border: 0; background: var(--brand-color); color: #fff; font-weight: 700; }
.cooking-step.completed .step-state { background: #94a7ad; }
.cooking-step.completed .step-body > p { color: var(--text-secondary); text-decoration: line-through; }
.step-body p { margin: 4px 0 11px; color: var(--text-primary); line-height: 1.65; white-space: pre-wrap; }
.step-body img { display: block; width: 100%; max-height: 230px; margin: 0 0 10px; border-radius: 10px; object-fit: cover; }
.start-timer { padding: 7px 10px; border: 0; border-radius: 15px; background: var(--wood-soft); color: #9a714c; font-size: 13px; }
.timer-control { position: fixed; right: 0; bottom: 0; left: 0; z-index: 3; padding: 14px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px)); border-top: 1px solid var(--hairline-border); background: var(--card-background); text-align: center; }
.timer-label { display: block; overflow: hidden; color: var(--text-secondary); font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.timer-control strong { display: block; margin: 4px 0 10px; color: var(--text-primary); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 34px; letter-spacing: 1px; }
.timer-control .timer-complete { padding: 4px 0 12px; color: #9a714c; font-family: inherit; font-size: 17px; }
.timer-control > div { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.timer-control :deep(.van-button) { height: 44px; border-radius: 22px; }
.timer-control :deep(.van-button--primary) { border-color: var(--brand-color); background: var(--brand-color); }
.finish-dialog-content { padding: 0 20px 20px; }
.finish-dialog-content p { margin: 0 0 13px; color: var(--text-secondary); font-size: 13px; }
.finish-dialog-content .finish-thanks { padding: 8px 9px; border-radius: 9px; background: var(--wood-soft); color: #9a714c; line-height: 1.55; }
.finish-dialog-content :deep(.van-checkbox) { margin-bottom: 13px; color: var(--text-primary); font-size: 14px; }
.finish-dialog-content :deep(.van-field) { padding: 10px; border: 1px solid var(--hairline-border); border-radius: 10px; background: var(--page-background); }
</style>
