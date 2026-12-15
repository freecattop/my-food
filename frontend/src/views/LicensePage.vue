<script setup>
import { computed, onMounted, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import { useRouter } from 'vue-router'
import { copyText } from '../utils/bridge'
import { useAppStore } from '../stores/app'
import JournalNavBar from '../components/JournalNavBar.vue'

const router = useRouter()
const store = useAppStore()
const code = ref('')
const activating = ref(false)
const exporting = ref(false)
const license = computed(() => store.state.license)
const isReadOnly = computed(() => license.value?.readOnly || license.value?.clockTampered)

function formatActivationCode(value) {
  const normalized = String(value || '').replace(/[\s-]/g, '').toUpperCase()
  if (!normalized) return ''
  if (!normalized.startsWith('BF1')) return normalized.replace(/(.{4})/g, '$1-').replace(/-$/, '')
  const body = normalized.slice(3).replace(/(.{4})/g, '$1-').replace(/-$/, '')
  return `BF1-${body}`
}

function handleCodeInput(value) {
  code.value = formatActivationCode(value)
}

function formatDate(value) {
  const timestamp = Number(value || 0)
  if (!timestamp) return '永久有效'
  return new Date(timestamp).toLocaleString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false
  })
}

const statusTitle = computed(() => {
  if (license.value?.clockTampered) return '系统时间异常'
  if (license.value?.permanent) return '永久正式版 · 已激活'
  if (license.value?.activated) return `已激活 · 有效至 ${formatDate(license.value.licenseExpireAt)}`
  if (license.value?.status === 'trial') {
    const minutes = Number(license.value.remainingMinutes || 0)
    return minutes < 1440 ? `试用版 · 剩余 ${minutes} 分钟` : `试用版 · 剩余 ${license.value.remainingDays} 天`
  }
  return '已到期 · 仅查看与导出'
})

const statusBadge = computed(() => {
  if (license.value?.clockTampered) return '时间异常'
  if (license.value?.permanent) return '永久正式版'
  if (license.value?.activated) return '限时授权'
  if (license.value?.status === 'trial') return '试用版'
  return '只读保护'
})

async function copyDeviceCode() {
  try {
    await copyText(license.value?.deviceCode || '')
    showSuccessToast('设备码已复制')
  } catch (error) {
    showFailToast(error.message || '复制失败')
  }
}

async function activate() {
  if (!code.value.trim() || activating.value) return
  activating.value = true
  try {
    const result = await store.activateLicense(code.value)
    code.value = ''
    showSuccessToast(result?.message || '激活成功')
  } catch (error) {
    showFailToast(error.message || '激活失败')
  } finally {
    activating.value = false
  }
}

async function exportBackup() {
  if (exporting.value) return
  exporting.value = true
  try {
    await store.exportAllBackup()
    showSuccessToast('已打开系统分享面板')
  } catch (error) {
    showFailToast(error.message || '导出备份失败')
  } finally {
    exporting.value = false
  }
}

onMounted(() => store.refreshLicense().catch((error) => showFailToast(error.message || '读取授权状态失败')))
</script>

<template>
  <section class="page license-page">
    <JournalNavBar title="授权激活" @back="router.back()" />
    <section class="license-card status-card" :class="{ warning: isReadOnly }">
      <van-icon :name="license?.permanent || license?.activated ? 'certificate' : 'shield-o'" size="30" />
      <div><span class="status-badge">{{ license ? statusBadge : '读取中' }}</span><h1>{{ statusTitle }}</h1><p v-if="license?.status === 'trial'">试用到期：{{ formatDate(license?.trialExpireAt) }}</p><p v-else-if="license?.clockTampered">请校正系统时间后重新打开应用。</p><p v-else>授权仅保存在当前设备，数据仍可随时导出备份。</p></div>
    </section>

    <section v-if="isReadOnly" class="license-card readonly-card">
      <h2>只读与备份保护模式</h2>
      <p>当前仍可查看菜谱、冰箱和下厨统计，也可导出菜谱或完整备份。新增、编辑、删除、导入和制作功能将在激活后恢复。</p>
      <van-button block plain type="primary" @click="router.push('/data-share')">去备份数据</van-button>
    </section>

    <section class="license-card">
      <h2>本机设备码</h2>
      <p>发码时请提供下方设备码。激活码仅绑定本机，不会上传任何数据。</p>
      <div class="device-code"><strong>{{ license?.deviceCode || '正在读取' }}</strong><van-button size="small" plain type="primary" @click="copyDeviceCode">复制</van-button></div>
    </section>

    <section class="license-card">
      <h2>输入激活码</h2>
      <p v-if="!license?.publicKeyConfigured" class="configuration-note">当前版本尚未配置授权公钥，无法验证正式激活码。</p>
      <van-field :model-value="code" label="激活码" placeholder="BF1-XXXX-..." clearable autocomplete="off" @update:model-value="handleCodeInput" />
      <van-button block type="primary" :loading="activating" :disabled="!code.trim()" @click="activate">立即激活</van-button>
    </section>

    <section v-if="isReadOnly" class="license-card backup-card">
      <h2>先保护本地数据</h2>
      <p>激活前也可以先导出全部方案、菜谱和图片，便于迁移到其他设备。</p>
      <van-button block plain type="primary" :loading="exporting" @click="exportBackup">导出全部数据备份</van-button>
    </section>
  </section>
</template>

<style scoped>
.license-page { padding-bottom: 32px; }
.license-card { margin: 16px 20px; padding: 16px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }
.status-card { display: flex; align-items: flex-start; gap: 12px; border-color: var(--hairline-border); background: var(--brand-soft); color: var(--brand-dark); }
.status-card.warning { border-color: #ead9c7; background: var(--wood-soft); color: #9a714c; }
.status-card h1, .license-card h2 { margin: 0; color: var(--text-primary); font-size: 18px; }
.status-card h1 { font-size: 17px; }
.status-badge { display: inline-flex; margin-bottom: 6px; padding: 3px 8px; border-radius: 10px; background: rgba(220, 142, 74, 0.16); color: var(--brand-dark); font-size: 11px; }
.status-card p, .license-card p { margin: 7px 0 0; color: var(--text-secondary); font-size: 13px; line-height: 1.65; }
.readonly-card { background: #fffdf9; }
.readonly-card :deep(.van-button) { margin-top: 14px; border-radius: 20px; }
.device-code { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-top: 14px; padding: 13px; border: 1px dashed var(--brand-color); border-radius: 10px; background: #fff; }
.device-code strong { color: var(--text-primary); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 18px; letter-spacing: 1px; }
.license-card :deep(.van-field) { margin: 14px 0; padding: 10px 0; border-bottom: 1px solid var(--hairline-border); }
.license-card :deep(.van-button--primary) { min-height: 44px; border-radius: 22px; }
.configuration-note { color: #9a714c !important; }
.backup-card :deep(.van-button) { margin-top: 14px; border-radius: 22px; }
</style>
