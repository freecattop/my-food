<script setup>
import { computed, onMounted, ref } from 'vue'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const loading = ref(true)
const importing = ref(false)
const pickerVisible = ref(false)
const importResult = ref(null)
const targetPlanId = ref(0)
const customRecipeTitle = ref('')
const targetPlanRecipes = ref([])
const preview = computed(() => store.state.importPreview)
const isRecipe = computed(() => preview.value?.type === 'recipe')
const typeLabel = computed(() => ({ recipe: '单菜谱分享', plan: '整方案分享', backup: '数据迁移包' }[preview.value?.type] || '导入包'))
const targetPlanName = computed(() => store.state.plans.find((plan) => plan.id === targetPlanId.value)?.name || '请选择方案')
const originalRecipeTitle = computed(() => preview.value?.recipeTitles?.[0] || '')
const hasDuplicateTitle = computed(() => {
  const title = customRecipeTitle.value.trim()
  return Boolean(isRecipe.value && title && targetPlanRecipes.value.some((recipe) => String(recipe.title || '').trim() === title))
})

async function guardWriteAccess() {
  if (!store.state.license?.readOnly && !store.state.license?.clockTampered) return true
  try {
    await showConfirmDialog({
      title: '当前为只读模式',
      message: '试用期已结束，当前为只读模式（仍可正常查看与导出备份）。是否前往输入激活码解锁全部功能？',
      confirmButtonText: '去激活',
      cancelButtonText: '暂不'
    })
    router.push('/license')
  } catch {
    // 用户取消前往授权页。
  }
  return false
}

function formatDate(timestamp) {
  if (!timestamp) return '未知时间'
  return new Date(timestamp).toLocaleString('zh-CN', { hour12: false })
}

async function loadPreview() {
  loading.value = true
  try {
    if (!store.state.initialized) await store.refresh()
    if (!preview.value) await store.prepareImportFromPendingUri()
    targetPlanId.value = store.state.selectedPlanId
    if (preview.value?.type === 'recipe') {
      customRecipeTitle.value = originalRecipeTitle.value
      await loadTargetPlanRecipes()
    }
  } catch (error) {
    showFailToast(error.message || '读取导入包失败')
    router.replace('/data-share')
  } finally {
    loading.value = false
  }
}

async function loadTargetPlanRecipes() {
  if (!targetPlanId.value) {
    targetPlanRecipes.value = []
    return
  }
  try {
    targetPlanRecipes.value = await store.searchRecipes(0, '', targetPlanId.value)
  } catch {
    targetPlanRecipes.value = []
  }
}

async function choosePlan(plan) {
  targetPlanId.value = plan.id
  pickerVisible.value = false
  await loadTargetPlanRecipes()
}

function restoreOriginalTitle() {
  customRecipeTitle.value = originalRecipeTitle.value
}

async function commitImport() {
  if (!preview.value || importing.value) return
  if (!await guardWriteAccess()) return
  if (isRecipe.value && !targetPlanId.value) {
    showFailToast('请选择目标方案')
    return
  }
  if (isRecipe.value && !customRecipeTitle.value.trim()) {
    showFailToast('菜谱名称不能为空')
    return
  }
  importing.value = true
  try {
    const importType = preview.value.type
    const result = await store.commitImport(
      preview.value.previewToken,
      isRecipe.value ? targetPlanId.value : 0,
      isRecipe.value ? customRecipeTitle.value.trim() : ''
    )
    if (importType === 'recipe') {
      showSuccessToast('菜谱已导入')
      router.replace(`/recipe/${result.recipeId}`)
    } else if (importType === 'plan') {
      showSuccessToast('方案已导入')
      router.replace('/')
    } else {
      importResult.value = result
    }
  } catch (error) {
    showFailToast(error.message || '导入失败')
  } finally {
    importing.value = false
  }
}

async function cancelPreview() {
  try {
    await store.discardImportPreview(preview.value?.previewToken)
  } finally {
    router.replace('/data-share')
  }
}

function enterImportedPlan() {
  if (importResult.value?.planId) store.selectPlan(importResult.value.planId).finally(() => router.replace('/'))
}

onBeforeRouteLeave(async () => {
  if (!importResult.value && preview.value) {
    await store.discardImportPreview(preview.value.previewToken)
  }
})

onMounted(loadPreview)
</script>

<template>
  <section class="page import-preview-page">
    <van-nav-bar title="导入预览" left-text="取消" left-arrow @click-left="cancelPreview" />
    <van-loading v-if="loading" class="page-loading" vertical>正在校验导入包</van-loading>
    <template v-else-if="importResult">
      <section class="preview-card result-card">
        <van-icon name="success" size="34" />
        <h1>迁移导入完成</h1>
        <p>已导入 {{ importResult.importedPlanCount }} 个方案和 {{ importResult.importedRecipeCount }} 道菜谱。</p>
        <van-button block type="primary" @click="enterImportedPlan">进入导入方案</van-button>
      </section>
    </template>
    <template v-else-if="preview">
      <section class="preview-card">
        <span class="type-badge">{{ typeLabel }}</span>
        <h1>准备导入</h1>
        <p>导出时间：{{ formatDate(preview.exportedAt) }}</p>
        <div class="stats-grid">
          <span><strong>{{ preview.stats?.planCount || 0 }}</strong>方案</span>
          <span><strong>{{ preview.stats?.categoryCount || 0 }}</strong>分类</span>
          <span><strong>{{ preview.stats?.recipeCount || 0 }}</strong>菜谱</span>
          <span><strong>{{ preview.stats?.imageCount || 0 }}</strong>图片</span>
        </div>
      </section>

      <section v-if="isRecipe" class="preview-card target-card">
        <h2>导入目标方案</h2>
        <van-cell :title="targetPlanName" is-link @click="pickerVisible = true" />
      </section>

      <section class="preview-card">
        <h2>菜谱预览</h2>
        <template v-if="isRecipe">
          <van-field v-model="customRecipeTitle" label="菜谱名称" maxlength="60" show-word-limit clearable placeholder="输入自定义菜谱名称" />
          <div class="title-actions">
            <button v-if="customRecipeTitle !== originalRecipeTitle" type="button" @click="restoreOriginalTitle">恢复原名</button>
            <p v-if="hasDuplicateTitle" class="duplicate-title-note"><van-icon name="info-o" />目标方案中已有同名菜谱，可修改名称以便区分</p>
          </div>
        </template>
        <template v-else>
          <p v-if="!preview.recipeTitles?.length" class="empty-copy">包内没有可显示的菜谱标题</p>
          <van-cell v-for="title in preview.recipeTitles" :key="title" :title="title" icon="notes-o" />
        </template>
      </section>

      <footer class="import-actions safe-area-bottom">
        <van-button block type="primary" :loading="importing" @click="commitImport">确认导入</van-button>
      </footer>
    </template>

    <van-popup v-model:show="pickerVisible" position="bottom" round>
      <section class="plan-picker safe-area-bottom">
        <h2>选择目标方案</h2>
        <van-cell v-for="plan in store.state.plans" :key="plan.id" :title="plan.name" :value="targetPlanId === plan.id ? '已选择' : ''" is-link @click="choosePlan(plan)" />
      </section>
    </van-popup>
  </section>
</template>

<style scoped>
.import-preview-page { padding-bottom: 92px; }
.preview-card { margin: 16px 20px; padding: 16px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }
.preview-card h1 { margin: 12px 0 4px; color: var(--text-primary); font-size: 22px; }
.preview-card h2 { margin: 0 0 10px; color: var(--text-primary); font-size: 17px; }
.preview-card p { margin: 7px 0; color: var(--text-secondary); font-size: 14px; line-height: 1.6; }
.type-badge { display: inline-block; padding: 4px 9px; border-radius: 12px; background: var(--wood-soft); color: #9a714c; font-size: 12px; }
.stats-grid { display: grid; grid-template-columns: repeat(4, 1fr); margin-top: 16px; border-top: 1px solid var(--hairline-border); padding-top: 13px; text-align: center; color: var(--text-secondary); font-size: 12px; }
.stats-grid strong { display: block; margin-bottom: 3px; color: var(--brand-color); font-size: 20px; }
.target-card :deep(.van-cell) { padding: 8px 0; }
.preview-card :deep(.van-cell) { padding: 12px 0; }
.preview-card :deep(.van-field) { padding: 10px 0; }
.title-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-top: 5px; }
.title-actions button { padding: 5px 8px; border: 0; border-radius: 12px; background: var(--brand-soft); color: var(--brand-color); font-size: 12px; }
.title-actions .duplicate-title-note { display: inline-flex; align-items: flex-start; gap: 4px; margin: 0; color: #9a714c; font-size: 12px; line-height: 1.5; }
.duplicate-title-note .van-icon { flex: 0 0 auto; margin-top: 2px; }
.empty-copy { margin-bottom: 0; }
.import-actions { position: fixed; right: 0; bottom: 0; left: 0; z-index: 3; padding: 14px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px)); border-top: 1px solid var(--hairline-border); background: var(--card-background); }
.import-actions :deep(.van-button), .result-card :deep(.van-button) { height: 44px; border-radius: 22px; }
.result-card { margin-top: 48px; text-align: center; }
.result-card > .van-icon { color: var(--brand-color); }
.plan-picker { padding: 20px 0 0; }
.plan-picker h2 { margin: 0 20px 12px; color: var(--text-primary); font-size: 18px; }
</style>
