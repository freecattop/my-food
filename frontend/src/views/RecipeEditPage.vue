<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { showConfirmDialog, showDialog, showFailToast, showSuccessToast } from 'vant'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import { imageUrl } from '../utils/bridge'
import { parseRecipeText } from '../utils/recipeTextParser'
import { useAppStore } from '../stores/app'

const route = useRoute()
const router = useRouter()
const store = useAppStore()
const loading = ref(true)
const saving = ref(false)
const dirty = ref(false)
const categoryPickerVisible = ref(false)
const loaded = ref(false)
const pickedImageFileNames = new Set()
const discardedImageFileNames = new Set()
const smartPasteVisible = ref(false)
const smartPasteText = ref('')
const parsingText = ref(false)

const form = reactive({
  id: 0,
  planId: 0,
  categoryId: 0,
  title: '',
  coverImage: null,
  cookTime: '',
  difficulty: 3,
  notes: '',
  ingredients: [{ name: '', amount: '' }],
  steps: [{ description: '', stepImage: null, timerMinutes: '', timerSecondPart: '' }]
})

const isEdit = computed(() => Boolean(route.params.id))
const pageTitle = computed(() => isEdit.value ? '编辑菜谱' : '新建菜谱')
const difficultyOptions = [
  { value: 1, label: '简单' },
  { value: 2, label: '较易' },
  { value: 3, label: '普通' },
  { value: 4, label: '较难' },
  { value: 5, label: '困难' }
]
const selectedCategory = computed(() => store.state.categories.find((item) => item.id === form.categoryId)
  || store.state.categories.find((item) => item.system)
  || null)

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

function createEmptyStep() {
  return { description: '', stepImage: null, timerMinutes: '', timerSecondPart: '' }
}

function hasMeaningfulFormContent() {
  return Boolean(
    String(form.title || '').trim()
    || String(form.notes || '').trim()
    || form.ingredients.some((item) => String(item.name || '').trim() || String(item.amount || '').trim())
    || form.steps.some((item) => String(item.description || '').trim())
  )
}

async function readClipboardText() {
  try {
    const text = await navigator.clipboard?.readText?.()
    if (text?.trim()) smartPasteText.value = text
  } catch {
    // WebView 或浏览器未授权时，用户可直接在输入框中粘贴文本。
  }
}

async function openSmartPaste() {
  smartPasteVisible.value = true
  await readClipboardText()
}

function applyParsedRecipe(parsed) {
  form.title = parsed.title || form.title
  form.cookTime = parsed.cookTime || ''
  form.difficulty = parsed.difficulty || 3
  form.notes = parsed.notes || ''
  form.ingredients = parsed.ingredients.length
    ? parsed.ingredients.map((item) => ({ name: item.name, amount: item.amount }))
    : [{ name: '', amount: '' }]
  form.steps = parsed.steps.length
    ? parsed.steps.map((item) => ({
      description: item.description,
      stepImage: null,
      timerMinutes: item.timerMinutes,
      timerSecondPart: item.timerSecondPart
    }))
    : [createEmptyStep()]
}

async function parseAndFillRecipe() {
  if (parsingText.value) return
  const parsed = parseRecipeText(smartPasteText.value)
  if (!parsed.ingredients.length || !parsed.steps.length) {
    showFailToast('未能识别出有效菜谱内容，请检查文本格式')
    return
  }
  try {
    if (hasMeaningfulFormContent()) {
      await showConfirmDialog({
        title: '覆盖当前内容',
        message: '是否用识别结果覆盖当前表单内容？封面图和分类不会被修改。',
        confirmButtonText: '覆盖填入'
      })
    }
    parsingText.value = true
    applyParsedRecipe(parsed)
    smartPasteVisible.value = false
    const timerCount = parsed.steps.filter((item) => Number(item.timerMinutes || 0) || Number(item.timerSecondPart || 0)).length
    showSuccessToast(`已识别《${parsed.title || '菜谱'}》：${parsed.ingredients.length} 项食材、${parsed.steps.length} 个步骤${timerCount ? `（含 ${timerCount} 个自动计时）` : ''}`)
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    parsingText.value = false
  }
}

function applyDetail(detail) {
  const recipe = detail.recipe
  form.id = recipe.id
  form.planId = recipe.planId
  form.categoryId = recipe.categoryId
  form.title = recipe.title || ''
  form.coverImage = recipe.coverImage || null
  form.cookTime = recipe.cookTime || ''
  form.difficulty = recipe.difficulty || 3
  form.notes = recipe.notes || ''
  form.ingredients = detail.ingredients.length
    ? detail.ingredients.map((item) => ({ name: item.name || '', amount: item.amount || '' }))
    : [{ name: '', amount: '' }]
  form.steps = detail.steps.map((item) => ({
    description: item.description || '',
    stepImage: item.stepImage || null,
    timerMinutes: item.timerSeconds ? Math.floor(item.timerSeconds / 60) : '',
    timerSecondPart: item.timerSeconds ? item.timerSeconds % 60 : ''
  }))
  if (!form.steps.length) form.steps = [createEmptyStep()]
}

async function load() {
  loading.value = true
  try {
    if (!store.state.initialized) await store.refresh()
    if (isEdit.value) {
      const detail = await store.getRecipeDetail(Number(route.params.id))
      if (detail.cooking) {
        showFailToast('正在制作的菜谱不可编辑')
        router.replace(`/recipe/${route.params.id}`)
        return
      }
      applyDetail(detail)
    } else {
      form.planId = store.state.selectedPlanId
      const requestedCategoryId = Number(route.query.categoryId || 0)
      if (store.state.categories.some((item) => item.id === requestedCategoryId && !item.system)) {
        form.categoryId = requestedCategoryId
      } else {
        form.categoryId = store.state.categories.find((item) => item.system)?.id || 0
      }
    }
    await nextTick()
    loaded.value = true
    dirty.value = false
    if (!isEdit.value && String(route.query.smartPaste || '') === '1') {
      await openSmartPaste()
    }
  } catch (error) {
    showFailToast(error.message || '加载菜谱失败')
    router.replace('/')
  } finally {
    loading.value = false
  }
}

function addIngredient() {
  form.ingredients.push({ name: '', amount: '' })
}

function removeIngredient(index) {
  form.ingredients.splice(index, 1)
}

function addStep() {
  form.steps.push(createEmptyStep())
}

function removeStep(index) {
  if (form.steps.length === 1) {
    showFailToast('至少保留一个步骤')
    return
  }
  form.steps.splice(index, 1)
}

async function chooseCoverImage() {
  try {
    const result = await store.pickAndCompressImage()
    if (!result?.cancelled) {
      markReplacedPickedImage(form.coverImage)
      pickedImageFileNames.add(result.fileName)
      form.coverImage = result.fileName
    }
  } catch (error) {
    showFailToast(error.message || '选择图片失败')
  }
}

async function chooseStepImage(step) {
  try {
    const result = await store.pickAndCompressImage()
    if (!result?.cancelled) {
      markReplacedPickedImage(step.stepImage)
      pickedImageFileNames.add(result.fileName)
      step.stepImage = result.fileName
    }
  } catch (error) {
    showFailToast(error.message || '选择图片失败')
  }
}

function markReplacedPickedImage(fileName) {
  if (fileName && pickedImageFileNames.has(fileName)) {
    discardedImageFileNames.add(fileName)
  }
}

function removeCoverImage() {
  markReplacedPickedImage(form.coverImage)
  form.coverImage = null
}

function removeStepImage(step) {
  markReplacedPickedImage(step.stepImage)
  step.stepImage = null
}

async function cleanPendingImages(includeAllPickedImages) {
  if (includeAllPickedImages) {
    pickedImageFileNames.forEach((fileName) => discardedImageFileNames.add(fileName))
  }
  if (!discardedImageFileNames.size) {
    return
  }
  try {
    await store.refresh()
    discardedImageFileNames.clear()
    pickedImageFileNames.clear()
  } catch {
    // 下次启动时原生层仍会执行全量孤儿图片清理。
  }
}

function optionalInteger(value, fieldName, min, max) {
  if (value === '' || value === null || value === undefined) return null
  const number = Number(value)
  if (!Number.isInteger(number) || number < min || number > max) {
    throw new Error(`${fieldName}需在${min}至${max}之间`)
  }
  return number
}

function buildRequest() {
  const title = String(form.title || '').trim()
  if (!title) throw new Error('菜谱名称不能为空')
  if (title.length > 60) throw new Error('菜谱名称不能超过60字')
  const cookTime = optionalInteger(form.cookTime, '用时', 1, 1440)
  const steps = form.steps.map((step) => {
    const description = String(step.description || '').trim()
    if (!description) throw new Error('步骤描述不能为空')
    if (description.length > 1000) throw new Error('步骤描述不能超过1000字')
    const minutes = step.timerMinutes === '' ? 0 : optionalInteger(step.timerMinutes, '步骤计时分钟', 0, 1440)
    const seconds = step.timerSecondPart === '' ? 0 : optionalInteger(step.timerSecondPart, '步骤计时秒数', 0, 59)
    const timerSeconds = minutes * 60 + seconds
    if (timerSeconds > 86400) throw new Error('步骤计时不能超过24小时')
    return {
      description,
      stepImage: step.stepImage,
      timerSeconds: timerSeconds || null
    }
  })
  return {
    id: form.id,
    planId: form.planId || store.state.selectedPlanId,
    categoryId: form.categoryId,
    title,
    coverImage: form.coverImage,
    cookTime,
    difficulty: form.difficulty,
    notes: String(form.notes || '').trim(),
    ingredients: form.ingredients.map((item) => ({ name: item.name, amount: item.amount })),
    steps
  }
}

async function save() {
  if (saving.value) return
  if (!await guardWriteAccess()) return
  try {
    const request = buildRequest()
    saving.value = true
    const detail = await store.saveRecipe(request)
    await cleanPendingImages(false)
    dirty.value = false
    showSuccessToast('菜谱已保存')
    router.replace(`/recipe/${detail.recipe.id}`)
  } catch (error) {
    await showDialog({ title: '保存失败', message: error.message || '保存菜谱时发生错误，请检查内容后重试。' })
  } finally {
    saving.value = false
  }
}

function chooseCategory(category) {
  form.categoryId = category.id
  categoryPickerVisible.value = false
}

function goBack() {
  router.back()
}

watch(form, () => {
  if (loaded.value) dirty.value = true
}, { deep: true })

onBeforeRouteLeave(async () => {
  if (!dirty.value || saving.value) return true
  try {
    await showConfirmDialog({ title: '放弃编辑', message: '尚未保存的内容将丢失，确定返回吗？', confirmButtonText: '放弃' })
    await cleanPendingImages(true)
    return true
  } catch {
    return false
  }
})

onMounted(load)
</script>

<template>
  <section class="page recipe-edit-page">
    <van-nav-bar :title="pageTitle" left-text="返回" left-arrow @click-left="goBack">
      <template #right>
        <van-button class="save-button" size="small" type="primary" :loading="saving" @click="save">保存</van-button>
      </template>
    </van-nav-bar>

    <van-loading v-if="loading" class="page-loading" vertical>正在加载菜谱</van-loading>
    <template v-else>
      <section class="smart-paste-entry">
        <div><van-icon name="description-o" size="20" /><span><strong>智能文本识别录入</strong><small>自动拆分食材、步骤与计时</small></span></div>
        <button type="button" @click="openSmartPaste">粘贴文本识别</button>
      </section>
      <section class="edit-section section-card basics-card">
        <div class="cover-section">
          <img v-if="form.coverImage" class="cover-preview" :src="imageUrl(form.coverImage)" alt="菜谱封面">
          <div v-else class="cover-placeholder">
            <van-icon name="photo-o" size="32" />
            <span>蓝味食笺</span>
          </div>
          <div class="cover-actions">
            <van-button size="small" plain type="primary" @click="chooseCoverImage">{{ form.coverImage ? '替换封面' : '选择封面' }}</van-button>
            <van-button v-if="form.coverImage" size="small" plain type="danger" @click="removeCoverImage">删除封面</van-button>
          </div>
        </div>
        <van-cell-group>
          <van-field v-model="form.title" label="菜谱名称" placeholder="输入菜谱名称" maxlength="60" show-word-limit required />
          <van-cell title="分类" :value="selectedCategory?.name || '未分类'" is-link @click="categoryPickerVisible = true" />
          <van-field v-model="form.cookTime" label="用时" type="digit" placeholder="可不填，1 至 1440 分钟">
            <template #button>分钟</template>
          </van-field>
        </van-cell-group>
        <div class="difficulty-block">
          <h2>难度</h2>
          <div class="difficulty-options">
            <button
              v-for="option in difficultyOptions"
              :key="option.value"
              class="difficulty-option"
              :class="{ active: form.difficulty === option.value }"
              type="button"
              @click="form.difficulty = option.value"
            >
              {{ option.label }}
            </button>
          </div>
        </div>
      </section>

      <section class="edit-section section-card">
        <div class="section-heading">
          <h2>食材</h2>
          <van-button size="small" plain type="primary" icon="plus" @click="addIngredient">添加</van-button>
        </div>
        <div v-for="(ingredient, index) in form.ingredients" :key="index" class="ingredient-row">
          <van-field v-model="ingredient.name" placeholder="食材名称" />
          <van-field v-model="ingredient.amount" placeholder="用量（可选）" />
          <van-button icon="delete-o" plain type="danger" aria-label="删除食材" @click="removeIngredient(index)" />
        </div>
      </section>

      <section class="edit-section section-card steps-section">
        <div class="section-heading">
          <h2>步骤</h2>
          <van-button size="small" plain type="primary" icon="plus" @click="addStep">添加步骤</van-button>
        </div>
        <article v-for="(step, index) in form.steps" :key="index" class="step-editor">
          <div class="step-heading">
            <strong>第 {{ index + 1 }} 步</strong>
            <van-button icon="delete-o" plain type="danger" size="small" aria-label="删除步骤" @click="removeStep(index)" />
          </div>
          <van-field v-model="step.description" type="textarea" autosize maxlength="1000" show-word-limit placeholder="输入步骤描述" />
          <div class="step-image-row">
            <img v-if="step.stepImage" class="step-image-preview" :src="imageUrl(step.stepImage)" alt="步骤图片">
            <div class="step-image-actions">
              <van-button size="small" plain type="primary" @click="chooseStepImage(step)">{{ step.stepImage ? '替换步骤图' : '添加步骤图' }}</van-button>
              <van-button v-if="step.stepImage" size="small" plain type="danger" @click="removeStepImage(step)">删除图片</van-button>
            </div>
          </div>
          <div class="timer-fields">
            <van-field v-model="step.timerMinutes" type="digit" label="预设计时" placeholder="分钟" />
            <van-field v-model="step.timerSecondPart" type="digit" label="" placeholder="秒" />
          </div>
        </article>
      </section>

      <section class="edit-section section-card notes-card">
        <h2>私房心得</h2>
        <van-field v-model="form.notes" type="textarea" autosize placeholder="写下这道菜的小心得（可选）" />
      </section>
    </template>

    <footer v-if="!loading" class="save-bar safe-area-bottom">
      <van-button block type="primary" :loading="saving" @click="save">保存菜谱</van-button>
    </footer>

    <van-popup v-model:show="categoryPickerVisible" position="bottom" round>
      <section class="category-picker safe-area-bottom">
        <h2>选择分类</h2>
        <van-cell
          v-for="category in store.state.categories"
          :key="category.id"
          :title="category.name"
          :value="form.categoryId === category.id ? '已选择' : ''"
          is-link
          @click="chooseCategory(category)"
        />
      </section>
    </van-popup>
    <van-popup v-model:show="smartPasteVisible" position="bottom" round :close-on-click-overlay="false">
      <section class="smart-paste-popup safe-area-bottom">
        <header><div><van-icon name="description-o" size="21" /><h2>智能文本识别录入</h2></div><button type="button" aria-label="关闭文本识别" @click="smartPasteVisible = false"><van-icon name="cross" size="19" /></button></header>
        <van-field v-model="smartPasteText" type="textarea" rows="8" autosize maxlength="12000" show-word-limit placeholder="粘贴菜谱文字，例如菜名、食材、做法和小贴士" />
        <div class="smart-paste-actions"><van-button plain type="primary" :disabled="!smartPasteText" @click="smartPasteText = ''">清空</van-button><van-button type="primary" :loading="parsingText" @click="parseAndFillRecipe">一键解析并填入</van-button></div>
        <p>支持直接粘贴微信、小红书、网页等任意格式的菜谱文字，自动拆分食材、步骤与倒计时。</p>
      </section>
    </van-popup>
  </section>
</template>

<style scoped>
.recipe-edit-page {
  padding-bottom: 112px;
}

.save-button {
  min-width: 56px;
}

.edit-section {
  margin: 14px 20px;
}

.smart-paste-entry { display: flex; margin: 14px 20px; padding: 12px 13px; align-items: center; justify-content: space-between; gap: 12px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }
.smart-paste-entry > div { display: flex; min-width: 0; align-items: center; gap: 9px; color: var(--brand-color); }
.smart-paste-entry span { display: flex; min-width: 0; flex-direction: column; gap: 3px; }
.smart-paste-entry strong { color: var(--text-primary); font-size: 14px; }
.smart-paste-entry small { overflow: hidden; color: var(--text-secondary); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.smart-paste-entry button { flex: 0 0 auto; padding: 7px 10px; border: 0; border-radius: 16px; background: var(--brand-soft); color: var(--brand-color); font-size: 12px; }

.edit-section h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: 17px;
}

.section-card {
  padding: 14px;
  border: 1px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.cover-section {
  display: flex;
  align-items: center;
  gap: 14px;
  min-height: 108px;
  margin-bottom: 12px;
}

.cover-preview,
.cover-placeholder {
  width: 100px;
  height: 100px;
  border-radius: 10px;
}

.cover-preview {
  object-fit: cover;
}

.cover-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  background: var(--brand-soft);
  color: var(--brand-color);
  font-size: 12px;
}

.cover-actions,
.step-image-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.difficulty-options {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 6px;
  margin-top: 10px;
}

.difficulty-option {
  min-height: 36px;
  border: 1px solid var(--hairline-border);
  border-radius: 18px;
  background: var(--card-background);
  color: var(--text-secondary);
  font-size: 12px;
}

.difficulty-option.active {
  border-color: var(--brand-color);
  background: var(--brand-color);
  color: #ffffff;
}

.section-heading,
.step-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.difficulty-block {
  padding: 14px 2px 0;
}

.ingredient-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) 42px;
  gap: 8px;
  margin-top: 10px;
  padding: 6px;
  border: 1px solid var(--hairline-border);
  border-radius: 10px;
  background: #fdfcfb;
}

.ingredient-row :deep(.van-cell) {
  padding: 6px 0;
}

.ingredient-row :deep(.van-button) {
  align-self: center;
}

.step-editor {
  margin-top: 12px;
  padding: 12px;
  border: 1px solid var(--hairline-border);
  border-radius: 10px;
  background: #fdfcfb;
}

.step-image-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 0;
}

.step-image-preview {
  width: 76px;
  height: 76px;
  border-radius: 8px;
  object-fit: cover;
}

.timer-fields {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}

.timer-fields :deep(.van-cell) {
  padding: 8px 0;
}

.category-picker {
  padding: 20px 0 0;
}

.notes-card :deep(.van-cell) {
  padding: 10px 0 0;
}

.category-picker h2 {
  margin: 0 20px 12px;
  font-size: 18px;
}

.smart-paste-popup { padding: 18px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px)); background: var(--page-background); }
.smart-paste-popup header { display: flex; align-items: center; justify-content: space-between; margin-bottom: 14px; }
.smart-paste-popup header > div { display: flex; align-items: center; gap: 8px; color: var(--brand-color); }
.smart-paste-popup h2 { margin: 0; color: var(--text-primary); font-size: 18px; }
.smart-paste-popup header button { display: inline-flex; width: 34px; height: 34px; align-items: center; justify-content: center; border: 0; border-radius: 50%; background: var(--card-background); color: var(--text-secondary); }
.smart-paste-popup :deep(.van-field) { padding: 10px; border: 1px solid var(--hairline-border); border-radius: 10px; background: var(--card-background); }
.smart-paste-actions { display: grid; grid-template-columns: 1fr 1.7fr; gap: 10px; margin-top: 14px; }
.smart-paste-actions :deep(.van-button) { min-height: 42px; border-radius: 21px; }
.smart-paste-popup > p { margin: 13px 1px 0; color: var(--text-secondary); font-size: 12px; line-height: 1.6; }

.save-bar {
  position: fixed;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 3;
  padding: 14px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px));
  border-top: 1px solid var(--hairline-border);
  background: var(--card-background);
}

.save-bar :deep(.van-button) {
  height: 44px;
  border-radius: 22px;
}
</style>
