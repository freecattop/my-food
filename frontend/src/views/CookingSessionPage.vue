<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { showConfirmDialog, showFailToast, showToast } from 'vant'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { imageUrl } from '../utils/bridge'
import { catChefImg } from '../utils/illustrations'
import { getFinishCookingQuote, getStartCookingQuote } from '../utils/warmQuotes'
import { useAppStore } from '../stores/app'
import JournalNavBar from '../components/JournalNavBar.vue'
import MultiTimerBoard from '../components/MultiTimerBoard.vue'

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

// 语音伴厨状态
const voiceEnabled = ref(false)
const volumeKeyNavEnabled = ref(false)
const speechRate = ref(1.0)
const activeStepIndex = ref(0)
const isSpeaking = ref(false)

// 多炉灶并行计时状态
const timerBusy = ref(false)
const burnerPopupVisible = ref(false)
const announcedCompletedIds = new Set()

const speedOptions = [
  { label: '0.85x 慢', value: 0.85 },
  { label: '1.0x 正常', value: 1.0 },
  { label: '1.2x 快', value: 1.2 }
]

const cooking = computed(() => store.state.activeCooking)
const detail = computed(() => cooking.value?.recipeDetail || null)
const recipe = computed(() => detail.value?.recipe || null)
const steps = computed(() => detail.value?.steps || [])
const checkedIngredientIds = computed(() => cooking.value?.checkedIngredientIds || [])
const completedStepIds = computed(() => cooking.value?.completedStepIds || [])
const timers = computed(() => store.state.timers || [])
const hasTimerNotice = computed(() => timers.value.length > 0)
const currentStep = computed(() => steps.value[activeStepIndex.value] || null)

const totalIngredients = computed(() => detail.value?.ingredients?.length || 0)
const totalSteps = computed(() => steps.value.length)
const doneIngredientsCount = computed(() => {
  const validIds = new Set((detail.value?.ingredients || []).map((item) => Number(item.id)))
  return checkedIngredientIds.value.filter((id) => validIds.has(Number(id))).length
})
const doneStepsCount = computed(() => {
  const validIds = new Set(steps.value.map((item) => Number(item.id)))
  return completedStepIds.value.filter((id) => validIds.has(Number(id))).length
})
const cookingProgressPercent = computed(() => {
  const total = totalIngredients.value + totalSteps.value
  if (!total) return 0
  return Math.min(100, Math.round((doneIngredientsCount.value + doneStepsCount.value) / total * 100))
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

function timerProgressPercent(timer) {
  const durationMillis = Number(timer?.durationSeconds || 0) * 1000
  if (!durationMillis) return timer?.status === 'completed' ? 100 : 0
  if (timer?.status === 'completed') return 100
  const remaining = Math.max(0, Number(timer?.remainingMillis || 0))
  return Math.min(100, Math.max(0, Math.round((durationMillis - remaining) / durationMillis * 100)))
}

function refreshQuote() {
  let next = getStartCookingQuote()
  if (next === startCookingQuote.value) next = getStartCookingQuote()
  startCookingQuote.value = next
}

async function speakUtterance(text) {
  const clean = String(text || '').trim()
  if (!clean) return
  isSpeaking.value = true
  try {
    await store.speakText(clean, speechRate.value)
  } catch {
    // 无语音引擎时静默降级。
  }
}

async function stopVoice() {
  isSpeaking.value = false
  try {
    await store.stopSpeech()
  } catch {
    // 忽略停止异常。
  }
}

function buildStepSpeech(step, index) {
  if (!step) return ''
  const timerTip = step.timerSeconds ? `。本步建议计时 ${formatPreset(step.timerSeconds)}。` : ''
  return `第 ${index + 1} 步，${step.description}${timerTip}`
}

async function speakCurrentStep() {
  if (!currentStep.value) return
  await speakUtterance(buildStepSpeech(currentStep.value, activeStepIndex.value))
}

async function speakStepAt(index) {
  if (index < 0 || index >= steps.value.length) return
  activeStepIndex.value = index
  if (!voiceEnabled.value) voiceEnabled.value = true
  await speakCurrentStep()
}

async function speakIngredients() {
  const list = detail.value?.ingredients || []
  if (!list.length) {
    showToast('当前菜谱没有备料清单')
    return
  }
  const summary = list.map((item) => `${item.name}${item.amount ? item.amount : '适量'}`).join('，')
  await speakUtterance(`准备食材：${summary}`)
}

async function prevStep() {
  if (!steps.value.length) return
  if (activeStepIndex.value <= 0) {
    showToast('已经是第一步啦')
    if (voiceEnabled.value) await speakCurrentStep()
    return
  }
  activeStepIndex.value -= 1
  if (voiceEnabled.value) await speakCurrentStep()
}

async function completeAndNextStep() {
  if (!steps.value.length) return
  const focused = currentStep.value
  if (focused && !includesId(completedStepIds.value, focused.id)) {
    const nextCompleted = completedStepIds.value.slice()
    nextCompleted.push(focused.id)
    await saveProgress(checkedIngredientIds.value, nextCompleted)
  }
  if (activeStepIndex.value < steps.value.length - 1) {
    activeStepIndex.value += 1
    if (voiceEnabled.value) await speakCurrentStep()
  } else {
    showToast('全部步骤已完成，可以准备出锅啦')
    if (voiceEnabled.value) {
      await speakUtterance('全部步骤都完成啦，可以点击右上角结束制作打卡咯！')
    }
  }
}

function onToggleVoice(enabled) {
  if (enabled) {
    const firstIncomplete = steps.value.findIndex((step) => !includesId(completedStepIds.value, step.id))
    activeStepIndex.value = firstIncomplete >= 0 ? firstIncomplete : 0
    speakCurrentStep()
  } else {
    volumeKeyNavEnabled.value = false
    store.setVolumeKeyNavEnabled(false).catch(() => {})
    stopVoice()
  }
}

function onToggleVolumeKeyNav(enabled) {
  if (enabled && !voiceEnabled.value) {
    voiceEnabled.value = true
  }
  store.setVolumeKeyNavEnabled(enabled).catch(() => {})
  if (enabled) {
    showToast('已开启：按音量下键下一步，音量上键上一步')
  }
}

function handleVolumeNavDirection(direction) {
  if (!voiceEnabled.value || !volumeKeyNavEnabled.value) return
  if (direction === 'next') completeAndNextStep()
  else if (direction === 'prev') prevStep()
}

function onNativeVolumeNav(event) {
  handleVolumeNavDirection(event?.detail?.direction)
}

function onDesktopKeyDown(event) {
  if (!voiceEnabled.value || !volumeKeyNavEnabled.value) return
  const tag = document.activeElement?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA') return
  if (event.key === 'ArrowDown' || event.key === 'PageDown') {
    event.preventDefault()
    handleVolumeNavDirection('next')
  } else if (event.key === 'ArrowUp' || event.key === 'PageUp') {
    event.preventDefault()
    handleVolumeNavDirection('prev')
  }
}

async function refreshCooking() {
  try {
    const payload = await store.getCookingState()
    if (!payload.session && !celebrationVisible.value) router.replace('/')
  } catch (error) {
    showFailToast(error.message || '读取制作状态失败')
  }
}

async function saveProgress(ingredients, stepIds) {
  if (savingProgress.value) return
  savingProgress.value = true
  try {
    await store.updateCookingProgress(ingredients, stepIds)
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
  if (!recipe.value || !step.timerSeconds || timerBusy.value) return
  try {
    if (!store.state.timerPermissions?.notificationGranted || !store.state.timerPermissions?.exactAlarmGranted) {
      await showConfirmDialog({ title: '需要计时权限', message: '启动倒计时需要通知与精确闹钟权限，请在系统设置中授权。', confirmButtonText: '去授权' })
      await store.requestTimerPermissions()
      return
    }
    timerBusy.value = true
    await store.startTimer({
      recipeId: recipe.value.id,
      stepId: step.id,
      label: `第${step.stepNumber}步`,
      durationSeconds: step.timerSeconds
    })
    showToast(`已开启第${step.stepNumber}步计时（${formatPreset(step.timerSeconds)}）`)
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    timerBusy.value = false
  }
}

async function startExtraBurner(payload) {
  if (timerBusy.value) return
  const normalizedSeconds = Number(payload?.durationSeconds)
  const label = String(payload?.label || '').trim() || '灶台计时'
  if (!Number.isInteger(normalizedSeconds) || normalizedSeconds < 1 || normalizedSeconds > 86400) {
    showFailToast('计时需在1秒至24小时之间')
    return
  }
  try {
    if (!store.state.timerPermissions?.notificationGranted || !store.state.timerPermissions?.exactAlarmGranted) {
      await showConfirmDialog({ title: '需要计时权限', message: '启动倒计时需要通知与精确闹钟权限，请在系统设置中授权。', confirmButtonText: '去授权' })
      await store.requestTimerPermissions()
      return
    }
    timerBusy.value = true
    await store.startStandaloneTimer(normalizedSeconds, label)
    showToast(`已加开炉灶：${label}`)
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    timerBusy.value = false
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
    volumeKeyNavEnabled.value = false
    voiceEnabled.value = false
    await store.setVolumeKeyNavEnabled(false).catch(() => {})
    await stopVoice()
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

async function toggleTimerById(timerId) {
  const target = timers.value.find((item) => item.id === timerId)
  if (!target || timerBusy.value) return
  timerBusy.value = true
  try {
    if (target.status === 'running') await store.pauseTimer(timerId)
    else await store.resumeTimer(timerId)
  } catch (error) {
    showFailToast(error.message || '倒计时操作失败')
  } finally {
    timerBusy.value = false
  }
}

async function cancelTimerById(timerId) {
  if (timerBusy.value) return
  timerBusy.value = true
  try {
    await store.cancelTimer(timerId)
  } catch (error) {
    showFailToast(error.message || '取消倒计时失败')
  } finally {
    timerBusy.value = false
  }
}

async function acknowledgeTimerById(timerId) {
  await cancelTimerById(timerId)
}

watch(timers, (nextTimers) => {
  const activeCompletedKeys = new Set()
  for (const timer of nextTimers) {
    if (timer.status === 'completed') {
      const key = `${timer.id}:${timer.label}`
      activeCompletedKeys.add(key)
      if (!announcedCompletedIds.has(key)) {
        announcedCompletedIds.add(key)
        if (voiceEnabled.value) {
          speakUtterance(`注意啦，${timer.label || '倒计时'}到时间了，快去看看锅里吧！`)
        }
      }
    }
  }
  for (const oldKey of Array.from(announcedCompletedIds)) {
    if (!activeCompletedKeys.has(oldKey)) {
      announcedCompletedIds.delete(oldKey)
    }
  }
}, { deep: true })

onMounted(async () => {
  startCookingQuote.value = getStartCookingQuote()
  window.addEventListener('cooking-volume-nav', onNativeVolumeNav)
  window.addEventListener('keydown', onDesktopKeyDown)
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
  window.removeEventListener('cooking-volume-nav', onNativeVolumeNav)
  window.removeEventListener('keydown', onDesktopKeyDown)
  store.setVolumeKeyNavEnabled(false).catch(() => {})
  store.stopSpeech().catch(() => {})
  store.setKeepScreenOn(false).catch(() => {})
})

onBeforeRouteLeave(async () => {
  store.setVolumeKeyNavEnabled(false).catch(() => {})
  store.stopSpeech().catch(() => {})
  for (const timer of timers.value) {
    if (timer.status === 'completed') {
      try {
        await store.cancelTimer(timer.id)
      } catch {
        // 离开制作页不应因停止提醒失败而阻断导航。
      }
    }
  }
})
</script>

<template>
  <section class="page cooking-page" :class="{ 'with-dock': hasTimerNotice }">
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

      <!-- 语音播报听着做菜卡片 -->
      <section class="voice-studio-card" :class="{ active: voiceEnabled }">
        <div class="voice-head">
          <div class="voice-title">
            <span class="voice-badge"><van-icon name="volume-o" size="15" /></span>
            <div>
              <h2>听着做菜 · 语音伴厨</h2>
              <small>离线播报步骤与计时到点提醒</small>
            </div>
          </div>
          <van-switch v-model="voiceEnabled" size="22px" active-color="#DC8E4A" @change="onToggleVoice" />
        </div>

        <div class="voice-toolbar">
          <div class="speed-pills" role="group" aria-label="语速选择">
            <button
              v-for="item in speedOptions"
              :key="item.value"
              type="button"
              :class="{ active: speechRate === item.value }"
              @click="speechRate = item.value"
            >
              {{ item.label }}
            </button>
          </div>
          <button v-if="detail.ingredients.length" class="read-prep-btn" type="button" @click="speakIngredients">
            <van-icon name="service-o" size="13" />
            <span>念一遍备料</span>
          </button>
        </div>

        <div v-if="voiceEnabled" class="voice-deck">
          <div class="voice-step-preview">
            <span class="focus-chip">正在听读 第 {{ activeStepIndex + 1 }}/{{ totalSteps }} 步</span>
            <button
              v-if="currentStep?.timerSeconds"
              class="voice-timer-chip"
              type="button"
              :disabled="timerBusy"
              @click="startStepTimer(currentStep)"
            >
              <van-icon name="clock-o" size="12" />
              <span>开本步计时 ({{ formatPreset(currentStep.timerSeconds) }})</span>
            </button>
          </div>

          <p class="voice-excerpt">{{ currentStep?.description || '暂无步骤内容' }}</p>

          <div class="voice-controls">
            <button class="vc-btn" type="button" @click="prevStep">上一步</button>
            <button class="vc-btn" type="button" @click="speakCurrentStep">重读本步</button>
            <button class="vc-btn vc-btn-primary" type="button" @click="completeAndNextStep">完成并下一步</button>
          </div>

          <div class="volume-nav-row">
            <div>
              <strong>音量键免触翻步</strong>
              <small>手沾油水时按侧边音量下键下一步、上键上一步</small>
            </div>
            <van-switch v-model="volumeKeyNavEnabled" size="19px" active-color="#DC8E4A" @change="onToggleVolumeKeyNav" />
          </div>

          <div v-if="isSpeaking" class="voice-stop-row">
            <button class="stop-voice-link" type="button" @click="stopVoice">暂停当前朗读</button>
          </div>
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
        <div class="steps-heading">
          <h2>烹饪步骤</h2>
          <button class="open-burners-btn" type="button" @click="burnerPopupVisible = true">
            <van-icon name="clock-o" size="14" />
            <span>{{ timers.length ? `多炉灶 (${timers.length}/4)` : '+ 多炉灶计时' }}</span>
          </button>
        </div>
        <article
          v-for="(step, idx) in steps"
          :key="step.id"
          class="cooking-step"
          :class="{
            completed: includesId(completedStepIds, step.id),
            focused: voiceEnabled && idx === activeStepIndex
          }"
        >
          <button class="step-state" :class="{ done: includesId(completedStepIds, step.id) }" type="button" @click="toggleStep(step.id)">
            <van-icon v-if="includesId(completedStepIds, step.id)" name="success" />
            <span v-else>{{ String(step.stepNumber).padStart(2, '0') }}</span>
          </button>
          <div class="step-body">
            <div v-if="voiceEnabled && idx === activeStepIndex" class="listening-pill">正在听读</div>
            <p>{{ step.description }}</p>
            <img v-if="step.stepImage" :src="imageUrl(step.stepImage)" :alt="`第${step.stepNumber}步图片`">
            <div class="step-action-pills">
              <button v-if="step.timerSeconds" class="start-timer" type="button" :disabled="timerBusy" @click="startStepTimer(step)">
                <van-icon name="clock-o" /> {{ formatPreset(step.timerSeconds) }}
              </button>
              <button class="speak-step-btn" type="button" @click="speakStepAt(idx)">
                <van-icon name="volume-o" /> 朗读这步
              </button>
            </div>
          </div>
        </article>
      </section>
    </template>

    <!-- 多炉灶并行计时底部停靠栏 -->
    <footer v-if="hasTimerNotice" class="timer-control safe-area-bottom">
      <div class="dock-header">
        <span><van-icon name="fire-o" /> 灶台并行计时 ({{ timers.length }}/4)</span>
        <button class="dock-add-btn" type="button" @click="burnerPopupVisible = true">+ 加开灶台</button>
      </div>
      <div class="dock-burners">
        <article
          v-for="timer in timers"
          :key="timer.id"
          class="dock-burner-card"
          :class="[`status-${timer.status}`]"
        >
          <div class="dock-burner-top">
            <span class="dock-slot">{{ timer.id }}号灶</span>
            <span class="dock-label">{{ timer.label || '倒计时' }}</span>
          </div>
          <div class="dock-burner-mid">
            <strong class="dock-clock">
              {{ timer.status === 'completed' ? '到时间啦' : formatClock(timer.remainingMillis) }}
            </strong>
            <div class="dock-burner-btns">
              <button
                v-if="timer.status === 'completed'"
                class="dock-ack"
                type="button"
                :disabled="timerBusy"
                @click="acknowledgeTimerById(timer.id)"
              >
                知道了
              </button>
              <template v-else>
                <button class="dock-toggle" type="button" :disabled="timerBusy" @click="toggleTimerById(timer.id)">
                  {{ timer.status === 'running' ? '暂停' : '继续' }}
                </button>
                <button class="dock-cancel" type="button" aria-label="取消" :disabled="timerBusy" @click="cancelTimerById(timer.id)">
                  <van-icon name="cross" size="12" />
                </button>
              </template>
            </div>
          </div>
          <div class="dock-bar-track">
            <div class="dock-bar-fill" :style="{ width: `${timerProgressPercent(timer)}%` }"></div>
          </div>
        </article>
      </div>
    </footer>

    <van-popup v-model:show="burnerPopupVisible" position="bottom" round>
      <section class="burner-popup-sheet safe-area-bottom">
        <header class="burner-popup-head">
          <h2>多炉灶计时台</h2>
          <button type="button" aria-label="关闭" @click="burnerPopupVisible = false">
            <van-icon name="cross" size="18" />
          </button>
        </header>
        <MultiTimerBoard
          :timers="timers"
          :busy="timerBusy"
          @start="startExtraBurner"
          @toggle="toggleTimerById"
          @cancel="cancelTimerById"
          @acknowledge="acknowledgeTimerById"
        />
      </section>
    </van-popup>

    <van-dialog v-model:show="finishDialogVisible" title="结束制作" show-cancel-button confirm-button-text="结束制作" :confirm-button-loading="finishing" :close-on-click-overlay="false" @confirm="finishCooking">
      <section class="finish-dialog-content">
        <p>结束后会清空本次勾选进度与本菜步骤计时（独立的灶台计时会保留）。</p>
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
  padding-bottom: 48px;
}

.cooking-page.with-dock {
  padding-bottom: 220px;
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

.voice-studio-card {
  margin: 12px 18px 0;
  padding: 13px 14px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 16px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
  transition: border-color 0.2s ease, background 0.2s ease;
}

.voice-studio-card.active {
  border-color: #d79659;
  background: linear-gradient(180deg, #fffdf8 0%, #fdf2e2 100%);
}

.voice-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.voice-title {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.voice-badge {
  display: inline-flex;
  width: 30px;
  height: 30px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
  background: var(--brand-soft);
  color: var(--brand-dark);
}

.voice-title h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 14.5px;
  font-weight: 700;
}

.voice-title small {
  display: block;
  margin-top: 2px;
  color: var(--text-secondary);
  font-size: 11px;
}

.voice-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 10px;
  flex-wrap: wrap;
}

.speed-pills {
  display: inline-flex;
  gap: 5px;
}

.speed-pills button {
  padding: 4px 8px;
  border: 1px solid var(--hairline-border);
  border-radius: 999px;
  background: #fffdf8;
  color: var(--text-secondary);
  font-size: 11px;
  font-weight: 600;
}

.speed-pills button.active {
  border-color: #c87a38;
  background: var(--brand-soft);
  color: var(--brand-dark);
}

.read-prep-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border: 1px solid #dab690;
  border-radius: 999px;
  background: #fff8eb;
  color: #845129;
  font-size: 11.5px;
  font-weight: 600;
}

.voice-deck {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--hairline-border);
}

.voice-step-preview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.focus-chip {
  padding: 2px 9px;
  border-radius: 999px;
  background: #f5dfb9;
  color: #8a4b1b;
  font-size: 11.5px;
  font-weight: 700;
}

.voice-timer-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 9px;
  border: 1px solid #d6a472;
  border-radius: 999px;
  background: #fff9ef;
  color: #9e5620;
  font-size: 11.5px;
  font-weight: 700;
}

.voice-excerpt {
  margin: 8px 0 10px;
  color: var(--text-primary);
  font-size: 13px;
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.voice-controls {
  display: grid;
  grid-template-columns: 1fr 1fr 1.45fr;
  gap: 8px;
}

.vc-btn {
  height: 36px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 999px;
  background: #fffdf8;
  color: var(--text-primary);
  font-size: 12.5px;
  font-weight: 700;
}

.vc-btn-primary {
  border-color: #c87a38;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
}

.volume-nav-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 10px;
  padding: 8px 10px;
  border-radius: 11px;
  background: rgba(255, 250, 240, 0.85);
}

.volume-nav-row strong {
  display: block;
  color: var(--text-primary);
  font-size: 12.5px;
}

.volume-nav-row small {
  display: block;
  margin-top: 2px;
  color: var(--text-secondary);
  font-size: 11px;
}

.voice-stop-row {
  margin-top: 6px;
  text-align: right;
}

.stop-voice-link {
  padding: 2px 6px;
  border: 0;
  background: transparent;
  color: var(--text-secondary);
  font-size: 11.5px;
  text-decoration: underline;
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

.steps-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.steps-heading h2 {
  margin: 0;
}

.open-burners-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 5px 11px;
  border: 1.5px solid #dab690;
  border-radius: 999px;
  background: #fdecd2;
  color: #7d4e2a;
  font-size: 12px;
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
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.cooking-step.focused {
  border-color: #dc8e4a;
  box-shadow: 0 0 0 2px rgba(220, 142, 74, 0.2), var(--card-shadow);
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

.listening-pill {
  display: inline-block;
  margin-bottom: 4px;
  padding: 1px 8px;
  border-radius: 999px;
  background: #fde4c2;
  color: #a6541c;
  font-size: 11px;
  font-weight: 700;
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

.step-action-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.start-timer,
.speak-step-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 11px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 600;
}

.start-timer {
  border: 1px solid #e0be96;
  background: var(--wood-soft);
  color: #8b5426;
}

.speak-step-btn {
  border: 1px solid #e6d0b7;
  background: #fffdf8;
  color: var(--text-secondary);
}

.timer-control {
  position: fixed;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 14;
  padding: 10px 14px max(14px, calc(env(safe-area-inset-bottom) + 10px));
  border-top: 1.5px solid var(--hairline-border);
  background: rgba(255, 253, 247, 0.96);
  backdrop-filter: blur(8px);
  box-shadow: 0 -4px 18px rgba(145, 95, 45, 0.12);
}

.dock-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.dock-header span {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--text-primary);
  font-size: 12.5px;
  font-weight: 700;
}

.dock-add-btn {
  padding: 3px 10px;
  border: 1px solid #d4975d;
  border-radius: 999px;
  background: var(--brand-soft);
  color: var(--brand-dark);
  font-size: 11.5px;
  font-weight: 700;
}

.dock-burners {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 8px;
  max-height: 158px;
  overflow-y: auto;
}

.dock-burner-card {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 8px 10px;
  border: 1.5px solid #e1c29f;
  border-radius: 12px;
  background: #fffaf0;
}

.dock-burner-card.status-completed {
  border-color: #d6765c;
  background: #fdeae2;
}

.dock-burner-top {
  display: flex;
  align-items: center;
  gap: 5px;
}

.dock-slot {
  flex-shrink: 0;
  padding: 1px 6px;
  border-radius: 999px;
  background: #f3dcc0;
  color: #7d4e2a;
  font-size: 10.5px;
  font-weight: 700;
}

.dock-label {
  overflow: hidden;
  color: var(--text-secondary);
  font-size: 11.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dock-burner-mid {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.dock-clock {
  color: var(--text-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 17px;
  font-weight: 800;
}

.dock-burner-card.status-completed .dock-clock {
  color: #c24b33;
  font-family: inherit;
  font-size: 13.5px;
}

.dock-burner-btns {
  display: flex;
  align-items: center;
  gap: 4px;
}

.dock-toggle,
.dock-ack {
  padding: 3px 9px;
  border: 1px solid #c87a38;
  border-radius: 999px;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
  font-size: 11px;
  font-weight: 700;
}

.dock-cancel {
  display: inline-flex;
  width: 24px;
  height: 24px;
  align-items: center;
  justify-content: center;
  padding: 0;
  border: 1px solid var(--hairline-border);
  border-radius: 50%;
  background: #ffffff;
  color: var(--text-secondary);
}

.dock-bar-track {
  height: 4px;
  overflow: hidden;
  border-radius: 999px;
  background: #f3e0c8;
}

.dock-bar-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ebb073 0%, #dc8e4a 100%);
  transition: width 0.45s linear;
}

.dock-burner-card.status-completed .dock-bar-fill {
  background: #d6684f;
}

.burner-popup-sheet {
  padding: 16px 18px 20px;
  background: var(--page-background);
  max-height: 82vh;
  overflow-y: auto;
}

.burner-popup-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.burner-popup-head h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 17px;
  font-weight: 800;
}

.burner-popup-head button {
  display: inline-flex;
  width: 32px;
  height: 32px;
  align-items: center;
  justify-content: center;
  border: 0;
  border-radius: 50%;
  background: var(--brand-soft);
  color: var(--text-secondary);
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
