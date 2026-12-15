<script setup>
import { ref } from 'vue'
import { showConfirmDialog, showFailToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'
import { cardBlindboxImg, getRecipeCoverUrl, getRecipeFlavorDescription } from '../utils/illustrations'
import JournalNavBar from '../components/JournalNavBar.vue'

const router = useRouter()
const store = useAppStore()
const maxCookTimeMinutes = ref(30)
const preferFridge = ref(true)
const loading = ref(false)
const shaking = ref(false)
const starting = ref(false)
const result = ref(null)
const options = [
  { label: '15分钟内', value: 15 },
  { label: '30分钟内', value: 30 },
  { label: '45分钟内', value: 45 },
  { label: '60分钟内', value: 60 },
  { label: '不限时间', value: 0 }
]
const difficultyLabels = ['简单', '较易', '普通', '较难', '困难']

function difficultyLabel(difficulty) {
  return difficultyLabels[(difficulty || 3) - 1] || '普通'
}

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

async function draw() {
  if (loading.value) return
  loading.value = true
  shaking.value = true
  result.value = null
  try {
    const [payload] = await Promise.all([
      store.drawBlindBox({
        maxCookTimeMinutes: maxCookTimeMinutes.value,
        preferFridge: preferFridge.value,
        excludeRecipeId: result.value?.recommendation?.recipe?.id || 0
      }),
      new Promise((resolve) => setTimeout(resolve, 460))
    ])
    result.value = payload
  } catch (error) {
    showFailToast(error.message || '抽取失败')
  } finally {
    shaking.value = false
    loading.value = false
  }
}

async function startCookingRecommended(recipe) {
  if (!recipe || starting.value) return
  if (!await guardWriteAccess()) return
  const activeRecipe = store.state.activeCooking?.recipeDetail?.recipe
  let replaceExisting = false
  if (activeRecipe && Number(activeRecipe.id) !== Number(recipe.id)) {
    try {
      await showConfirmDialog({
        title: '正在制作其他菜谱',
        message: `当前正在制作《${activeRecipe.title}》，是否替换为《${recipe.title}》？`,
        confirmButtonText: '替换并开始'
      })
      replaceExisting = true
    } catch {
      return
    }
  }
  starting.value = true
  try {
    await store.startCooking(recipe.id, replaceExisting)
    router.push('/cooking')
  } catch (error) {
    showFailToast(error.message || '开始制作失败')
  } finally {
    starting.value = false
  }
}
</script>

<template>
  <section class="page blind-box-page">
    <JournalNavBar title="菜品盲盒" @back="router.back()" />

    <section class="mystery-stage">
      <div class="stage-spotlight" :class="{ shaking }">
        <img :src="cardBlindboxImg" alt="菜品盲盒猫咪">
      </div>
      <div class="stage-copy">
        <span class="eyebrow">TODAY'S RECIPE BOX</span>
        <h1>今天吃什么？</h1>
        <p>定好做菜时间，让盲盒里的小猫帮你挑一道今日好菜。</p>
      </div>
    </section>

    <section class="blind-card settings-card washi-tape">
      <h2>最大制作时间</h2>
      <div class="time-options">
        <button
          v-for="item in options"
          :key="item.value"
          type="button"
          :class="{ active: maxCookTimeMinutes === item.value }"
          @click="maxCookTimeMinutes = item.value"
        >
          {{ item.label }}
        </button>
      </div>
      <div class="preference-row">
        <span>
          <strong>优先冰箱现有食材</strong>
          <small>优先抽取缺料更少的菜谱</small>
        </span>
        <van-switch v-model="preferFridge" active-color="#DC8E4A" />
      </div>
      <van-button block type="primary" :loading="loading" @click="draw">
        {{ result?.recommendation ? '再抽一次盲盒' : '抽取今日菜谱盲盒' }}
      </van-button>
    </section>

    <transition name="reveal">
      <section v-if="result?.recommendation" class="blind-card result-card">
        <div class="result-stamp">今日揭晓</div>
        <div class="polaroid-frame">
          <img
            class="result-cover"
            :src="getRecipeCoverUrl(result.recommendation.recipe)"
            :alt="result.recommendation.recipe.title"
          >
        </div>
        <h2>{{ result.recommendation.recipe.title }}</h2>
        <p class="result-flavor">{{ getRecipeFlavorDescription(result.recommendation.recipe) }}</p>

        <div class="result-pills">
          <span v-if="result.recommendation.recipe.cookTime" class="meta-pill">
            <van-icon name="clock-o" />{{ result.recommendation.recipe.cookTime }}分钟
          </span>
          <span class="meta-pill">
            {{ difficultyLabel(result.recommendation.recipe.difficulty) }}
          </span>
          <span
            class="meta-pill"
            :class="result.recommendation.missingIngredients.length === 0 ? 'matcha-pill' : 'caramel-pill'"
          >
            已有 {{ result.recommendation.matchedCount }}/{{ result.recommendation.totalCount }} 种食材
          </span>
        </div>

        <p v-if="result.recommendation.missingIngredients.length" class="missing-tip">
          还差：{{ result.recommendation.missingIngredients.map((item) => item.name).join('、') }}
        </p>

        <div class="result-actions">
          <van-button plain type="primary" @click="router.push(`/recipe/${result.recommendation.recipe.id}`)">
            查看做法
          </van-button>
          <van-button type="primary" :loading="starting" @click="startCookingRecommended(result.recommendation.recipe)">
            立即开始制作
          </van-button>
        </div>
        <button class="redraw" type="button" :disabled="loading" @click="draw">手气不对，换一个</button>
      </section>
    </transition>
  </section>
</template>

<style scoped>
.blind-box-page {
  padding-bottom: 40px;
}

.mystery-stage {
  display: flex;
  align-items: center;
  gap: 14px;
  margin: 12px 18px 14px;
  padding: 14px 16px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 18px;
  background: linear-gradient(135deg, #fdf2de 0%, #fbe2bf 100%);
  box-shadow: var(--card-shadow);
}

.stage-spotlight {
  display: flex;
  width: 96px;
  height: 92px;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  border-radius: 16px;
  background: radial-gradient(circle, #fffaf1 18%, #fde7c7 100%);
}

.stage-spotlight img {
  width: 86px;
  height: 84px;
  object-fit: contain;
  mix-blend-mode: multiply;
}

.stage-spotlight.shaking {
  animation: box-shake 0.44s ease-in-out infinite;
}

@keyframes box-shake {
  0%, 100% { transform: rotate(0deg) scale(1); }
  20% { transform: rotate(-6deg) translateY(-2px) scale(1.03); }
  45% { transform: rotate(6deg) translateY(-3px) scale(1.04); }
  70% { transform: rotate(-4deg) translateY(-1px) scale(1.02); }
}

.stage-copy {
  min-width: 0;
  flex: 1;
}

.eyebrow {
  display: inline-block;
  color: var(--wood-color);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 1px;
}

.stage-copy h1 {
  margin: 4px 0 5px;
  color: var(--text-primary);
  font-size: 22px;
  font-weight: 800;
}

.stage-copy p {
  margin: 0;
  color: var(--text-secondary);
  font-size: 12.5px;
  line-height: 1.5;
}

.blind-card {
  margin: 16px 18px;
  padding: 20px 18px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 18px;
  background: var(--card-background);
  box-shadow: var(--card-shadow);
}

.settings-card h2 {
  margin: 0 0 12px;
  color: var(--text-primary);
  font-size: 15.5px;
  font-weight: 700;
}

.time-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.time-options button {
  padding: 8px 12px;
  border: 1.5px solid var(--hairline-border);
  border-radius: 999px;
  background: #fffdf8;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
}

.time-options button.active {
  border-color: #c87a38;
  background: linear-gradient(180deg, #e79e5b 0%, #d6843f 100%);
  color: #ffffff;
  box-shadow: 0 3px 8px rgba(214, 132, 63, 0.24);
}

.preference-row {
  display: flex;
  margin: 20px 0;
  padding: 12px 13px;
  align-items: center;
  justify-content: space-between;
  border-radius: 13px;
  background: var(--card-warm);
}

.preference-row strong,
.preference-row small {
  display: block;
}

.preference-row strong {
  color: var(--text-primary);
  font-size: 14px;
}

.preference-row small {
  margin-top: 3px;
  color: var(--text-secondary);
  font-size: 12px;
}

.settings-card :deep(.van-button) {
  height: 46px;
  border-radius: 23px;
  font-weight: 700;
}

.result-card {
  position: relative;
  text-align: center;
  background: linear-gradient(180deg, #fffdf8 0%, #fff6e8 100%);
}

.result-stamp {
  display: inline-block;
  margin-bottom: 12px;
  padding: 3px 12px;
  border: 1.5px solid #d59c66;
  border-radius: 999px;
  background: #fdebd1;
  color: #9e5620;
  font-size: 11.5px;
  font-weight: 700;
  letter-spacing: 1px;
}

.polaroid-frame {
  width: 172px;
  height: 172px;
  margin: 0 auto 14px;
  padding: 7px;
  border: 1.5px solid #e1c29f;
  border-radius: 18px;
  background: #ffffff;
  box-shadow: 0 6px 16px rgba(145, 95, 45, 0.14);
}

.result-cover {
  display: block;
  width: 100%;
  height: 100%;
  border-radius: 12px;
  object-fit: cover;
}

.result-card h2 {
  margin: 0 0 6px;
  color: var(--text-primary);
  font-size: 22px;
  font-weight: 800;
}

.result-flavor {
  margin: 0;
  color: var(--text-secondary);
  font-size: 13px;
}

.result-pills {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px;
  margin-top: 12px;
}

.meta-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border-radius: 999px;
  background: #fbebd6;
  color: #7d4e2a;
  font-size: 12px;
  font-weight: 600;
}

.matcha-pill {
  background: var(--matcha-bg);
  color: #556e39;
}

.caramel-pill {
  background: #fce4c4;
  color: #9e5620;
}

.missing-tip {
  margin: 10px 0 0;
  color: #9a6638;
  font-size: 12px;
  line-height: 1.5;
}

.result-actions {
  display: grid;
  grid-template-columns: 1fr 1.25fr;
  gap: 10px;
  margin-top: 18px;
}

.result-actions :deep(.van-button) {
  height: 44px;
  border-radius: 22px;
  font-weight: 700;
}

.redraw {
  margin-top: 14px;
  padding: 4px 12px;
  border: 0;
  background: transparent;
  color: var(--brand-dark);
  font-size: 13.5px;
  font-weight: 600;
}

.reveal-enter-active {
  transition: all 0.34s cubic-bezier(0.22, 1, 0.36, 1);
}

.reveal-enter-from {
  opacity: 0;
  transform: translateY(16px) scale(0.95);
}
</style>
