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
const editingCategory = ref(null)
const currentPlan = computed(() => store.currentPlan.value)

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
  editingCategory.value = null
  editorVisible.value = true
}

async function openRename(category) {
  if (!await guardWriteAccess()) return
  editorMode.value = 'rename'
  editingCategory.value = category
  editorVisible.value = true
}

async function saveName(name) {
  if (!await guardWriteAccess()) return
  try {
    if (editorMode.value === 'create') await store.createCategory(currentPlan.value.id, name)
    else await store.renameCategory(editingCategory.value.id, name)
    editorVisible.value = false
    showSuccessToast(editorMode.value === 'create' ? '分类已创建' : '名称已更新')
  } catch (error) {
    showFailToast(error.message || '操作失败')
  }
}

async function deleteCategory(category) {
  if (!await guardWriteAccess()) return
  try {
    const recipeCount = await store.getCategoryRecipeCount(category.id)
    await showConfirmDialog({ title: '删除分类', message: `“${category.name}”下共有 ${recipeCount} 道菜谱，删除后将移入未分类。`, confirmButtonText: '删除' })
    await store.deleteCategory(category.id)
    showSuccessToast('分类已删除')
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
}
</script>

<template>
  <section class="page">
    <JournalNavBar title="分类管理" @back="router.back()" />
    <header class="page-header manage-header">
      <p class="page-subtitle">{{ currentPlan?.name || '' }}中的菜谱分类</p>
    </header>

    <section class="surface">
      <van-cell-group inset>
        <van-cell v-for="category in store.state.categories" :key="category.id" :title="category.name" :label="category.system ? '系统分类，不可修改' : '删除后菜谱将移入未分类'">
          <template #right-icon>
            <div v-if="!category.system" class="category-actions">
              <van-button size="small" plain type="primary" @click="openRename(category)">改名</van-button>
              <van-button size="small" plain type="danger" @click="deleteCategory(category)">删除</van-button>
            </div>
          </template>
        </van-cell>
      </van-cell-group>
    </section>

    <div class="page-actions safe-area-bottom">
      <van-button block type="primary" icon="plus" @click="openCreate">新建分类</van-button>
    </div>

    <NameEditorPopup
      v-model:show="editorVisible"
      :title="editorMode === 'create' ? '新建分类' : '重命名分类'"
      :initial-value="editingCategory?.name || ''"
      placeholder="输入分类名称"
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

.category-actions {
  display: flex;
  gap: 8px;
}

.category-actions :deep(.van-button) {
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
