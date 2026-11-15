<script setup>
import { ref } from 'vue'
import { showFailToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const maxCookTimeMinutes = ref(30)
const preferFridge = ref(true)
const loading = ref(false)
const result = ref(null)
const options = [{ label: '15分钟内', value: 15 }, { label: '30分钟内', value: 30 }, { label: '45分钟内', value: 45 }, { label: '60分钟内', value: 60 }, { label: '不限时间', value: 0 }]

async function draw() {
  loading.value = true
  try {
    result.value = await store.drawBlindBox({ maxCookTimeMinutes: maxCookTimeMinutes.value, preferFridge: preferFridge.value, excludeRecipeId: result.value?.recommendation?.recipe?.id || 0 })
  } catch (error) {
    showFailToast(error.message || '抽取失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <section class="page blind-box-page">
    <van-nav-bar title="菜品盲盒" left-text="返回" left-arrow @click-left="router.back()" />
    <section class="blind-card settings-card">
      <span class="eyebrow">TODAY'S RECIPE</span><h1>今天吃什么？</h1><p>选一个做菜时间，让盲盒替你决定。</p>
      <h2>最大制作时间</h2><div class="time-options"><button v-for="item in options" :key="item.value" type="button" :class="{ active: maxCookTimeMinutes === item.value }" @click="maxCookTimeMinutes = item.value">{{ item.label }}</button></div>
      <div class="preference-row"><span><strong>优先冰箱现有食材</strong><small>优先抽取缺料更少的菜谱</small></span><van-switch v-model="preferFridge" active-color="#6B8E9B" /></div>
      <van-button block type="primary" :loading="loading" @click="draw">抽取今日菜谱盲盒</van-button>
    </section>
    <transition name="reveal">
      <section v-if="result?.recommendation" class="blind-card result-card">
        <span class="result-label">今日揭晓</span><h2>{{ result.recommendation.recipe.title }}</h2>
        <p>已有 {{ result.recommendation.matchedCount }}/{{ result.recommendation.totalCount }} 种食材<span v-if="result.recommendation.missingIngredients.length"> · 缺 {{ result.recommendation.missingIngredients.length }} 样</span></p>
        <div class="result-actions"><van-button plain type="primary" @click="router.push(`/recipe/${result.recommendation.recipe.id}`)">查看做法</van-button><van-button type="primary" @click="router.push(`/recipe/${result.recommendation.recipe.id}`)">立即开始制作</van-button></div>
        <button class="redraw" type="button" @click="draw">换一个</button>
      </section>
    </transition>
  </section>
</template>

<style scoped>
.blind-box-page { padding-bottom: 36px; }.blind-card { margin: 16px 20px; padding: 20px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }.eyebrow, .result-label { color: var(--wood-color); font-size: 11px; letter-spacing: 1px; }.settings-card h1 { margin: 7px 0; color: var(--text-primary); font-size: 25px; }.settings-card > p { margin: 0 0 22px; color: var(--text-secondary); line-height: 1.6; }.settings-card h2 { margin: 0 0 10px; color: var(--text-primary); font-size: 16px; }.time-options { display: flex; flex-wrap: wrap; gap: 8px; }.time-options button { padding: 8px 10px; border: 1px solid var(--hairline-border); border-radius: 18px; background: #fff; color: var(--text-secondary); }.time-options button.active { border-color: var(--brand-color); background: var(--brand-color); color: #fff; }.preference-row { display: flex; margin: 22px 0; align-items: center; justify-content: space-between; }.preference-row strong, .preference-row small { display: block; }.preference-row strong { color: var(--text-primary); font-size: 14px; }.preference-row small { margin-top: 4px; color: var(--text-secondary); font-size: 12px; }.settings-card :deep(.van-button) { height: 46px; border-radius: 23px; }.result-card { text-align: center; }.result-card h2 { margin: 12px 0 8px; color: var(--text-primary); font-size: 25px; }.result-card p { margin: 0; color: var(--text-secondary); }.result-actions { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-top: 22px; }.result-actions :deep(.van-button) { height: 42px; border-radius: 21px; }.redraw { margin-top: 16px; border: 0; background: transparent; color: var(--brand-color); font-size: 14px; }.reveal-enter-active { transition: all .25s ease; }.reveal-enter-from { opacity: 0; transform: translateY(12px); }
</style>
