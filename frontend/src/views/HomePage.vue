<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { showFailToast } from 'vant'
import { useRouter } from 'vue-router'
import { imageUrl } from '../utils/bridge'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const keyword = ref('')
const categoryId = ref(0)
const recipes = ref([])
const searching = ref(false)
let searchTimer = null
let searchSequence = 0

const difficultyLabels = ['简单', '较易', '普通', '较难', '困难']
const currentPlan = computed(() => store.currentPlan.value)
const activeCooking = computed(() => store.state.activeCooking)

function categoryName(categoryIdValue) {
  return store.state.categories.find((category) => category.id === categoryIdValue)?.name || '未分类'
}

function difficultyLabel(difficulty) {
  return difficultyLabels[(difficulty || 3) - 1] || '普通'
}

function scheduleSearch() {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(runSearch, 250)
}

async function runSearch() {
  const requestId = ++searchSequence
  if (!store.state.selectedPlanId) {
    recipes.value = []
    return
  }
  searching.value = true
  try {
    const result = await store.searchRecipes(categoryId.value, keyword.value)
    if (requestId === searchSequence) recipes.value = result
  } catch (error) {
    if (requestId === searchSequence) showFailToast(error.message || '搜索失败')
  } finally {
    if (requestId === searchSequence) searching.value = false
  }
}

function openRecipeEditor() {
  const query = categoryId.value > 0 ? { categoryId: String(categoryId.value) } : undefined
  router.push({ path: '/recipe/new', query })
}

function formatRemaining(milliseconds) {
  const totalSeconds = Math.max(0, Math.ceil(Number(milliseconds || 0) / 1000))
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  return hours
    ? `${String(hours).padStart(2, '0')}:${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
    : `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

let cookingTimer = null

onMounted(() => {
  cookingTimer = window.setInterval(() => {
    if (store.state.activeCooking) store.getCookingState().catch(() => {})
  }, 1000)
})

watch(() => store.state.selectedPlanId, () => {
  categoryId.value = 0
})

watch([() => store.state.selectedPlanId, categoryId, keyword], scheduleSearch, { immediate: true })

onBeforeUnmount(() => {
  if (searchTimer) clearTimeout(searchTimer)
  if (cookingTimer) window.clearInterval(cookingTimer)
})
</script>

<template>
  <section class="page home-page">
    <header class="home-header">
      <h1>蓝味食笺</h1>
      <div class="home-toolbar">
        <button class="plan-selector" type="button" @click="router.push('/plans')">
          <span>{{ currentPlan?.name || '方案一' }}</span>
          <van-icon name="arrow-down" size="12" />
        </button>
        <button class="data-button" type="button" aria-label="数据与分享" @click="router.push('/data-share')">
          <van-icon name="share-o" size="21" />
        </button>
      </div>
    </header>

    <div class="home-content">
      <van-search v-model="keyword" shape="round" placeholder="搜索菜名或食材" />
      <button v-if="activeCooking" class="cooking-banner" type="button" @click="router.push('/cooking')">
        <span>正在制作：《{{ activeCooking.recipeDetail?.recipe?.title || '菜谱' }}》</span>
        <strong v-if="store.state.activeTimer && store.state.activeTimer.status !== 'completed'">{{ formatRemaining(store.state.timerRemainingMillis) }}</strong>
        <van-icon name="arrow" />
      </button>
      <div class="category-row" role="tablist" aria-label="分类筛选">
        <button class="category-chip" :class="{ active: categoryId === 0 }" type="button" @click="categoryId = 0">全部</button>
        <button
          v-for="category in store.state.categories"
          :key="category.id"
          class="category-chip"
          :class="{ active: categoryId === category.id }"
          type="button"
          @click="categoryId = category.id"
        >
          {{ category.name }}
        </button>
        <button class="category-manage" type="button" aria-label="管理分类" @click="router.push('/categories')">管理</button>
      </div>

      <section v-if="recipes.length" class="recipe-list" aria-label="菜谱列表">
        <article
          v-for="recipe in recipes"
          :key="recipe.id"
          class="recipe-card"
          role="button"
          tabindex="0"
          @click="router.push(`/recipe/${recipe.id}`)"
          @keydown.enter="router.push(`/recipe/${recipe.id}`)"
        >
          <img v-if="recipe.coverImage" class="recipe-cover-image" :src="imageUrl(recipe.coverImage)" :alt="recipe.title">
          <div v-else class="recipe-cover-placeholder" aria-hidden="true">
            <span class="utensil-icon">餐</span>
          </div>
          <div class="recipe-copy">
            <h2>{{ recipe.title }}</h2>
            <div class="recipe-tags">
              <span>{{ categoryName(recipe.categoryId) }}</span>
            </div>
            <div class="recipe-meta">
              <span v-if="recipe.cookTime"><van-icon name="clock-o" />{{ recipe.cookTime }} 分钟</span>
              <span><van-icon name="star-o" />{{ difficultyLabel(recipe.difficulty) }}</span>
            </div>
          </div>
        </article>
      </section>
      <section v-else class="empty-state">
        <van-loading v-if="searching" size="24" />
        <template v-else>
          <h2>{{ keyword ? '没有找到匹配的菜谱' : '还没有菜谱' }}</h2>
          <p>{{ keyword ? '换一个关键词试试' : '从第一道菜开始记录吧' }}</p>
        </template>
      </section>
    </div>

    <van-button class="create-recipe" round type="primary" icon="plus" @click="openRecipeEditor">新建菜谱</van-button>
  </section>
</template>

<style scoped>
.home-page {
  background: var(--page-background);
}

.home-header {
  padding: max(28px, calc(env(safe-area-inset-top) + 14px)) 20px 10px;
}

.home-header h1 {
  margin: 0;
  color: var(--text-primary);
  font-family: "Songti SC", "STSong", serif;
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 2px;
  text-align: center;
}

.home-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 18px;
}

.plan-selector,
.data-button,
.category-chip,
.category-manage {
  border: 0;
  background: transparent;
}

.plan-selector {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-height: 34px;
  padding: 0 13px;
  border-radius: 20px;
  background: var(--brand-soft);
  color: var(--text-primary);
  font-size: 14px;
}

.data-button {
  display: inline-flex;
  width: 34px;
  height: 34px;
  align-items: center;
  justify-content: center;
  color: var(--brand-color);
}

.home-content {
  padding-bottom: 86px;
}

.category-row {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding: 7px 20px 16px;
  scrollbar-width: none;
}

.cooking-banner {
  display: flex;
  width: calc(100% - 40px);
  min-height: 42px;
  margin: 2px 20px 10px;
  padding: 0 12px;
  align-items: center;
  gap: 8px;
  border: 1px solid #d9e4e7;
  border-radius: 12px;
  background: var(--brand-soft);
  color: var(--text-primary);
  text-align: left;
}

.cooking-banner span {
  min-width: 0;
  flex: 1;
  overflow: hidden;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cooking-banner strong {
  color: var(--brand-color);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 13px;
}

.category-row::-webkit-scrollbar {
  display: none;
}

.category-chip,
.category-manage {
  flex: 0 0 auto;
  min-height: 34px;
  padding: 0 13px;
  border: 1px solid var(--hairline-border);
  border-radius: 17px;
  background: var(--card-background);
  color: var(--text-secondary);
  font-size: 14px;
}

.category-chip.active {
  border-color: var(--brand-color);
  background: var(--brand-color);
  color: #ffffff;
}

.category-manage {
  border-style: dashed;
  color: var(--brand-color);
}

.recipe-list {
  padding: 0 20px;
}

.recipe-card {
  display: flex;
  min-height: 112px;
  margin-bottom: 14px;
  padding: 12px;
  gap: 12px;
  overflow: hidden;
  border: 1px solid var(--hairline-border);
  border-radius: 14px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.recipe-cover-image,
.recipe-cover-placeholder {
  width: 88px;
  min-width: 88px;
  height: 88px;
  border-radius: 10px;
  object-fit: cover;
}

.recipe-cover-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: linear-gradient(145deg, #eef3f5, #e1ebee);
  color: var(--brand-color);
}

.utensil-icon {
  display: flex;
  width: 31px;
  height: 31px;
  align-items: center;
  justify-content: center;
  border: 1px solid currentColor;
  border-radius: 50%;
  font-family: "Songti SC", serif;
  font-size: 15px;
}

.recipe-copy {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  padding: 2px 0;
}

.recipe-copy h2 {
  margin: 0;
  overflow: hidden;
  color: var(--text-primary);
  font-size: 16px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recipe-tags {
  display: flex;
  flex-wrap: wrap;
  margin-top: 8px;
}

.recipe-tags span {
  padding: 3px 7px;
  border-radius: 10px;
  background: var(--wood-soft);
  color: #9a714c;
  font-size: 12px;
}

.recipe-meta {
  display: flex;
  gap: 12px;
  margin-top: auto;
  color: var(--text-secondary);
  font-size: 12px;
}

.recipe-meta span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.create-recipe {
  position: fixed;
  right: 20px;
  bottom: max(24px, calc(env(safe-area-inset-bottom) + 14px));
  min-width: 124px;
  box-shadow: 0 2px 10px rgba(44, 51, 56, 0.08);
}
</style>
