<script setup>
import { computed, ref } from 'vue'
import { showToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const keyword = ref('')
const categoryId = ref(0)

const recipes = computed(() => {
  const normalizedKeyword = keyword.value.trim().toLowerCase()
  return store.state.recipes.filter((recipe) => {
    const categoryMatches = categoryId.value === 0 || recipe.categoryId === categoryId.value
    const keywordMatches = !normalizedKeyword || recipe.title.toLowerCase().includes(normalizedKeyword)
    return categoryMatches && keywordMatches
  })
})

function openRecipeEditor() {
  showToast('菜谱录入将在下一开发阶段接入')
}
</script>

<template>
  <section class="page home-page">
    <header class="home-header">
      <button class="plan-selector" type="button" @click="router.push('/plans')">
        <span class="plan-label">当前方案</span>
        <strong>{{ store.currentPlan.value?.name || '方案' }}</strong>
        <span class="plan-arrow">›</span>
      </button>
      <button class="data-button" type="button" aria-label="数据与分享" @click="showToast('数据与分享将在后续阶段接入')">⋯</button>
    </header>

    <div class="home-content">
      <van-search v-model="keyword" shape="round" placeholder="搜索菜名" />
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
        <article v-for="recipe in recipes" :key="recipe.id" class="recipe-card">
          <div class="recipe-cover">无封面</div>
          <div class="recipe-copy">
            <h2>{{ recipe.title }}</h2>
            <p>{{ recipe.cookTime ? `${recipe.cookTime} 分钟` : '用时未填写' }}</p>
          </div>
        </article>
      </section>
      <section v-else class="empty-state">
        <h2>{{ keyword ? '没有找到匹配的菜谱' : '还没有菜谱' }}</h2>
        <p>{{ keyword ? '换一个关键词试试' : '从第一道菜开始记录吧' }}</p>
      </section>
    </div>

    <van-button class="create-recipe" round type="primary" icon="plus" @click="openRecipeEditor">新建菜谱</van-button>
  </section>
</template>

<style scoped>
.home-page {
  background: #f6f8fc;
}

.home-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 18px 20px 8px;
}

.plan-selector,
.data-button,
.category-chip,
.category-manage {
  border: 0;
  background: transparent;
}

.plan-selector {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  position: relative;
  padding: 0 26px 0 0;
  color: #172033;
  text-align: left;
}

.plan-label {
  color: #64748b;
  font-size: 12px;
}

.plan-selector strong {
  margin-top: 2px;
  font-size: 24px;
  line-height: 32px;
}

.plan-arrow {
  position: absolute;
  right: 0;
  bottom: 3px;
  color: #94a3b8;
  font-size: 22px;
}

.data-button {
  width: 40px;
  height: 40px;
  color: #475569;
  font-size: 28px;
}

.home-content {
  padding-bottom: 86px;
}

.category-row {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding: 5px 20px 14px;
  scrollbar-width: none;
}

.category-row::-webkit-scrollbar {
  display: none;
}

.category-chip,
.category-manage {
  flex: 0 0 auto;
  min-height: 34px;
  padding: 0 13px;
  border: 1px solid #d9e1ed;
  border-radius: 17px;
  color: #475569;
  font-size: 14px;
}

.category-chip.active {
  border-color: #2563eb;
  background: #2563eb;
  color: #ffffff;
}

.category-manage {
  border-style: dashed;
  color: #2563eb;
}

.recipe-list {
  padding: 0 16px;
}

.recipe-card {
  display: flex;
  gap: 14px;
  min-height: 104px;
  margin-bottom: 12px;
  overflow: hidden;
  border: 1px solid #e5eaf2;
  border-radius: 8px;
  background: #ffffff;
}

.recipe-cover {
  display: flex;
  width: 104px;
  align-items: center;
  justify-content: center;
  background: #e7eefb;
  color: #64748b;
  font-size: 12px;
}

.recipe-copy {
  padding: 16px 12px 12px 0;
}

.recipe-copy h2 {
  margin: 0;
  font-size: 17px;
}

.recipe-copy p {
  margin: 8px 0 0;
  color: #64748b;
  font-size: 13px;
}

.create-recipe {
  position: fixed;
  right: 20px;
  bottom: max(20px, env(safe-area-inset-bottom));
  min-width: 126px;
  box-shadow: 0 8px 18px rgba(37, 99, 235, 0.28);
}
</style>
