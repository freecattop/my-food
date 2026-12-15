<script setup>
import { computed, reactive, ref } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'
import { copyText } from '../utils/bridge'
import { cardBanquetImg, getRecipeCoverUrl } from '../utils/illustrations'
import JournalNavBar from '../components/JournalNavBar.vue'

const router = useRouter()
const store = useAppStore()
const guestCount = ref(4)
const tasteTags = ref([])
const preferFridge = ref(true)
const loading = ref(false)
const menu = ref(null)
const pickerVisible = ref(false)
const checkedMissing = reactive(new Set())
const guestOptions = [
  { label: '2人', value: 2 },
  { label: '3-4人', value: 4 },
  { label: '5-6人', value: 6 },
  { label: '8人以上', value: 8 }
]
const tagOptions = ['清淡鲜美', '家常下饭', '香辣过瘾', '减脂轻食', '暖胃汤羹', '快手省时']
const availableRecipes = computed(() => menu.value?.candidates || [])

async function generate() {
  loading.value = true
  try {
    menu.value = await store.generateBanquetMenu({
      guestCount: guestCount.value,
      tasteTags: tasteTags.value,
      preferFridge: preferFridge.value
    })
    checkedMissing.clear()
  } catch (error) {
    showFailToast(error.message || '生成菜单失败')
  } finally {
    loading.value = false
  }
}

function replaceDish(index) {
  if (!menu.value) return
  const used = menu.value.dishes.map((item) => item.recipe.id)
  const next = menu.value.candidates.find(
    (item) => item.menuType === menu.value.dishes[index].menuType
      && item.recipe.id !== menu.value.dishes[index].recipe.id
      && !used.includes(item.recipe.id)
  )
  if (!next) return showFailToast('没有其他符合条件的菜谱了')
  menu.value.dishes.splice(index, 1, next)
  rebuildSummary()
}

function removeDish(index) {
  menu.value.dishes.splice(index, 1)
  rebuildSummary()
}

function addDish(item) {
  if (menu.value.dishes.some((dish) => dish.recipe.id === item.recipe.id)) {
    return showFailToast('这道菜已在菜单中')
  }
  menu.value.dishes.push(item)
  pickerVisible.value = false
  rebuildSummary()
}

function toggleMissingCheck(name) {
  if (checkedMissing.has(name)) checkedMissing.delete(name)
  else checkedMissing.add(name)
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
  } catch {
    showFailToast('无法访问剪贴板，请手动复制')
  }
}
</script>

<template>
  <section class="page banquet-page">
    <JournalNavBar title="聚餐配菜" @back="router.back()" />

    <section class="banquet-hero">
      <div class="banquet-hero-art">
        <img :src="cardBanquetImg" alt="聚餐猫咪">
      </div>
      <div>
        <span class="hero-kicker">BANQUET MENU</span>
        <h1>一起吃顿好饭</h1>
        <p>按人数、口味与冰箱库存，一键搭出一桌热气腾腾的好菜。</p>
      </div>
    </section>

    <section class="planner-card washi-tape">
      <h2>用餐人数</h2>
      <div class="capsules">
        <button
          v-for="item in guestOptions"
          :key="item.value"
          type="button"
          :class="{ active: guestCount === item.value }"
          @click="guestCount = item.value"
        >
          {{ item.label }}
        </button>
      </div>
      <h2>口味与风格</h2>
      <div class="capsules">
        <button
          v-for="tag in tagOptions"
          :key="tag"
          type="button"
          :class="{ active: tasteTags.includes(tag) }"
          @click="tasteTags = tasteTags.includes(tag) ? tasteTags.filter((item) => item !== tag) : [...tasteTags, tag]"
        >
          {{ tag }}
        </button>
      </div>
      <div class="switch-row">
        <span>
          库存优先
          <small>优先安排冰箱已有食材多的菜</small>
        </span>
        <van-switch v-model="preferFridge" active-color="#DC8E4A" />
      </div>
      <van-button block type="primary" :loading="loading" @click="generate">生成聚餐菜单</van-button>
    </section>

    <template v-if="menu">
      <section class="menu-summary">
        <span>推荐 {{ menu.recommendedDishCount }} 道菜</span>
        <span>预计总耗时 {{ menu.totalCookTime }} 分钟</span>
      </section>

      <section class="menu-card journal-menu-card washi-tape">
        <div class="journal-menu-head">
          <h2>今日宴客菜单</h2>
          <small>点击菜品可查看详尽做法</small>
        </div>
        <article v-for="(dish, index) in menu.dishes" :key="dish.recipe.id" class="dish-row">
          <button class="dish-main" type="button" @click="router.push(`/recipe/${dish.recipe.id}`)">
            <img class="dish-thumb" :src="getRecipeCoverUrl(dish.recipe)" :alt="dish.recipe.title">
            <div class="dish-info">
              <div class="dish-title-line">
                <span class="dish-index">{{ String(index + 1).padStart(2, '0') }}</span>
                <strong>{{ dish.recipe.title }}</strong>
              </div>
              <small>已有 {{ dish.matchedCount }}/{{ dish.totalCount }} 种食材</small>
            </div>
          </button>
          <div class="dish-actions">
            <button type="button" @click="replaceDish(index)">换一道</button>
            <button type="button" class="danger-link" @click="removeDish(index)">移除</button>
          </div>
        </article>
        <van-button block plain type="primary" icon="plus" @click="pickerVisible = true">手动添加菜谱</van-button>
      </section>

      <section class="menu-card">
        <h2>合并所需食材</h2>
        <div class="merged-chips">
          <span v-for="item in menu.ingredients" :key="item.name" class="merged-chip">
            {{ item.name }}<em v-if="item.amount"> · {{ item.amount }}</em>
          </span>
          <p v-if="!menu.ingredients.length" class="ingredient-list">暂无食材</p>
        </div>
      </section>

      <section class="menu-card shopping-ticket">
        <div class="ticket-head">
          <h2>冰箱缺料采购小票</h2>
          <span v-if="menu.missingIngredients.length">{{ checkedMissing.size }}/{{ menu.missingIngredients.length }} 已买</span>
        </div>
        <div v-if="menu.missingIngredients.length" class="ticket-list">
          <button
            v-for="item in menu.missingIngredients"
            :key="item.name"
            class="ticket-row"
            :class="{ done: checkedMissing.has(item.name) }"
            type="button"
            @click="toggleMissingCheck(item.name)"
          >
            <span class="ticket-box">
              <van-icon v-if="checkedMissing.has(item.name)" name="success" size="12" />
            </span>
            <span class="ticket-name">{{ item.name }}</span>
            <i></i>
            <small>{{ item.amount || '适量' }}</small>
          </button>
        </div>
        <p v-else class="ticket-ok">冰箱库存充足，无需额外采购！</p>
        <van-button block plain type="primary" @click="copyMenu">复制菜单与采购清单</van-button>
      </section>
    </template>

    <van-popup v-model:show="pickerVisible" position="bottom" round>
      <section class="recipe-picker safe-area-bottom">
        <h2>添加菜谱</h2>
        <van-cell
          v-for="item in availableRecipes"
          :key="item.recipe.id"
          :title="item.recipe.title"
          :label="`已有 ${item.matchedCount}/${item.totalCount} 种食材`"
          is-link
          @click="addDish(item)"
        />
      </section>
    </van-popup>
  </section>
</template>

<style scoped>
.banquet-page {
  padding-bottom: 40px;
}

.banquet-hero {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 12px 18px 16px;
  padding: 14px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 18px;
  background: linear-gradient(135deg, #fdf3e1 0%, #fbe3c0 100%);
  box-shadow: var(--card-shadow);
}

.banquet-hero-art {
  display: flex;
  width: 96px;
  height: 76px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 14px;
  background: rgba(255, 252, 245, 0.72);
}

.banquet-hero-art img {
  width: 90px;
  height: 70px;
  object-fit: contain;
  mix-blend-mode: multiply;
}

.hero-kicker {
  display: inline-block;
  color: var(--wood-color);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 1px;
}

.banquet-hero h1 {
  margin: 3px 0 4px;
  color: var(--text-primary);
  font-size: 20px;
  font-weight: 800;
}

.banquet-hero p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 12.5px;
  line-height: 1.45;
}

.planner-card,
.menu-card {
  margin: 16px 18px;
  padding: 18px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 18px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.planner-card h2,
.menu-card h2 {
  margin: 16px 0 9px;
  color: var(--text-primary);
  font-size: 15.5px;
  font-weight: 700;
}

.planner-card h2:first-of-type,
.menu-card h2 {
  margin-top: 0;
}

.capsules {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.capsules button {
  padding: 7px 12px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 999px;
  background: #fffdf8;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.capsules button.active {
  border-color: #c87a38;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
  box-shadow: 0 3px 8px rgba(214, 132, 63, 0.24);
}

.switch-row {
  display: flex;
  margin: 18px 0;
  padding: 12px;
  align-items: center;
  justify-content: space-between;
  border-radius: 13px;
  background: var(--card-warm);
  color: var(--text-primary);
  font-size: 14px;
  font-weight: 600;
}

.switch-row small {
  display: block;
  margin-top: 3px;
  color: var(--text-secondary);
  font-size: 12px;
  font-weight: 400;
}

.planner-card :deep(.van-button) {
  height: 46px;
  border-radius: 23px;
  font-weight: 700;
}

.menu-summary {
  display: flex;
  margin: 0 18px;
  gap: 8px;
}

.menu-summary span {
  padding: 5px 11px;
  border: 1px solid #dfb992;
  border-radius: 999px;
  background: var(--brand-soft);
  color: var(--brand-dark);
  font-size: 12px;
  font-weight: 600;
}

.journal-menu-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding-bottom: 10px;
  border-bottom: 1.5px dashed #e5cba9;
}

.journal-menu-head small {
  color: var(--text-muted);
  font-size: 11.5px;
}

.dish-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 0;
  border-bottom: 1px dashed var(--hairline-soft);
}

.dish-main {
  display: flex;
  min-width: 0;
  flex: 1;
  align-items: center;
  gap: 10px;
  padding: 0;
  border: 0;
  background: transparent;
  text-align: left;
}

.dish-thumb {
  width: 50px;
  height: 50px;
  flex-shrink: 0;
  border: 1.5px solid #e7cba9;
  border-radius: 10px;
  object-fit: cover;
}

.dish-info {
  min-width: 0;
  flex: 1;
}

.dish-title-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.dish-title-line strong {
  overflow: hidden;
  color: var(--text-primary);
  font-size: 15px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dish-info small {
  display: block;
  margin-top: 4px;
  color: var(--text-secondary);
  font-size: 12px;
}

.dish-index {
  display: inline-flex;
  padding: 2px 6px;
  border-radius: 6px;
  background: var(--brand-soft);
  color: var(--brand-dark);
  font-size: 11px;
  font-weight: 700;
}

.dish-actions {
  display: flex;
  flex-direction: column;
  gap: 5px;
  flex-shrink: 0;
}

.dish-actions button {
  padding: 3px 9px;
  border: 1px solid #e2c5a4;
  border-radius: 999px;
  background: #fff9ef;
  color: var(--wood-color);
  font-size: 11.5px;
  font-weight: 600;
}

.dish-actions button.danger-link {
  border-color: #ebc2bb;
  color: #b85b4e;
}

.menu-card > :deep(.van-button) {
  margin-top: 14px;
  border-radius: 21px;
}

.merged-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
  margin-top: 10px;
}

.merged-chip {
  padding: 4px 10px;
  border-radius: 999px;
  background: #faf0e0;
  color: var(--text-primary);
  font-size: 12.5px;
}

.merged-chip em {
  font-style: normal;
  color: var(--text-secondary);
}

.ingredient-list {
  margin: 0;
  color: var(--text-secondary);
  line-height: 1.7;
}

.shopping-ticket {
  background: #fdf2dc;
  border-style: dashed;
}

.ticket-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 10px;
  border-bottom: 1.5px dashed #d7b791;
}

.ticket-head span {
  padding: 2px 9px;
  border-radius: 999px;
  background: var(--matcha-bg);
  color: #556e39;
  font-size: 11.5px;
  font-weight: 700;
}

.ticket-list {
  margin-top: 6px;
}

.ticket-row {
  display: flex;
  width: 100%;
  min-height: 40px;
  align-items: center;
  gap: 8px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--text-primary);
  font-size: 14px;
  text-align: left;
}

.ticket-row i {
  flex: 1;
  border-bottom: 1px dashed #d8be9d;
}

.ticket-row small {
  color: var(--text-secondary);
  font-size: 12.5px;
}

.ticket-box {
  display: inline-flex;
  width: 18px;
  height: 18px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border: 1.5px solid #c99e71;
  border-radius: 5px;
  background: #fffdf7;
  color: #ffffff;
}

.ticket-row.done .ticket-box {
  border-color: #7c9b5d;
  background: #87a668;
}

.ticket-row.done .ticket-name,
.ticket-row.done small {
  color: var(--text-muted);
  text-decoration: line-through;
}

.ticket-ok {
  margin: 12px 0 0;
  color: #5a743d;
  font-size: 13.5px;
  font-weight: 600;
}

.recipe-picker {
  padding: 20px 0 0;
}

.recipe-picker h2 {
  margin: 0 20px 12px;
  color: var(--text-primary);
  font-size: 18px;
}
</style>
