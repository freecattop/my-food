<script setup>
import { computed, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const busy = ref('')
const currentPlan = computed(() => store.currentPlan.value)
const cooking = computed(() => Boolean(store.state.activeCooking))

async function pickImport() {
  if (cooking.value) {
    showFailToast('正在制作菜谱中，请先结束制作后再导入')
    return
  }
  busy.value = 'import'
  try {
    const result = await store.pickImportFile()
    if (!result?.cancelled) router.push('/import-preview')
  } catch (error) {
    showFailToast(error.message || '选择导入文件失败')
  } finally {
    busy.value = ''
  }
}

async function scanRecipeQrCode() {
  if (cooking.value) {
    showFailToast('正在制作菜谱中，请先结束制作后再导入')
    return
  }
  busy.value = 'scan'
  try {
    await store.scanRecipeQrCode()
    router.push('/import-preview')
  } catch (error) {
    if (error.message !== '已取消扫码') showFailToast(error.message || '扫描二维码失败')
  } finally {
    busy.value = ''
  }
}

async function exportPlan() {
  if (!currentPlan.value) return
  busy.value = 'plan'
  try {
    await store.exportPlan(currentPlan.value.id)
    showSuccessToast('已打开系统分享面板')
  } catch (error) {
    showFailToast(error.message || '导出方案失败')
  } finally {
    busy.value = ''
  }
}

async function exportBackup() {
  busy.value = 'backup'
  try {
    await store.exportAllBackup()
    showSuccessToast('已打开系统分享面板')
  } catch (error) {
    showFailToast(error.message || '备份失败')
  } finally {
    busy.value = ''
  }
}
</script>

<template>
  <section class="page data-share-page">
    <van-nav-bar title="数据与分享" left-text="返回" left-arrow @click-left="router.back()" />
    <section class="share-card">
      <div class="card-heading"><van-icon name="down" size="20" /><h2>导入菜谱包</h2></div>
      <p>从手机文件管理器选择 `.myrecipe` 文件，导入前会先验证并展示预览。</p>
      <p v-if="cooking" class="locked-note">制作进行中，结束制作后才能导入数据。</p>
      <van-button block plain type="primary" :loading="busy === 'import'" :disabled="cooking" @click="pickImport">选择 .myrecipe 文件</van-button>
      <van-button block plain type="primary" :loading="busy === 'scan'" :disabled="cooking" @click="scanRecipeQrCode">扫描菜谱二维码</van-button>
    </section>

    <section class="share-card">
      <div class="card-heading"><van-icon name="share-o" size="20" /><h2>导出与分享</h2></div>
      <p>导出的菜谱包只包含本地菜谱、分类和实际引用图片，不含账号或设备信息。</p>
      <van-cell :title="`分享当前方案${currentPlan ? `：${currentPlan.name}` : ''}`" label="导出当前方案的全部菜谱与图片" is-link @click="exportPlan">
        <template #right-icon><van-loading v-if="busy === 'plan'" size="18" /><van-icon v-else name="arrow" /></template>
      </van-cell>
      <van-cell title="备份全部方案" label="生成全量迁移包，用于迁移到新设备" is-link @click="exportBackup">
        <template #right-icon><van-loading v-if="busy === 'backup'" size="18" /><van-icon v-else name="arrow" /></template>
      </van-cell>
    </section>

    <section class="share-card about-card">
      <div class="card-heading"><van-icon name="info-o" size="20" /><h2>关于《蓝味食笺》</h2></div>
      <van-cell title="使用指南与功能说明" label="了解多方案管理、厨房防息屏倒计时与离线分享" is-link @click="router.push('/guide')" />
      <p>所有数据仅保存在当前设备。本应用没有账号体系、没有云端同步，也不申请网络权限。</p>
      <span>当前版本 0.1.0</span>
    </section>
  </section>
</template>

<style scoped>
.data-share-page { padding-bottom: 28px; }
.share-card { margin: 16px 20px; padding: 16px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }
.card-heading { display: flex; align-items: center; gap: 8px; color: var(--brand-color); }
.card-heading h2 { margin: 0; color: var(--text-primary); font-size: 17px; }
.share-card p { margin: 11px 0 14px; color: var(--text-secondary); font-size: 14px; line-height: 1.65; }
.share-card :deep(.van-cell) { padding: 12px 0; }
.share-card :deep(.van-button + .van-button) { margin-top: 10px; }
.locked-note { padding: 9px; border: 1px solid #ead9c7; border-radius: 10px; background: var(--wood-soft); color: #9a714c !important; }
.about-card span { color: var(--text-secondary); font-size: 13px; }
</style>
