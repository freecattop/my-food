<script setup>
import { computed, onMounted, ref } from 'vue'
import { showConfirmDialog, showDialog, showFailToast, showSuccessToast } from 'vant'
import { useRoute, useRouter } from 'vue-router'
import { imageUrl } from '../utils/bridge'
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
const difficultyLabels = ['简单', '较易', '普通', '较难', '困难']

const recipe = computed(() => detail.value?.recipe || null)
const categoryName = computed(() => {
  if (!recipe.value) return ''
  return store.state.categories.find((category) => category.id === recipe.value.categoryId)?.name || '未分类'
})
const difficultyLabel = computed(() => difficultyLabels[(recipe.value?.difficulty || 3) - 1] || '普通')
const isCookingThisRecipe = computed(() => store.state.activeCooking?.session?.recipeId === recipe.value?.id)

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

async function load() {
  loading.value = true
  try {
    if (!store.state.initialized) await store.refresh()
    const [recipeDetail] = await Promise.all([
      store.getRecipeDetail(Number(route.params.id)),
      store.getCookingState()
    ])
    detail.value = recipeDetail
  } catch (error) {
    showFailToast(error.message || '加载菜谱失败')
    router.replace('/')
  } finally {
    loading.value = false
  }
}

async function deleteRecipe() {
  if (!recipe.value || deleting.value || isCookingThisRecipe.value) return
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
    <van-nav-bar title="菜谱详情" left-text="返回" left-arrow @click-left="router.back()" />
    <van-loading v-if="loading" class="page-loading" vertical>正在加载菜谱</van-loading>
    <template v-else-if="recipe">
      <section class="hero-media">
        <img v-if="recipe.coverImage" :src="imageUrl(recipe.coverImage)" :alt="recipe.title">
        <div v-else class="cover-placeholder">
          <van-icon name="photo-o" size="38" />
          <span>蓝味食笺</span>
        </div>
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

      <section v-if="detail.ingredients.length" class="detail-section">
        <h2>食材</h2>
        <div class="ingredient-note">
          <div v-for="ingredient in detail.ingredients" :key="ingredient.id" class="ingredient-line">
            <span>{{ ingredient.name }}</span>
            <i></i>
            <span>{{ ingredient.amount || '适量' }}</span>
          </div>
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
        <van-button plain type="primary" :disabled="isCookingThisRecipe" @click="router.push(`/recipe/${recipe.id}/edit`)">编辑</van-button>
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
  </section>
</template>

<style scoped>
.recipe-detail-page {
  padding-bottom: 168px;
}

.hero-media {
  height: 230px;
  background: linear-gradient(145deg, #eef3f5, #dce8eb);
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
.detail-section {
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

.detail-section h2 {
  margin: 0 0 9px;
  color: var(--text-primary);
  font-size: 18px;
}

.ingredient-note {
  padding: 6px 14px;
  border: 1px solid #ebe3d8;
  border-radius: 14px;
  background: #f5f2ec;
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

.step-card {
  display: grid;
  grid-template-columns: 38px minmax(0, 1fr);
  gap: 12px;
  margin-bottom: 14px;
  padding: 14px;
  border: 1px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.step-number {
  display: flex;
  width: 38px;
  height: 32px;
  align-items: center;
  justify-content: center;
  border-radius: 8px;
  background: var(--brand-color);
  color: #ffffff;
  font-weight: 700;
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
  border: 1px solid #d6e2e6;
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
</style>
