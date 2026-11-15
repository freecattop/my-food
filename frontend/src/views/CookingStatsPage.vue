<script setup>
import { computed, onMounted, ref } from 'vue'
import { showFailToast } from 'vant'
import { useRouter } from 'vue-router'
import { useAppStore } from '../stores/app'

const router = useRouter()
const store = useAppStore()
const loading = ref(true)
const stats = ref(null)

const cookedPercent = computed(() => {
  const total = Number(stats.value?.totalRecipeCount || 0)
  if (!total) return '0%'
  return `${Math.round(Number(stats.value?.cookedRecipeCount || 0) / total * 100)}%`
})

const topRecipeName = computed(() => stats.value?.topRecipes?.[0]?.title || '尚未解锁')

function formatDate(value) {
  const date = new Date(Number(value || 0))
  if (Number.isNaN(date.getTime())) return '日期未知'
  return date.toLocaleString('zh-CN', { month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

function revisitDescription(recipe) {
  if (!Number(recipe.cookCount || 0)) return '还没做过，找个时间试试吧'
  return `上次制作：${formatDate(recipe.lastCookedAt)}`
}

async function load() {
  loading.value = true
  try {
    if (!store.state.initialized) await store.refresh()
    stats.value = await store.getCookingStats()
  } catch (error) {
    showFailToast(error.message || '加载下厨统计失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <section class="page cooking-stats-page">
    <van-nav-bar title="下厨统计与复盘" left-text="返回" left-arrow @click-left="router.back()" />
    <van-loading v-if="loading" class="page-loading" vertical>正在整理下厨档案</van-loading>
    <template v-else>
      <section class="stats-card overview-card">
        <div class="section-heading"><van-icon name="bar-chart-o" size="20" /><h2>下厨概览</h2></div>
        <div class="overview-grid">
          <div><strong>{{ stats?.totalCookCount || 0 }}</strong><span>累计下厨次数</span></div>
          <div><strong>{{ cookedPercent }}</strong><span>已解锁菜谱</span></div>
          <div><strong class="top-name">{{ topRecipeName }}</strong><span>最常做招牌菜</span></div>
        </div>
      </section>

      <section class="stats-card">
        <div class="section-heading"><van-icon name="fire-o" size="20" /><h2>拿手菜 Top 5</h2></div>
        <div v-if="stats?.topRecipes?.length" class="rank-list">
          <button v-for="(item, index) in stats.topRecipes" :key="item.id" type="button" @click="router.push(`/recipe/${item.id}`)">
            <span class="rank-index">{{ String(index + 1).padStart(2, '0') }}</span><strong>{{ item.title }}</strong><em>做过 {{ item.cookCount }} 次</em><van-icon name="arrow" />
          </button>
        </div>
        <p v-else class="empty-copy">完成一次制作后，这里会记录你的招牌菜。</p>
      </section>

      <section class="stats-card">
        <div class="section-heading"><van-icon name="replay" size="20" /><h2>待重温菜谱</h2></div>
        <div v-if="stats?.revisitRecipes?.length" class="revisit-list">
          <button v-for="item in stats.revisitRecipes" :key="item.id" type="button" @click="router.push(`/recipe/${item.id}`)"><span>{{ item.title }}</span><small>{{ revisitDescription(item) }}</small><van-icon name="arrow" /></button>
        </div>
        <p v-else class="empty-copy">所有菜谱最近都有下厨记录。</p>
      </section>

      <section class="stats-card recent-card">
        <div class="section-heading"><van-icon name="notes-o" size="20" /><h2>近期下厨足迹</h2></div>
        <div v-if="stats?.recentLogs?.length" class="timeline">
          <article v-for="log in stats.recentLogs" :key="log.id" @click="router.push(`/recipe/${log.recipeId}`)">
            <span></span><div><strong>{{ log.recipeTitle }}</strong><time>{{ formatDate(log.cookedAt) }}</time><p>{{ log.reviewNote || '完成一次用心烹饪' }}</p></div>
          </article>
        </div>
        <p v-else class="empty-copy">还没有下厨足迹，从第一道菜开始吧。</p>
      </section>
    </template>
  </section>
</template>

<style scoped>
.cooking-stats-page { padding-bottom: 32px; }
.stats-card { margin: 16px 20px; padding: 16px; border: 1px solid var(--hairline-border); border-radius: 14px; background: var(--card-background); box-shadow: var(--card-shadow); }
.section-heading { display: flex; align-items: center; gap: 8px; color: var(--brand-color); }
.section-heading h2 { margin: 0; color: var(--text-primary); font-size: 17px; }
.overview-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin-top: 16px; }
.overview-grid div { min-width: 0; padding: 11px 5px; border-radius: 10px; background: var(--brand-soft); text-align: center; }
.overview-grid strong { display: block; overflow: hidden; color: var(--text-primary); font-size: 20px; text-overflow: ellipsis; white-space: nowrap; }
.overview-grid .top-name { font-size: 14px; line-height: 24px; }
.overview-grid span { display: block; margin-top: 5px; color: var(--text-secondary); font-size: 11px; }
.rank-list, .revisit-list { margin-top: 10px; }
.rank-list button, .revisit-list button { display: grid; width: 100%; min-height: 47px; align-items: center; border: 0; border-bottom: 1px solid var(--hairline-border); background: transparent; color: var(--text-primary); text-align: left; }
.rank-list button:last-child, .revisit-list button:last-child { border-bottom: 0; }
.rank-list button { grid-template-columns: 32px minmax(0, 1fr) auto 16px; gap: 7px; }
.rank-index { color: var(--brand-color); font-size: 13px; font-weight: 700; }
.rank-list strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.rank-list em { padding: 4px 7px; border-radius: 11px; background: var(--wood-soft); color: #9a714c; font-size: 11px; font-style: normal; white-space: nowrap; }
.revisit-list button { grid-template-columns: minmax(0, 1fr) 16px; column-gap: 8px; }
.revisit-list span { font-size: 14px; }
.revisit-list small { grid-column: 1; margin-top: 2px; color: var(--text-secondary); font-size: 11px; }
.revisit-list .van-icon { grid-column: 2; grid-row: 1 / span 2; }
.empty-copy { margin: 15px 0 2px; color: var(--text-secondary); font-size: 14px; line-height: 1.6; }
.timeline { margin-top: 14px; padding-left: 4px; border-left: 1px solid #d7e2e5; }
.timeline article { position: relative; padding: 0 0 16px 15px; cursor: pointer; }
.timeline article:last-child { padding-bottom: 0; }
.timeline article > span { position: absolute; top: 4px; left: -5px; width: 9px; height: 9px; border-radius: 50%; background: var(--brand-color); }
.timeline strong { color: var(--text-primary); font-size: 14px; }
.timeline time { display: block; margin-top: 4px; color: #9a714c; font-size: 12px; }
.timeline p { margin: 5px 0 0; color: var(--text-secondary); font-size: 13px; line-height: 1.55; white-space: pre-wrap; }
</style>
