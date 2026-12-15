<script setup>
import { computed, ref } from 'vue'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import { useRouter } from 'vue-router'
import NameEditorPopup from '../components/NameEditorPopup.vue'
import JournalNavBar from '../components/JournalNavBar.vue'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const editorVisible = ref(false)
const editorMode = ref('create')
const editingPlan = ref(null)
const canDeletePlans = computed(() => store.state.plans.length > 1)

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

async function openCreate() {
  if (!await guardWriteAccess()) return
  editorMode.value = 'create'
  editingPlan.value = null
  editorVisible.value = true
}

async function openRename(plan) {
  if (!await guardWriteAccess()) return
  editorMode.value = 'rename'
  editingPlan.value = plan
  editorVisible.value = true
}

async function saveName(name) {
  if (!await guardWriteAccess()) return
  try {
    if (editorMode.value === 'create') await store.createPlan(name)
    else await store.renamePlan(editingPlan.value.id, name)
    editorVisible.value = false
    showSuccessToast(editorMode.value === 'create' ? '方案已创建' : '名称已更新')
  } catch (error) {
    showFailToast(error.message || '操作失败')
  }
}

async function selectPlan(plan) {
  try {
    await store.selectPlan(plan.id)
    router.replace('/')
  } catch (error) {
    showFailToast(error.message || '切换失败')
  }
}

async function clearPlan(plan) {
  if (!await guardWriteAccess()) return
  try {
    const recipeCount = await store.getPlanRecipeCount(plan.id)
    await showConfirmDialog({ title: '清空方案', message: `“${plan.name}”中共有 ${recipeCount} 道菜谱，将同时删除关联图片。此操作无法恢复。`, confirmButtonText: '清空' })
    await store.clearPlan(plan.id)
    showSuccessToast('方案已清空')
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
}

async function deletePlan(plan) {
  if (!await guardWriteAccess()) return
  try {
    const impact = await store.getPlanImpact(plan.id)
    await showConfirmDialog({ title: '删除方案', message: `“${plan.name}”包含 ${impact.categoryCount} 个分类、${impact.recipeCount} 道菜谱和 ${impact.imageCount} 张图片，删除后无法恢复。`, confirmButtonText: '删除' })
    await store.deletePlan(plan.id)
    showSuccessToast('方案已删除')
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
}
</script>

<template>
  <section class="page">
    <JournalNavBar title="方案管理" @back="router.back()" />
    <header class="page-header manage-header">
      <p class="page-subtitle">每个方案保存一组独立的菜谱和分类</p>
    </header>

    <section class="surface">
      <van-cell-group inset>
        <van-cell
          v-for="plan in store.state.plans"
          :key="plan.id"
          :title="plan.name"
          :label="plan.id === store.state.selectedPlanId ? '当前使用中' : '点击切换到此方案'"
          is-link
          @click="selectPlan(plan)"
        >
          <template #right-icon>
            <div class="plan-actions" @click.stop>
              <van-button size="small" plain type="primary" @click="openRename(plan)">改名</van-button>
              <van-button size="small" plain type="danger" :disabled="!canDeletePlans" @click="deletePlan(plan)">删除</van-button>
            </div>
          </template>
        </van-cell>
      </van-cell-group>
    </section>

    <section v-if="store.currentPlan.value" class="surface">
      <van-cell title="清空当前方案" label="保留方案和分类，删除全部菜谱和图片" is-link @click="clearPlan(store.currentPlan.value)" />
    </section>

    <div class="page-actions safe-area-bottom">
      <van-button block type="primary" icon="plus" @click="openCreate">新建方案</van-button>
    </div>

    <NameEditorPopup
      v-model:show="editorVisible"
      :title="editorMode === 'create' ? '新建方案' : '重命名方案'"
      :initial-value="editingPlan?.name || ''"
      placeholder="输入方案名称"
      @submit="saveName"
    />
  </section>
</template>

<style scoped>
.manage-header {
  padding: 0 0 14px;
}

.manage-header :deep(.van-nav-bar) {
  background: transparent;
}

.manage-header .page-subtitle {
  margin: 0 20px;
}

.plan-actions {
  display: flex;
  gap: 8px;
}

.plan-actions :deep(.van-button) {
  border-radius: 16px;
}

.surface :deep(.van-cell) {
  padding: 15px 14px;
}

.surface :deep(.van-cell__title) {
  color: var(--text-primary);
  font-weight: 600;
}

.surface :deep(.van-cell__label) {
  margin-top: 4px;
  color: var(--text-secondary);
}

.page-actions {
  margin: 24px 20px 28px;
}

.page-actions :deep(.van-button) {
  min-height: 44px;
  border-radius: 22px;
}
</style>
