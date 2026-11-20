<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { showConfirmDialog, showFailToast, showSuccessToast } from 'vant'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const activeTab = ref('inventory')
const loading = ref(false)
const saving = ref(false)
const deletingBatch = ref(false)
const keyword = ref('')
const completeOnly = ref(false)
const editorVisible = ref(false)
const batchManaging = ref(false)
const selectedIds = ref([])
const items = ref([])
const recommendations = ref([])
const form = reactive({ id: 0, name: '', amount: '', storageType: 'fridge' })
const quickItems = ['鸡蛋', '番茄', '土豆', '五花肉', '鸡胸肉', '青菜', '豆腐', '葱', '姜', '蒜']
const storageLabels = { fridge: '冷藏', freezer: '冷冻', pantry: '常温' }

const filteredItems = computed(() => items.value.filter((item) => item.name.includes(keyword.value.trim())))
const groupedItems = computed(() => ['fridge', 'freezer', 'pantry'].map((storageType) => ({
  storageType,
  label: storageLabels[storageType],
  items: filteredItems.value.filter((item) => item.storageType === storageType)
})).filter((group) => group.items.length))
const selectedIdSet = computed(() => new Set(selectedIds.value))
const selectedCount = computed(() => selectedIds.value.length)
const allFilteredSelected = computed(() => filteredItems.value.length > 0
  && filteredItems.value.every((item) => selectedIdSet.value.has(item.id)))
const visibleRecommendations = computed(() => completeOnly.value ? recommendations.value.filter((item) => item.complete) : recommendations.value)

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

async function load() {
  if (!store.state.initialized) await store.refresh()
  if (!store.state.selectedPlanId) return
  loading.value = true
  try {
    const [inventory, result] = await Promise.all([store.listFridgeItems(), store.getFridgeRecommendations()])
    items.value = Array.isArray(inventory) ? inventory : []
    recommendations.value = Array.isArray(result) ? result : []
  } catch (error) {
    showFailToast(error.message || '读取冰箱失败')
  } finally {
    loading.value = false
  }
}

function clearSelection() {
  selectedIds.value = []
}

function exitBatchMode() {
  batchManaging.value = false
  clearSelection()
}

function toggleBatchMode() {
  if (batchManaging.value) {
    exitBatchMode()
    return
  }
  batchManaging.value = true
  editorVisible.value = false
}

function isSelected(id) {
  return selectedIdSet.value.has(id)
}

function toggleItem(id) {
  const ids = new Set(selectedIds.value)
  if (ids.has(id)) ids.delete(id)
  else ids.add(id)
  selectedIds.value = Array.from(ids)
}

function isGroupSelected(group) {
  return group.items.length > 0 && group.items.every((item) => isSelected(item.id))
}

function toggleGroupSelection(group) {
  const ids = new Set(selectedIds.value)
  const shouldSelect = !isGroupSelected(group)
  group.items.forEach((item) => {
    if (shouldSelect) ids.add(item.id)
    else ids.delete(item.id)
  })
  selectedIds.value = Array.from(ids)
}

function toggleAllSelection(checked) {
  const ids = new Set(selectedIds.value)
  filteredItems.value.forEach((item) => {
    if (checked) ids.add(item.id)
    else ids.delete(item.id)
  })
  selectedIds.value = Array.from(ids)
}

function handleInventoryRow(item) {
  if (batchManaging.value) {
    toggleItem(item.id)
    return
  }
  openEdit(item)
}

async function openAdd(name = '') {
  if (!await guardWriteAccess()) return
  form.id = 0
  form.name = name
  form.amount = ''
  form.storageType = 'fridge'
  editorVisible.value = true
}

async function openEdit(item) {
  if (!await guardWriteAccess()) return
  form.id = item.id
  form.name = item.name
  form.amount = item.amount || ''
  form.storageType = item.storageType
  editorVisible.value = true
}

async function saveItem() {
  if (saving.value) return
  if (!await guardWriteAccess()) return
  saving.value = true
  try {
    await store.saveFridgeItem({ ...form, planId: store.state.selectedPlanId })
    editorVisible.value = false
    showSuccessToast('已更新冰箱')
    await load()
  } catch (error) {
    showFailToast(error.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function removeItem(item) {
  if (!await guardWriteAccess()) return
  try {
    await showConfirmDialog({ title: '移除食材', message: `确定从冰箱移除“${item.name}”吗？`, confirmButtonText: '移除' })
    await store.deleteFridgeItem(item.id)
    await load()
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
}

async function deleteSelectedItems() {
  if (!selectedCount.value || deletingBatch.value) return
  if (!await guardWriteAccess()) return
  const count = selectedCount.value
  try {
    await showConfirmDialog({
      title: '批量移除食材',
      message: `确定从冰箱批量移除已选的 ${count} 样食材吗？`,
      confirmButtonText: '批量删除'
    })
    deletingBatch.value = true
    await store.deleteFridgeItems(selectedIds.value)
    await load()
    showSuccessToast(`已移除 ${count} 样食材`)
    exitBatchMode()
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    deletingBatch.value = false
  }
}

watch(activeTab, (tab) => {
  if (tab !== 'inventory') exitBatchMode()
})

onBeforeRouteLeave(() => {
  exitBatchMode()
})

onMounted(load)
</script>

<template>
  <section class="page fridge-page" :class="{ 'batch-managing': batchManaging }">
    <van-nav-bar title="我的冰箱" left-text="返回" left-arrow @click-left="router.back()" />
    <van-tabs v-model:active="activeTab" class="fridge-tabs" shrink>
      <van-tab title="冰箱库存" name="inventory">
        <section class="fridge-card quick-card">
          <h2>快捷补货</h2>
          <div class="quick-tags"><button v-for="name in quickItems" :key="name" type="button" @click="openAdd(name)">{{ name }}</button></div>
        </section>
        <section class="fridge-card inventory-card">
          <div class="inventory-toolbar">
            <van-search v-model="keyword" placeholder="搜索冰箱食材" />
            <button v-if="items.length" class="batch-toggle" type="button" @click="toggleBatchMode">{{ batchManaging ? '完成' : '批量管理' }}</button>
          </div>
          <van-loading v-if="loading" class="page-loading" vertical>正在读取库存</van-loading>
          <template v-else-if="groupedItems.length">
            <section v-for="group in groupedItems" :key="group.storageType" class="storage-group">
              <div class="storage-heading">
                <h2><van-icon :name="group.storageType === 'freezer' ? 'diamond-o' : group.storageType === 'pantry' ? 'bag-o' : 'records-o'" /> {{ group.label }}</h2>
                <button v-if="batchManaging" class="group-select" type="button" @click="toggleGroupSelection(group)">{{ isGroupSelected(group) ? '取消本区' : '全选本区' }}</button>
              </div>
              <article v-for="item in group.items" :key="item.id" class="inventory-row" :class="{ selected: isSelected(item.id), selectable: batchManaging }" role="button" tabindex="0" @click="handleInventoryRow(item)" @keydown.enter="handleInventoryRow(item)">
                <span v-if="batchManaging" class="selection-box" :class="{ checked: isSelected(item.id) }" aria-hidden="true"><van-icon v-if="isSelected(item.id)" name="success" /></span>
                <span class="item-name">{{ item.name }}</span><small>{{ item.amount || '数量未填写' }}</small><van-icon :name="batchManaging ? 'arrow' : 'edit'" />
              </article>
            </section>
          </template>
          <van-empty v-else description="冰箱还是空的，先添加常备食材吧" />
        </section>
        <van-button v-if="!batchManaging" class="add-fridge" round type="primary" icon="plus" @click="openAdd()">添加食材</van-button>
      </van-tab>
      <van-tab title="余料能做什么" name="recommendations">
        <section class="recommend-toolbar">
          <p>按现有食材匹配度排序</p>
          <van-switch v-model="completeOnly" size="20px" active-color="#6B8E9B" /><span>材料齐全</span>
        </section>
        <van-loading v-if="loading" class="page-loading" vertical>正在匹配菜谱</van-loading>
        <section v-else-if="visibleRecommendations.length" class="recommend-list">
          <article v-for="item in visibleRecommendations" :key="item.recipe.id" class="recommend-card" @click="router.push(`/recipe/${item.recipe.id}`)">
            <div><h2>{{ item.recipe.title }}</h2><p>已有 {{ item.matchedCount }}/{{ item.totalCount }} 种食材</p></div>
            <span :class="{ complete: item.complete }">{{ item.complete ? '材料齐全' : `缺 ${item.missingIngredients.length} 样` }}</span>
            <small v-if="!item.complete">{{ item.missingIngredients.map((ingredient) => ingredient.name).join('、') }}</small>
          </article>
        </section>
        <van-empty v-else description="暂时没有符合条件的菜谱" />
      </van-tab>
    </van-tabs>
    <footer v-if="batchManaging" class="batch-actions safe-area-bottom">
      <div class="batch-selection-summary">
        <van-checkbox :model-value="allFilteredSelected" shape="square" checked-color="#6B8E9B" @update:model-value="toggleAllSelection">全选</van-checkbox>
        <span>已选 {{ selectedCount }} 项</span>
      </div>
      <van-button type="danger" round :disabled="!selectedCount" :loading="deletingBatch" @click="deleteSelectedItems">批量删除</van-button>
    </footer>
    <van-popup v-model:show="editorVisible" position="bottom" round>
      <section class="fridge-editor safe-area-bottom">
        <h2>{{ form.id ? '编辑食材' : '添加食材' }}</h2>
        <van-field v-model="form.name" label="食材" placeholder="例如：番茄" maxlength="30" />
        <van-field v-model="form.amount" label="数量/备注" placeholder="例如：2个、500g" maxlength="60" />
        <div class="storage-picker"><span>存放区域</span><button v-for="(label, key) in storageLabels" :key="key" type="button" :class="{ active: form.storageType === key }" @click="form.storageType = key">{{ label }}</button></div>
        <div class="editor-actions"><van-button v-if="form.id" plain type="danger" @click="removeItem(form); editorVisible = false">删除</van-button><van-button type="primary" :loading="saving" @click="saveItem">保存</van-button></div>
      </section>
    </van-popup>
  </section>
</template>

<style scoped>
.fridge-page { padding-bottom: 100px; }
.fridge-page.batch-managing { padding-bottom: 108px; }
.fridge-tabs :deep(.van-tabs__nav) { margin: 0 20px; border: 1px solid var(--hairline-border); border-radius: 12px; background: var(--card-background); }
.fridge-tabs :deep(.van-tabs__line) { background: var(--brand-color); }
.fridge-card, .recommend-card { margin: 16px 20px; padding: 16px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }
.fridge-card h2, .recommend-card h2 { margin: 0; color: var(--text-primary); font-size: 17px; }
.quick-tags { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; }.quick-tags button, .storage-picker button { padding: 7px 11px; border: 1px solid var(--hairline-border); border-radius: 18px; background: #fff; color: var(--text-secondary); }.storage-picker button.active { border-color: var(--brand-color); background: var(--brand-color); color: #fff; }
.inventory-card { padding: 0 16px 12px; }
.inventory-toolbar { display: flex; align-items: center; gap: 8px; }
.inventory-toolbar :deep(.van-search) { flex: 1; min-width: 0; padding: 12px 0; }
.batch-toggle, .group-select { flex: 0 0 auto; border: 0; background: transparent; color: var(--brand-color); font-size: 13px; white-space: nowrap; }
.storage-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin: 13px 0 6px; }
.storage-heading h2 { margin: 0; color: var(--brand-color); font-size: 14px; }
.inventory-row { display: grid; width: 100%; grid-template-columns: minmax(0, 1fr) auto 20px; gap: 8px; min-height: 46px; align-items: center; border: 0; border-bottom: 1px solid var(--hairline-border); background: transparent; color: var(--text-primary); text-align: left; }
.inventory-row.selectable { grid-template-columns: 24px minmax(0, 1fr) auto 20px; cursor: pointer; }
.inventory-row.selected { background: #f7fafb; }
.inventory-row:focus-visible { outline: 2px solid var(--brand-color); outline-offset: -2px; }
.item-name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.inventory-row small { color: var(--text-secondary); }
.inventory-row:last-child { border-bottom: 0; }
.selection-box { display: flex; width: 18px; height: 18px; align-items: center; justify-content: center; border: 1px solid #b8c7cc; border-radius: 5px; color: #fff; }
.selection-box.checked { border-color: var(--brand-color); background: var(--brand-color); }
.add-fridge { position: fixed; right: 20px; bottom: max(24px, calc(env(safe-area-inset-bottom) + 14px)); min-width: 120px; }
.batch-actions { position: fixed; right: 0; bottom: 0; left: 0; z-index: 12; display: flex; align-items: center; gap: 14px; padding: 14px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px)); border-top: 1px solid var(--hairline-border); background: var(--card-background); box-shadow: 0 -2px 10px rgba(44, 51, 56, 0.03); }
.batch-selection-summary { display: flex; flex: 1; align-items: center; gap: 10px; min-width: 0; }
.batch-selection-summary span { color: var(--text-secondary); font-size: 13px; white-space: nowrap; }
.batch-actions :deep(.van-button) { min-width: 104px; height: 40px; background: #c85a53; border-color: #c85a53; }
.recommend-toolbar { display: flex; margin: 16px 20px 0; align-items: center; gap: 8px; color: var(--text-secondary); font-size: 13px; }.recommend-toolbar p { flex: 1; margin: 0; }.recommend-card { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 7px; }.recommend-card p { margin: 7px 0 0; color: var(--text-secondary); font-size: 13px; }.recommend-card > span { align-self: start; padding: 4px 8px; border-radius: 12px; background: var(--wood-soft); color: #9a714c; font-size: 12px; }.recommend-card > span.complete { background: var(--brand-soft); color: var(--brand-color); }.recommend-card small { grid-column: 1 / -1; color: #9a714c; font-size: 12px; }
.fridge-editor { padding: 20px; }.fridge-editor h2 { margin: 0 0 12px; color: var(--text-primary); font-size: 18px; }.fridge-editor :deep(.van-cell) { padding: 12px 0; }.storage-picker { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: 16px 0; color: var(--text-primary); }.storage-picker > span { width: 100%; }.editor-actions { display: grid; grid-template-columns: 1fr 2fr; gap: 10px; }.editor-actions :deep(.van-button) { height: 44px; border-radius: 22px; }
</style>
