<script setup>
import { computed, ref } from 'vue'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import { useRouter } from 'vue-router'
import NameEditorPopup from '../components/NameEditorPopup.vue'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const editorVisible = ref(false)
const editorMode = ref('create')
const editingCategory = ref(null)
const currentPlan = computed(() => store.currentPlan.value)

function openCreate() {
  editorMode.value = 'create'
  editingCategory.value = null
  editorVisible.value = true
}

function openRename(category) {
  editorMode.value = 'rename'
  editingCategory.value = category
  editorVisible.value = true
}

async function saveName(name) {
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
  try {
    await showConfirmDialog({ title: '删除分类', message: `“${category.name}”中的菜谱将移入未分类。`, confirmButtonText: '删除' })
    await store.deleteCategory(category.id)
    showSuccessToast('分类已删除')
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
}
</script>

<template>
  <section class="page">
    <header class="page-header manage-header">
      <van-nav-bar title="分类管理" left-text="返回" left-arrow @click-left="router.back()" />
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
  padding: 0 0 12px;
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

.page-actions {
  margin: 20px 16px 0;
}
</style>
