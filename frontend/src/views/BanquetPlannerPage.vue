<script setup>
import { computed, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'
import { copyText } from '../utils/bridge'

const router = useRouter()
const store = useAppStore()
const guestCount = ref(4)
const tasteTags = ref([])
const preferFridge = ref(true)
const loading = ref(false)
const menu = ref(null)
const pickerVisible = ref(false)
const guestOptions = [{ label: '2人', value: 2 }, { label: '3-4人', value: 4 }, { label: '5-6人', value: 6 }, { label: '8人以上', value: 8 }]
const tagOptions = ['清淡鲜美', '家常下饭', '香辣过瘾', '减脂轻食', '暖胃汤羹', '快手省时']
const availableRecipes = computed(() => menu.value?.candidates || [])

async function generate() {
  loading.value = true
  try {
    menu.value = await store.generateBanquetMenu({ guestCount: guestCount.value, tasteTags: tasteTags.value, preferFridge: preferFridge.value })
  } catch (error) {
    showFailToast(error.message || '生成菜单失败')
  } finally {
    loading.value = false
  }
}

function replaceDish(index) {
  if (!menu.value) return
  const used = menu.value.dishes.map((item) => item.recipe.id)
  const next = menu.value.candidates.find((item) => item.menuType === menu.value.dishes[index].menuType && item.recipe.id !== menu.value.dishes[index].recipe.id && !used.includes(item.recipe.id))
  if (!next) return showFailToast('没有其他符合条件的菜谱了')
  menu.value.dishes.splice(index, 1, next)
  rebuildSummary()
}

function removeDish(index) { menu.value.dishes.splice(index, 1); rebuildSummary() }
function addDish(item) {
  if (menu.value.dishes.some((dish) => dish.recipe.id === item.recipe.id)) return showFailToast('这道菜已在菜单中')
  menu.value.dishes.push(item)
  pickerVisible.value = false
  rebuildSummary()
}

function rebuildSummary() {
  if (!menu.value) return
  const merged = (missingOnly) => {
    const values = new Map()
    menu.value.dishes.forEach((dish) => (missingOnly ? dish.missingIngredients : dish.ingredients).forEach((ingredient) => {
      const item = values.get(ingredient.name) || { name: ingredient.name, amounts: [] }
      if (ingredient.amount && !item.amounts.includes(ingredient.amount)) item.amounts.push(ingredient.amount)
      values.set(ingredient.name, item)
    }))
    return [...values.values()].map((item) => ({ ...item, amount: item.amounts.join('、') }))
  }
  menu.value.totalCookTime = menu.value.dishes.reduce((total, item) => total + Number(item.recipe.cookTime || 30), 0)
  menu.value.ingredients = merged(false)
  menu.value.missingIngredients = merged(true)
}

async function copyMenu() {
  if (!menu.value) return
  const recipes = menu.value.dishes.map((dish, index) => `${index + 1}. ${dish.recipe.title}`).join('\n')
  const missing = menu.value.missingIngredients.map((item) => `- ${item.name}${item.amount ? ` ${item.amount}` : ''}`).join('\n') || '无需补货'
  try {
    await copyText(`聚餐菜单\n${recipes}\n\n缺料采购清单\n${missing}`)
    showSuccessToast('菜单与采购清单已复制')
  } catch { showFailToast('无法访问剪贴板，请手动复制') }
}
</script>

<template>
  <section class="page banquet-page">
    <van-nav-bar title="聚餐配菜" left-text="返回" left-arrow @click-left="router.back()" />
    <section class="planner-card">
      <h1>一起吃顿好饭</h1><p>按人数、口味和冰箱库存生成一份可编辑菜单。</p>
      <h2>用餐人数</h2><div class="capsules"><button v-for="item in guestOptions" :key="item.value" type="button" :class="{ active: guestCount === item.value }" @click="guestCount = item.value">{{ item.label }}</button></div>
      <h2>口味与风格</h2><div class="capsules"><button v-for="tag in tagOptions" :key="tag" type="button" :class="{ active: tasteTags.includes(tag) }" @click="tasteTags = tasteTags.includes(tag) ? tasteTags.filter((item) => item !== tag) : [...tasteTags, tag]">{{ tag }}</button></div>
      <div class="switch-row"><span>库存优先<small>优先安排冰箱已有食材多的菜</small></span><van-switch v-model="preferFridge" active-color="#6B8E9B" /></div>
      <van-button block type="primary" :loading="loading" @click="generate">生成聚餐菜单</van-button>
    </section>
    <template v-if="menu">
      <section class="menu-summary"><span>推荐 {{ menu.recommendedDishCount }} 道</span><span>预计总耗时 {{ menu.totalCookTime }} 分钟</span></section>
      <section class="menu-card"><h2>今日菜单</h2><article v-for="(dish, index) in menu.dishes" :key="dish.recipe.id" class="dish-row"><span class="dish-index">{{ String(index + 1).padStart(2, '0') }}</span><button type="button" @click="router.push(`/recipe/${dish.recipe.id}`)"><strong>{{ dish.recipe.title }}</strong><small>已有 {{ dish.matchedCount }}/{{ dish.totalCount }} 种食材</small></button><div><button type="button" @click="replaceDish(index)">换一道</button><button type="button" @click="removeDish(index)">移除</button></div></article><van-button block plain type="primary" icon="plus" @click="pickerVisible = true">手动添加菜谱</van-button></section>
      <section class="menu-card"><h2>合并食材</h2><p class="ingredient-list">{{ menu.ingredients.map((item) => `${item.name}${item.amount ? `（${item.amount}）` : ''}`).join('、') || '暂无食材' }}</p></section>
      <section class="menu-card shopping-card"><h2>冰箱缺料采购清单</h2><p>{{ menu.missingIngredients.map((item) => `${item.name}${item.amount ? ` ${item.amount}` : ''}`).join('、') || '库存充足，无需补货' }}</p><van-button block plain type="primary" @click="copyMenu">复制菜单与采购清单</van-button></section>
    </template>
    <van-popup v-model:show="pickerVisible" position="bottom" round><section class="recipe-picker safe-area-bottom"><h2>添加菜谱</h2><van-cell v-for="item in availableRecipes" :key="item.recipe.id" :title="item.recipe.title" :label="`已有 ${item.matchedCount}/${item.totalCount} 种食材`" is-link @click="addDish(item)" /></section></van-popup>
  </section>
</template>

<style scoped>
.banquet-page { padding-bottom: 36px; }.planner-card, .menu-card { margin: 16px 20px; padding: 16px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }.planner-card h1 { margin: 0; color: var(--text-primary); font-size: 23px; }.planner-card > p { margin: 8px 0 20px; color: var(--text-secondary); line-height: 1.6; }.planner-card h2, .menu-card h2 { margin: 17px 0 9px; color: var(--text-primary); font-size: 16px; }.planner-card h2:first-of-type, .menu-card h2 { margin-top: 0; }.capsules { display: flex; flex-wrap: wrap; gap: 8px; }.capsules button { padding: 8px 10px; border: 1px solid var(--hairline-border); border-radius: 18px; background: #fff; color: var(--text-secondary); }.capsules button.active { border-color: var(--brand-color); background: var(--brand-color); color: #fff; }.switch-row { display: flex; margin: 20px 0; align-items: center; justify-content: space-between; color: var(--text-primary); font-size: 14px; }.switch-row small { display: block; margin-top: 4px; color: var(--text-secondary); font-size: 12px; }.planner-card :deep(.van-button) { height: 46px; border-radius: 23px; }.menu-summary { display: flex; margin: 0 20px; gap: 8px; }.menu-summary span { padding: 6px 9px; border-radius: 12px; background: var(--brand-soft); color: var(--brand-color); font-size: 12px; }.dish-row { display: grid; grid-template-columns: 30px minmax(0, 1fr); gap: 10px; align-items: center; padding: 12px 0; border-bottom: 1px solid var(--hairline-border); }.dish-row > button { min-width: 0; border: 0; background: transparent; color: var(--text-primary); text-align: left; }.dish-row strong, .dish-row small { display: block; }.dish-row small { margin-top: 4px; color: var(--text-secondary); font-size: 12px; }.dish-index { display: flex; width: 30px; height: 28px; align-items: center; justify-content: center; border-radius: 7px; background: var(--brand-soft); color: var(--brand-color); font-size: 12px; font-weight: 700; }.dish-row > div { grid-column: 2; display: flex; gap: 8px; }.dish-row > div button { padding: 0; border: 0; background: transparent; color: var(--wood-color); font-size: 12px; }.menu-card > :deep(.van-button) { margin-top: 14px; border-radius: 21px; }.ingredient-list, .shopping-card p { margin: 0; color: var(--text-secondary); line-height: 1.7; }.shopping-card { background: #f5f2ec; }.recipe-picker { padding: 20px 0 0; }.recipe-picker h2 { margin: 0 20px 12px; color: var(--text-primary); font-size: 18px; }
</style>
