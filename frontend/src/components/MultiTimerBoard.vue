<script setup>
import { ref } from 'vue'
import { showFailToast } from 'vant'

const props = defineProps({
  timers: {
    type: Array,
    default: () => []
  },
  busy: {
    type: Boolean,
    default: false
  },
  maxTimers: {
    type: Number,
    default: 4
  }
})

const emit = defineEmits(['start', 'toggle', 'cancel', 'acknowledge'])

const customLabel = ref('')
const customMinutes = ref('')

const quickLabels = ['焖饭', '炖汤', '焯水', '蒸菜']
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

function formatRemaining(milliseconds) {
  const totalSeconds = Math.max(0, Math.ceil(Number(milliseconds || 0) / 1000))
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  return hours
    ? `${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
    : `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

function progressPercent(timer) {
  const totalMillis = Number(timer?.durationSeconds || 0) * 1000
  if (!totalMillis) return timer?.status === 'completed' ? 100 : 0
  if (timer?.status === 'completed') return 100
  const remaining = Math.max(0, Number(timer?.remainingMillis || 0))
  return Math.min(100, Math.max(0, Math.round((totalMillis - remaining) / totalMillis * 100)))
}

function statusText(status) {
  if (status === 'completed') return '到时间啦!'
  if (status === 'paused') return '已暂停'
  return '计时中'
}

function startPreset(preset) {
  if (props.busy) return
  const baseLabel = customLabel.value.trim()
  const finalLabel = baseLabel ? `${baseLabel} · ${preset.label}` : preset.label
  emit('start', { durationSeconds: preset.durationSeconds, label: finalLabel })
  customLabel.value = ''
}

function startCustom() {
  if (props.busy) return
  const minutes = Number(customMinutes.value)
  if (!Number.isInteger(minutes) || minutes < 1 || minutes > 1440) {
    showFailToast('请输入 1 至 1440 之间的整数分钟')
    return
  }
  const baseLabel = customLabel.value.trim()
  const finalLabel = baseLabel ? `${baseLabel} · ${minutes} 分钟` : `${minutes} 分钟`
  emit('start', { durationSeconds: minutes * 60, label: finalLabel })
  customMinutes.value = ''
  customLabel.value = ''
}
</script>

<template>
  <section class="multi-timer-board">
    <section v-if="timers.length" class="burners-section">
      <div class="section-meta">
        <span>当前灶台</span>
        <strong>{{ timers.length }}/{{ maxTimers }}</strong>
      </div>

      <div class="burners-grid">
        <article
          v-for="timer in timers"
          :key="timer.id"
          class="burner-card"
          :class="[`status-${timer.status}`]"
        >
          <div class="burner-head">
            <span class="slot-tag">{{ timer.id }}号灶</span>
            <span class="status-tag">{{ statusText(timer.status) }}</span>
          </div>

          <strong class="burner-label">{{ timer.label || '做菜倒计时' }}</strong>

          <div class="burner-clock">
            {{ timer.status === 'completed' ? '00:00' : formatRemaining(timer.remainingMillis) }}
          </div>

          <div class="burner-progress-track">
            <div class="burner-progress-fill" :style="{ width: `${progressPercent(timer)}%` }"></div>
          </div>

          <div v-if="timer.status === 'completed'" class="burner-actions single">
            <button class="btn-solid" type="button" :disabled="busy" @click="emit('acknowledge', timer.id)">
              知道了
            </button>
          </div>
          <div v-else class="burner-actions">
            <button class="btn-solid" type="button" :disabled="busy" @click="emit('toggle', timer.id)">
              {{ timer.status === 'running' ? '暂停' : '继续' }}
            </button>
            <button class="btn-ghost" type="button" :disabled="busy" @click="emit('cancel', timer.id)">
              取消
            </button>
          </div>
        </article>
      </div>
    </section>

    <section v-if="timers.length < maxTimers" class="add-burner-card">
      <div class="add-head">
        <h3>{{ timers.length ? '加开新炉灶计时' : '选择预设时长或自定义计时' }}</h3>
        <small>支持最多 {{ maxTimers }} 路并行计时</small>
      </div>

      <div class="quick-labels">
        <button
          v-for="name in quickLabels"
          :key="name"
          type="button"
          :class="{ selected: customLabel === name }"
          @click="customLabel = customLabel === name ? '' : name"
        >
          {{ name }}
        </button>
      </div>

      <van-field
        v-model="customLabel"
        label="灶台备注"
        placeholder="选填，如：焖饭 / 炖红烧肉"
        maxlength="24"
        clearable
      />

      <div class="timer-presets">
        <button
          v-for="preset in timerPresets"
          :key="preset.durationSeconds"
          class="preset-chip"
          type="button"
          :disabled="busy"
          @click="startPreset(preset)"
        >
          {{ preset.label }}
        </button>
      </div>

      <div class="custom-duration-row">
        <van-field
          v-model="customMinutes"
          type="number"
          inputmode="numeric"
          label="自定义"
          placeholder="1 至 1440 分钟"
        />
        <van-button
          type="primary"
          :loading="busy"
          :disabled="!customMinutes"
          @click="startCustom"
        >
          开启灶台
        </van-button>
      </div>
    </section>

    <p v-else class="full-notice">
      已开启全部 {{ maxTimers }} 个灶台计时，关闭或取消任意一个后可继续添加。
    </p>
  </section>
</template>

<style scoped>
.multi-timer-board {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.section-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.section-meta strong {
  padding: 2px 9px;
  border-radius: 999px;
  background: var(--brand-soft);
  color: var(--brand-dark);
  font-size: 12px;
}

.burners-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.burner-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 16px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.burner-card.status-completed {
  border-color: #d6765c;
  background: linear-gradient(180deg, #fff8f3 0%, #fde6dc 100%);
}

.burner-card.status-paused {
  background: #fbf5eb;
}

.burner-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.slot-tag {
  padding: 2px 7px;
  border-radius: 999px;
  background: #f5e5cf;
  color: #7d4e2a;
  font-size: 11px;
  font-weight: 700;
}

.status-tag {
  font-size: 11px;
  font-weight: 700;
  color: var(--brand-dark);
}

.burner-card.status-completed .status-tag {
  color: #c24b33;
}

.burner-card.status-paused .status-tag {
  color: var(--text-secondary);
}

.burner-label {
  overflow: hidden;
  color: var(--text-primary);
  font-size: 13px;
  font-weight: 700;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.burner-clock {
  color: var(--text-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 24px;
  font-weight: 800;
  letter-spacing: 0.5px;
  line-height: 1.1;
}

.burner-progress-track {
  height: 5px;
  overflow: hidden;
  border-radius: 999px;
  background: #f4e2ca;
}

.burner-progress-fill {
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ebb073 0%, #dc8e4a 100%);
  transition: width 0.45s linear;
}

.burner-card.status-completed .burner-progress-fill {
  background: #d6684f;
}

.burner-actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 6px;
  margin-top: 2px;
}

.burner-actions.single {
  grid-template-columns: 1fr;
}

.burner-actions button {
  height: 30px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
}

.btn-solid {
  border: 1px solid #c87a38;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
}

.btn-ghost {
  border: 1px solid var(--hairline-border);
  background: #fffdf8;
  color: var(--text-secondary);
}

.add-burner-card {
  padding: 14px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 16px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.add-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.add-head h3 {
  margin: 0;
  color: var(--text-primary);
  font-size: 14.5px;
  font-weight: 700;
}

.add-head small {
  color: var(--text-muted);
  font-size: 11px;
}

.quick-labels {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-bottom: 10px;
}

.quick-labels button {
  padding: 4px 11px;
  border: 1px solid var(--hairline-border);
  border-radius: 999px;
  background: var(--card-warm);
  color: var(--text-secondary);
  font-size: 12px;
  font-weight: 600;
}

.quick-labels button.selected {
  border-color: #c87a38;
  background: var(--brand-soft);
  color: var(--brand-dark);
}

.add-burner-card :deep(.van-field) {
  margin-bottom: 10px;
  padding: 8px 11px;
  border: 1.5px solid var(--hairline-soft);
  border-radius: 11px;
  background: var(--page-background);
}

.timer-presets {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 7px;
  margin-bottom: 12px;
}

.preset-chip {
  height: 36px;
  padding: 0 4px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 10px;
  background: #fffdf8;
  color: var(--brand-dark);
  font-size: 12.5px;
  font-weight: 600;
}

.custom-duration-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 8px;
  align-items: center;
}

.custom-duration-row :deep(.van-field) {
  margin-bottom: 0;
}

.custom-duration-row :deep(.van-button) {
  height: 40px;
  padding: 0 16px;
  border-radius: 12px;
  font-weight: 700;
}

.full-notice {
  margin: 4px 0 0;
  padding: 11px 14px;
  border: 1px dashed var(--hairline-border);
  border-radius: 12px;
  background: var(--card-warm);
  color: var(--text-secondary);
  font-size: 12.5px;
  text-align: center;
}
</style>
