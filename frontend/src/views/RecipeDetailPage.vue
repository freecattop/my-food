<script setup>
import { computed, onMounted, ref } from 'vue'
import { showConfirmDialog, showDialog, showFailToast, showSuccessToast } from 'vant'
import { useRoute, useRouter } from 'vue-router'
import { copyText, imageUrl } from '../utils/bridge'
import { getRecipeCoverUrl } from '../utils/illustrations'
import JournalNavBar from '../components/JournalNavBar.vue'
import { useAppStore } from '../stores/app'

const route = useRoute()
const router = useRouter()
const store = useAppStore()
const loading = ref(true)
const deleting = ref(false)
const shareSheetVisible = ref(false)
const qrVisible = ref(false)
const qrLoading = ref(false)
const qrResult = ref(null)
const detail = ref(null)
const fridgeItems = ref([])
const addingMissing = ref(false)
const cookingLogs = ref([])
const showAllCookingLogs = ref(false)
const manualCookVisible = ref(false)
const manualReviewNote = ref('')
const manualCooking = ref(false)
const difficultyLabels = ['简单', '较易', '普通', '较难', '困难']

const recipe = computed(() => detail.value?.recipe || null)
const categoryName = computed(() => {
  if (!recipe.value) return ''
  return store.state.categories.find((category) => category.id === recipe.value.categoryId)?.name || '未分类'
})
const difficultyLabel = computed(() => difficultyLabels[(recipe.value?.difficulty || 3) - 1] || '普通')
const isCookingThisRecipe = computed(() => store.state.activeCooking?.session?.recipeId === recipe.value?.id)
const ingredientAvailability = computed(() => (detail.value?.ingredients || []).map((ingredient) => ({
  ...ingredient,
  owned: fridgeItems.value.some((item) => ingredientMatches(ingredient.name, item.name))
})))
const missingIngredients = computed(() => ingredientAvailability.value.filter((item) => !item.owned))
const displayedCookingLogs = computed(() => {
  const logs = Array.isArray(cookingLogs.value) ? cookingLogs.value : []
  return showAllCookingLogs.value ? logs : logs.slice(0, 3)
})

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

function normalizeIngredientName(value) {
  const aliases = { 西红柿: '番茄', 蕃茄: '番茄', 小青菜: '青菜', 白菜: '青菜', 大葱: '葱', 生姜: '姜', 蒜头: '蒜' }
  const name = String(value || '').trim().replace(/\s+/g, '').toLowerCase()
  return aliases[name] || name
}

function ingredientMatches(left, right) {
  const first = normalizeIngredientName(left)
  const second = normalizeIngredientName(right)
  return first === second || first.includes(second) || second.includes(first)
}

function formatTimer(seconds) {
  const totalSeconds = Number(seconds) || 0
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const remainingSeconds = totalSeconds % 60
  if (!hours && minutes && !remainingSeconds) {
    return `预设 ${minutes} 分钟`
  }
  const parts = []
  if (hours) parts.push(`${hours} 小时`)
  if (minutes) parts.push(`${minutes} 分`)
  if (remainingSeconds) parts.push(`${remainingSeconds} 秒`)
  return `预设 ${parts.join(' ') || '0 秒'}`
}

function formatCookingDate(value) {
  const date = new Date(Number(value || 0))
  if (Number.isNaN(date.getTime())) return '日期未知'
  return date.toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

function formatLastCooked(value) {
  const timestamp = Number(value || 0)
  if (!timestamp) return ''
  const days = Math.floor((Date.now() - timestamp) / 86400000)
  if (days <= 0) return '今天'
  if (days === 1) return '昨天'
  if (days < 30) return `${days} 天前`
  return formatCookingDate(timestamp)
}

async function load() {
  loading.value = true
  try {
    if (!store.state.initialized) await store.refresh()
    const [recipeDetail, , logs] = await Promise.all([
      store.getRecipeDetail(Number(route.params.id)),
      store.getCookingState(),
      store.getRecipeCookingLogs(Number(route.params.id))
    ])
    detail.value = recipeDetail
    cookingLogs.value = Array.isArray(logs) ? logs : []
    fridgeItems.value = await store.listFridgeItems(recipeDetail.recipe.planId)
  } catch (error) {
    showFailToast(error.message || '加载菜谱失败')
    router.replace('/')
  } finally {
    loading.value = false
  }
}

async function recordManualCook() {
  if (!recipe.value || manualCooking.value) return
  if (!await guardWriteAccess()) return
  manualCooking.value = true
  try {
    detail.value = await store.recordManualCook(recipe.value.id, manualReviewNote.value)
    cookingLogs.value = await store.getRecipeCookingLogs(recipe.value.id)
    manualReviewNote.value = ''
    manualCookVisible.value = false
    showSuccessToast('已记入下厨档案')
  } catch (error) {
    showFailToast(error.message || '记录下厨次数失败')
  } finally {
    manualCooking.value = false
  }
}

async function copyMissingIngredients() {
  const text = missingIngredients.value.map((item) => `${item.name}${item.amount ? ` ${item.amount}` : ''}`).join('\n')
  if (!text) return showSuccessToast('冰箱食材已齐全')
  try {
    await copyText(`缺料采购清单\n${text}`)
    showSuccessToast('缺料采购清单已复制')
  } catch { showFailToast('无法访问剪贴板，请手动复制') }
}

async function addMissingToFridge() {
  if (!recipe.value || !missingIngredients.value.length || addingMissing.value) return
  if (!await guardWriteAccess()) return
  addingMissing.value = true
  try {
    for (const ingredient of missingIngredients.value) {
      await store.saveFridgeItem({ planId: recipe.value.planId, name: ingredient.name, amount: ingredient.amount || '', storageType: 'fridge' })
    }
    fridgeItems.value = await store.listFridgeItems(recipe.value.planId)
    showSuccessToast('缺料已补入冰箱')
  } catch (error) {
    showFailToast(error.message || '补入冰箱失败')
  } finally {
    addingMissing.value = false
  }
}

async function deleteRecipe() {
  if (!recipe.value || deleting.value || isCookingThisRecipe.value) return
  if (!await guardWriteAccess()) return
  try {
    await showConfirmDialog({ title: '删除菜谱', message: `将删除“${recipe.value.title}”及其食材、步骤和图片，此操作无法恢复。`, confirmButtonText: '删除' })
    deleting.value = true
    await store.deleteRecipe(recipe.value.id)
    showSuccessToast('菜谱已删除')
    router.replace('/')
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  } finally {
    deleting.value = false
  }
}

async function startCooking() {
  if (!recipe.value) return
  if (!await guardWriteAccess()) return
  if (isCookingThisRecipe.value) {
    router.push('/cooking')
    return
  }
  try {
    const activeSession = store.state.activeCooking?.session
    if (activeSession && activeSession.recipeId !== recipe.value.id) {
      const activeTitle = store.state.activeCooking?.recipeDetail?.recipe?.title || '当前菜谱'
      await showConfirmDialog({
        title: '切换制作',
        message: `当前正在制作《${activeTitle}》，切换将结束当前制作并清空进度与倒计时。`,
        confirmButtonText: '切换'
      })
      await store.startCooking(recipe.value.id, true)
    } else {
      await store.startCooking(recipe.value.id)
    }
    router.push('/cooking')
  } catch (error) {
    if (error?.message) showFailToast(error.message)
  }
}

async function openManualCookDialog() {
  if (await guardWriteAccess()) manualCookVisible.value = true
}

async function openRecipeEditor() {
  if (await guardWriteAccess()) router.push(`/recipe/${recipe.value.id}/edit`)
}

function shareRecipe() {
  shareSheetVisible.value = true
}

async function exportRecipePackage() {
  if (!recipe.value) return
  shareSheetVisible.value = false
  try {
    await store.exportRecipe(recipe.value.id)
    showSuccessToast('已打开系统分享面板')
  } catch (error) {
    showFailToast(error.message || '分享失败')
  }
}

async function generateRecipeQrCode() {
  qrResult.value = null
  if (!recipe.value || qrLoading.value) return
  shareSheetVisible.value = false
  qrLoading.value = true
  try {
    qrResult.value = await store.generateRecipeQrCode(recipe.value.id)
    qrVisible.value = true
  } catch (error) {
    await showDialog({
      title: '无法生成二维码',
      message: error.message || '二维码生成失败，请使用 .myrecipe 文件分享。',
      confirmButtonText: '知道了'
    })
  } finally {
    qrLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <section class="page recipe-detail-page">
    <JournalNavBar title="菜谱详情" @back="router.back()" />
    <van-loading v-if="loading" class="page-loading" vertical>正在加载菜谱</van-loading>
    <template v-else-if="recipe">
      <section class="hero-media">
        <img :src="getRecipeCoverUrl(recipe)" :alt="recipe.title">
        <svg class="hero-wave-mask" viewBox="0 0 390 26" preserveAspectRatio="none" aria-hidden="true">
          <path d="M0 14C75 2 145 24 220 12C285 2 340 20 390 10V26H0V14Z" fill="#FFF7EA" />
        </svg>
      </section>

      <section class="recipe-header">
        <h1>{{ recipe.title }}</h1>
        <div class="recipe-tags">
          <span>{{ categoryName }}</span>
          <span>{{ difficultyLabel }}</span>
          <span v-if="recipe.cookTime">{{ recipe.cookTime }} 分钟</span>
        </div>
        <p v-if="recipe.notes" class="notes">{{ recipe.notes }}</p>
      </section>

      <section class="cooking-profile-card">
        <div class="profile-heading">
          <div>
            <h2>下厨档案</h2>
            <p v-if="recipe.cookCount">已烹饪 {{ recipe.cookCount }} 次 · 最近一次：{{ formatLastCooked(recipe.lastCookedAt) }}</p>
            <p v-else>尚未下厨制作过</p>
          </div>
          <button class="manual-cook-button" type="button" @click="openManualCookDialog">+1 记一次</button>
        </div>
        <div v-if="displayedCookingLogs.length" class="cooking-log-list">
          <article v-for="log in displayedCookingLogs" :key="log.id" class="cooking-log-item">
            <span class="log-dot"></span>
            <div><time>{{ formatCookingDate(log.cookedAt) }}</time><p>{{ log.reviewNote || '完成一次用心烹饪' }}</p></div>
          </article>
          <button v-if="cookingLogs.length > 3" class="show-all-logs" type="button" @click="showAllCookingLogs = !showAllCookingLogs">{{ showAllCookingLogs ? '收起记录' : '展开全部记录' }}</button>
        </div>
      </section>

      <section v-if="detail.ingredients.length" class="detail-section">
        <h2>食材</h2>
        <div class="ingredient-note washi-tape">
          <div v-for="ingredient in ingredientAvailability" :key="ingredient.id" class="ingredient-line" :class="{ owned: ingredient.owned }">
            <span>{{ ingredient.name }}</span>
            <i></i>
            <span>{{ ingredient.amount || '适量' }}</span>
            <em v-if="ingredient.owned"><van-icon name="success" /> 已有</em>
            <em v-else class="missing-tag">缺料</em>
          </div>
          <div class="shopping-actions"><van-button size="small" plain type="primary" @click="copyMissingIngredients">复制缺料采购清单</van-button><van-button size="small" type="primary" :loading="addingMissing" :disabled="!missingIngredients.length" @click="addMissingToFridge">一键补入冰箱</van-button></div>
        </div>
      </section>

      <section class="detail-section steps-section">
        <h2>步骤</h2>
        <article v-for="step in detail.steps" :key="step.id" class="step-card">
          <div class="step-number">{{ String(step.stepNumber).padStart(2, '0') }}</div>
          <div class="step-content">
            <p>{{ step.description }}</p>
            <img v-if="step.stepImage" :src="imageUrl(step.stepImage)" :alt="`第${step.stepNumber}步图片`">
            <span v-if="step.timerSeconds" class="timer-badge">{{ formatTimer(step.timerSeconds) }}</span>
          </div>
        </article>
      </section>

      <section v-if="isCookingThisRecipe" class="cooking-lock">正在制作中，暂不可编辑或删除。</section>
    </template>

    <footer v-if="recipe" class="recipe-actions safe-area-bottom">
      <van-button block type="primary" @click="startCooking">{{ isCookingThisRecipe ? '继续制作' : '开始制作' }}</van-button>
      <div class="secondary-actions">
        <van-button plain type="primary" @click="shareRecipe">分享</van-button>
        <van-button plain type="primary" :disabled="isCookingThisRecipe" @click="openRecipeEditor">编辑</van-button>
        <van-button plain type="danger" :loading="deleting" :disabled="isCookingThisRecipe" @click="deleteRecipe">删除</van-button>
      </div>
    </footer>
    <van-action-sheet v-model:show="shareSheetVisible" title="分享菜谱" cancel-text="取消">
      <section class="share-options">
        <van-button block type="primary" @click="exportRecipePackage">导出 .myrecipe 文件分享</van-button>
        <van-button block plain type="primary" :loading="qrLoading" @click="generateRecipeQrCode">生成纯文本二维码</van-button>
      </section>
    </van-action-sheet>
    <van-popup v-model:show="qrVisible" round>
      <section class="qr-card">
        <h2>{{ qrResult?.title || recipe.title }}</h2>
        <img v-if="qrResult?.dataUrl" :src="qrResult.dataUrl" alt="菜谱二维码">
        <p>不含图片，扫一扫即可导入</p>
      </section>
    </van-popup>
    <van-dialog v-model:show="manualCookVisible" title="记一次下厨" show-cancel-button confirm-button-text="记录" :confirm-button-loading="manualCooking" :close-on-click-overlay="false" @confirm="recordManualCook">
      <section class="manual-cook-dialog">
        <p>这会立即累计一次做菜记录。</p>
        <van-field v-model="manualReviewNote" type="textarea" rows="3" maxlength="200" show-word-limit placeholder="一句话下厨复盘（选填）" />
      </section>
    </van-dialog>
  </section>
</template>

<style scoped>
.recipe-detail-page {
  padding-bottom: 168px;
}

.hero-media {
  position: relative;
  height: 236px;
  overflow: hidden;
  background: linear-gradient(145deg, #fdecd2, #f7dec0);
}

.hero-wave-mask {
  position: absolute;
  right: 0;
  bottom: -1px;
  left: 0;
  width: 100%;
  height: 22px;
  pointer-events: none;
}

.hero-media img,
.cover-placeholder {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cover-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: var(--brand-color);
  font-size: 14px;
}

.recipe-header,
.detail-section,
.cooking-profile-card {
  margin: 16px 20px;
}

.recipe-header {
  margin-top: -18px;
  position: relative;
  padding: 20px;
  border: 1px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.recipe-header h1 {
  margin: 0;
  color: var(--text-primary);
  font-size: 24px;
  line-height: 34px;
}

.recipe-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 10px;
}

.recipe-tags span,
.timer-badge {
  padding: 4px 8px;
  border-radius: 12px;
  background: var(--wood-soft);
  color: #9a714c;
  font-size: 12px;
}

.notes {
  margin: 14px 0 0;
  color: var(--text-secondary);
  line-height: 1.6;
  white-space: pre-wrap;
}

.cooking-profile-card {
  padding: 15px;
  border: 1px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.profile-heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; }
.profile-heading h2 { margin: 0; color: var(--text-primary); font-size: 17px; }
.profile-heading p { margin: 6px 0 0; color: var(--text-secondary); font-size: 13px; }
.manual-cook-button { flex: 0 0 auto; padding: 6px 9px; border: 0; border-radius: 14px; background: var(--brand-soft); color: var(--brand-color); font-size: 12px; }
.cooking-log-list { margin-top: 13px; padding-left: 4px; border-left: 1.5px solid var(--hairline-border); }
.cooking-log-item { position: relative; padding: 0 0 11px 13px; }
.cooking-log-item:last-of-type { padding-bottom: 2px; }
.log-dot { position: absolute; top: 4px; left: -5px; width: 9px; height: 9px; border-radius: 50%; background: var(--brand-color); }
.cooking-log-item time { color: #9a714c; font-size: 12px; }
.cooking-log-item p { margin: 4px 0 0; color: var(--text-primary); font-size: 13px; line-height: 1.5; white-space: pre-wrap; }
.show-all-logs { padding: 4px 0 0 13px; border: 0; background: transparent; color: var(--brand-color); font-size: 13px; }

.detail-section h2 {
  margin: 0 0 9px;
  color: var(--text-primary);
  font-size: 18px;
}

.ingredient-note {
  padding: 6px 14px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-warm);
}

.ingredient-line {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-height: 40px;
  color: var(--text-primary);
  font-size: 14px;
}

.ingredient-line i {
  min-width: 16px;
  flex: 1;
  border-bottom: 1px dashed #cfc5b7;
}

.ingredient-line span:last-child {
  color: var(--text-secondary);
}

.ingredient-line em { padding: 2px 7px; border-radius: 999px; background: var(--matcha-bg); color: #546e38; font-style: normal; font-size: 11px; font-weight: 600; white-space: nowrap; }
.ingredient-line .missing-tag { padding: 2px 7px; border-radius: 999px; background: #fce6cb; color: #9e5620; }
.shopping-actions { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; padding: 10px 0 6px; }
.shopping-actions :deep(.van-button) { height: 34px; padding: 0 5px; border-radius: 17px; font-size: 12px; }

.step-card {
  display: grid;
  grid-template-columns: 38px minmax(0, 1fr);
  gap: 12px;
  margin-bottom: 14px;
  padding: 14px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 16px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.step-number {
  display: flex;
  width: 38px;
  height: 32px;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
  font-weight: 700;
  box-shadow: 0 2px 6px rgba(214, 132, 63, 0.25);
}

.step-content p {
  margin: 4px 0 11px;
  color: var(--text-primary);
  line-height: 1.6;
  white-space: pre-wrap;
}

.step-content img {
  display: block;
  width: 100%;
  max-height: 260px;
  margin-bottom: 8px;
  border-radius: 10px;
  object-fit: cover;
}

.cooking-lock {
  margin: 16px;
  padding: 12px;
  border: 1px solid var(--hairline-border);
  border-radius: 12px;
  background: var(--brand-soft);
  color: var(--brand-color);
  font-size: 14px;
}

.recipe-actions {
  position: fixed;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 2;
  padding: 14px 20px max(20px, calc(env(safe-area-inset-bottom) + 12px));
  border-top: 1px solid var(--hairline-border);
  background: var(--card-background);
}

.secondary-actions {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  margin-top: 10px;
}

.recipe-actions :deep(.van-button--plain) { background: #ffffff; }.recipe-actions :deep(.van-button--plain.van-button--primary) { border-color: var(--brand-color); color: var(--brand-color); }.recipe-actions :deep(.van-button--plain.van-button--danger) { border-color: var(--van-danger-color); color: var(--van-danger-color); }.recipe-actions :deep(.van-button__text) { display: block; color: inherit; text-align: center; }.recipe-actions :deep(.van-button--primary:not(.van-button--plain) .van-button__text) { color: #ffffff; }

.recipe-actions :deep(.van-button) {
  min-height: 42px;
  border-radius: 21px;
}

.recipe-actions :deep(.van-button--primary) {
  color: #ffffff;
  background: var(--brand-color);
  border-color: var(--brand-color);
}

.recipe-actions :deep(.van-button--primary .van-button__text) {
  color: #ffffff;
}

.recipe-actions :deep(.van-button--plain) {
  background: #ffffff;
}

.recipe-actions :deep(.van-button--primary.van-button--plain) {
  color: var(--brand-color);
  border-color: var(--brand-color);
}

.recipe-actions :deep(.van-button--primary.van-button--plain .van-button__text) {
  color: var(--brand-color);
}

.recipe-actions :deep(.van-button--danger.van-button--plain) {
  color: #c85a53;
  border-color: #c85a53;
}

.recipe-actions :deep(.van-button__text) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: inherit;
}

.share-options { padding: 12px 20px max(20px, env(safe-area-inset-bottom)); }
.share-options :deep(.van-button) { margin-top: 10px; min-height: 42px; border-radius: 21px; }
.qr-card { width: min(78vw, 340px); padding: 24px 20px max(24px, env(safe-area-inset-bottom)); text-align: center; }
.qr-card h2 { margin: 0 0 16px; color: var(--text-primary); font-size: 18px; }
.qr-card img { display: block; width: 100%; aspect-ratio: 1; border: 1px solid var(--hairline-border); border-radius: 10px; object-fit: contain; }
.qr-card p { margin: 14px 0 0; color: var(--text-secondary); font-size: 14px; }
.manual-cook-dialog { padding: 0 20px 20px; }
.manual-cook-dialog p { margin: 0 0 12px; color: var(--text-secondary); font-size: 13px; }
.manual-cook-dialog :deep(.van-field) { margin-bottom: 14px; padding: 10px; border: 1px solid var(--hairline-border); border-radius: 10px; background: var(--page-background); }
</style>
